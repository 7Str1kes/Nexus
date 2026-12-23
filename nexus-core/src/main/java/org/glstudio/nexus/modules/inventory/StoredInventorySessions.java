package org.glstudio.nexus.modules.inventory;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.glstudio.nexus.concurrent.Futures;
import org.glstudio.nexus.utils.LoggerUtils;
import org.glstudio.nexus.utils.Tasks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Inventories kept in a database that players open and change, such as vaults. Everything here keeps
 * one copy of each inventory's items:
 * <ul>
 *     <li>everyone looking at an inventory, its owner and admins, shares one {@link Inventory};</li>
 *     <li>every read and write of an inventory goes through one ordered executor, so an inventory opened
 *     again right after closing is read after its save;</li>
 *     <li>a lock in the database keeps an inventory open on one server at a time when servers share it;</li>
 *     <li>a changed inventory is saved on the tick after each change ({@link #markDirty(Inventory)}),
 *     and again when the last viewer closes it. Saving at once matters: the server saves the players'
 *     inventories on its own, and if it stopped before the stored one was saved, items taken out would
 *     be in both places after a restart. The autosave only refreshes the locks and catches changes
 *     made without a click.</li>
 * </ul>
 * Only the main thread may call it. The plugin forwards clicks and drags on the top inventory to
 * {@link #markDirty(Inventory)}, closes to {@link #onClose(Inventory, HumanEntity)}, cancels clicks on
 * {@link ReadOnlyHolder} inventories, calls {@link #start()} after loading and {@link #shutdown()} before
 * its executors drain.
 *
 * @param <K> what names one inventory
 */
public final class StoredInventorySessions<K> {

    /** The most slots an inventory can have. */
    public static final int MAX_SLOTS = 54;

    /** What stopped an inventory from opening. */
    public enum Failure {
        /** Another server has it open. */
        OPEN_ELSEWHERE,
        /** Its stored data could not be read; it is left untouched. */
        UNREADABLE
    }

    /**
     * Thrown through the futures when an inventory cannot open.
     */
    public static final class OpenException extends RuntimeException {

        private final Failure failure;
        private final @Nullable String holder;

        /**
         * Creates the exception.
         *
         * @param failure what happened
         * @param holder  the server holding the inventory, for {@link Failure#OPEN_ELSEWHERE}
         */
        public OpenException(Failure failure, @Nullable String holder) {
            super(failure.name(), null, false, false);
            this.failure = failure;
            this.holder = holder;
        }

        /**
         * Returns what happened.
         *
         * @return the failure
         */
        public Failure failure() {
            return failure;
        }

        /**
         * Returns the server holding the inventory.
         *
         * @return the server, or {@code null}
         */
        public @Nullable String holder() {
            return holder;
        }

        /**
         * Finds this exception in a future's error.
         *
         * @param error the error
         * @return the exception, or {@code null} if the error is something else
         */
        public static @Nullable OpenException of(Throwable error) {
            Throwable cause = error;
            while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
            return cause instanceof OpenException open ? open : null;
        }
    }

    /**
     * How the sessions behave; read again whenever they are used, so a reload applies at once.
     *
     * @param server      this server's name, stored with the locks
     * @param autosave    how often locks are refreshed and unclicked changes saved
     * @param minimumRows the rows an inventory has at least; more are added to show every stored item
     */
    public record Options(Supplier<String> server, Supplier<Duration> autosave, IntSupplier minimumRows) {

        /**
         * Creates the options.
         *
         * @param server      this server's name
         * @param autosave    the autosave period
         * @param minimumRows the minimum rows
         */
        public Options {
            Objects.requireNonNull(server, "server");
            Objects.requireNonNull(autosave, "autosave");
            Objects.requireNonNull(minimumRows, "minimumRows");
        }
    }

    /** An open inventory. */
    private final class Session {
        private final K key;
        private final String label;
        private Inventory inventory;
        private boolean dirty;
        private boolean saveScheduled;

        private Session(K key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    /**
     * Marks the inventory of an open session.
     */
    public static final class SessionHolder implements InventoryHolder {
        private final StoredInventorySessions<?>.Session session;

        private SessionHolder(StoredInventorySessions<?>.Session session) {
            this.session = session;
        }

        /**
         * Returns the key of the inventory.
         *
         * @return the key
         */
        public Object key() {
            return session.key;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return session.inventory;
        }
    }

    /**
     * Marks a copy opened only to look at; clicks on it must be cancelled.
     */
    public static final class ReadOnlyHolder implements InventoryHolder {
        private Inventory inventory;

        private ReadOnlyHolder() {
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final Tasks tasks;
    private final StoredInventoryRepository<K> repository;
    private final Executor storage;
    private final Options options;
    private final Map<K, Session> open = new HashMap<>();
    private final Map<K, CompletableFuture<Session>> opening = new HashMap<>();
    private @Nullable BukkitTask autosave;

    /**
     * Creates the sessions.
     *
     * @param plugin     the plugin, for the scheduler
     * @param repository where the inventories are kept
     * @param storage    an ordered executor (such as {@code executors.ordered("storage")}) for every
     *                   repository call
     * @param options    how they behave
     */
    public StoredInventorySessions(JavaPlugin plugin, StoredInventoryRepository<K> repository, Executor storage, Options options) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.tasks = new Tasks(plugin);
        this.repository = Objects.requireNonNull(repository, "repository");
        this.storage = Objects.requireNonNull(storage, "storage");
        this.options = Objects.requireNonNull(options, "options");
    }

    private long lockExpiry() {
        return System.currentTimeMillis() + Math.max(60_000L, options.autosave().get().toMillis() * 6);
    }

    private int minimumSize() {
        return Math.max(1, Math.min(6, options.minimumRows().getAsInt())) * 9;
    }

    /**
     * Starts refreshing locks and saving unclicked changes; called again after a reload.
     */
    public void start() {
        if (autosave != null) autosave.cancel();
        long ticks = Math.max(20L, options.autosave().get().toMillis() / 50);
        autosave = Bukkit.getScheduler().runTaskTimer(plugin, this::autosave, ticks, ticks);
    }

    /**
     * Opens an inventory so the viewer can change it. One already open here is shared.
     *
     * @param viewer who opens it
     * @param key    the inventory
     * @param label  the name stored with it, such as its owner's name
     * @param title  the inventory title when it opens fresh
     * @return completes on the main thread once open; fails with {@link OpenException}
     */
    public CompletableFuture<Void> open(Player viewer, K key, String label, Component title) {
        Session session = open.get(key);
        if (session != null) {
            viewer.openInventory(session.inventory);
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Session> loading = opening.get(key);
        if (loading == null) {
            loading = load(key, label, title);
            opening.put(key, loading);
            CompletableFuture<Session> started = loading;
            started.whenComplete((ignored, error) -> {
                if (opening.get(key) == started) opening.remove(key);
            });
        }
        return loading.thenAccept(ready -> {
            if (open.get(key) != ready) throw new CompletionException(new OpenException(Failure.UNREADABLE, null));
            if (viewer.isOnline()) viewer.openInventory(ready.inventory);
            // Nobody looking: the viewer left while it loaded.
            if (ready.inventory.getViewers().isEmpty()) finish(ready);
        });
    }

    private CompletableFuture<Session> load(K key, String label, Component title) {
        String server = options.server().get();
        long expiry = lockExpiry();
        CompletableFuture<StoredInventoryRepository.Loaded> stored = CompletableFuture.supplyAsync(() -> {
            StoredInventoryRepository.LockResult lock = repository.lock(key, server, expiry);
            if (!lock.acquired()) throw new OpenException(Failure.OPEN_ELSEWHERE, lock.holder());
            StoredInventoryRepository.Loaded loaded = repository.load(key);
            if (!loaded.intact() || lastFilled(loaded.contents()) >= MAX_SLOTS) {
                repository.unlock(key, server);
                LoggerUtils.logError("The stored inventory " + key + " could not be read; it was not opened and its data "
                        + "is untouched.");
                throw new OpenException(Failure.UNREADABLE, null);
            }
            return loaded;
        }, storage);
        return tasks.hop(stored).thenApply(loaded -> {
            Session session = new Session(key, label);
            ItemStack[] contents = loaded.contents();
            session.inventory = Bukkit.createInventory(new SessionHolder(session), sizeFor(contents), title);
            for (int slot = 0; slot < contents.length && slot < session.inventory.getSize(); slot++) {
                session.inventory.setItem(slot, contents[slot]);
            }
            open.put(key, session);
            return session;
        });
    }

    private int sizeFor(ItemStack[] contents) {
        return Math.min(MAX_SLOTS, Math.max(minimumSize(), ((lastFilled(contents) / 9) + 1) * 9));
    }

    private static int lastFilled(ItemStack[] contents) {
        for (int slot = contents.length - 1; slot >= 0; slot--) {
            if (contents[slot] != null && !contents[slot].getType().isAir()) return slot;
        }
        return -1;
    }

    /**
     * Opens a copy of an inventory that cannot be changed, without locking it.
     *
     * @param viewer who looks
     * @param key    the inventory
     * @param title  the inventory title
     * @return completes on the main thread once open; fails with {@link OpenException}
     */
    public CompletableFuture<Void> openReadOnly(Player viewer, K key, Component title) {
        Session session = open.get(key);
        CompletableFuture<ItemStack[]> contents = session != null
                ? CompletableFuture.completedFuture(snapshot(session.inventory))
                : tasks.hop(CompletableFuture.supplyAsync(() -> {
                    StoredInventoryRepository.Loaded loaded = repository.load(key);
                    if (!loaded.intact()) throw new OpenException(Failure.UNREADABLE, null);
                    return loaded.contents();
                }, storage));
        return contents.thenAccept(items -> {
            ReadOnlyHolder holder = new ReadOnlyHolder();
            int size = sizeFor(items);
            holder.inventory = Bukkit.createInventory(holder, size, title);
            for (int slot = 0; slot < items.length && slot < size; slot++) holder.inventory.setItem(slot, items[slot]);
            if (viewer.isOnline()) viewer.openInventory(holder.inventory);
        });
    }

    /**
     * Empties an inventory: the open copy when it is open here, otherwise the stored one.
     *
     * @param key   the inventory
     * @param label the name stored with it
     * @return whether it held anything, on the main thread; fails with {@link OpenException} if
     *         another server has it open
     */
    public CompletableFuture<Boolean> clear(K key, String label) {
        CompletableFuture<Session> loading = opening.get(key);
        if (loading != null) {
            return loading.handle((ignored, error) -> null).thenCompose(ignored -> clear(key, label));
        }
        Session session = open.get(key);
        if (session != null) {
            boolean had = lastFilled(session.inventory.getContents()) >= 0;
            session.inventory.clear();
            markDirty(session.inventory);
            return CompletableFuture.completedFuture(had);
        }
        String server = options.server().get();
        long expiry = lockExpiry();
        return tasks.hop(CompletableFuture.supplyAsync(() -> {
            StoredInventoryRepository.LockResult lock = repository.lock(key, server, expiry);
            if (!lock.acquired()) throw new OpenException(Failure.OPEN_ELSEWHERE, lock.holder());
            try {
                boolean had = lastFilled(repository.load(key).contents()) >= 0;
                repository.save(key, label, new ItemStack[0]);
                return had;
            } finally {
                repository.unlock(key, server);
            }
        }, storage));
    }

    /**
     * Marks an open inventory as changed and saves it on the next tick, after the click has moved the
     * items. Call it for every click and drag whose top inventory is a session's; others are ignored.
     *
     * @param inventory the top inventory of a click or drag
     */
    public void markDirty(Inventory inventory) {
        Session session = sessionOf(inventory);
        if (session == null) return;
        session.dirty = true;
        if (session.saveScheduled) return;
        session.saveScheduled = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            session.saveScheduled = false;
            if (open.get(session.key) != session || !session.dirty) return;
            session.dirty = false;
            ItemStack[] contents = snapshot(session.inventory);
            Futures.log(CompletableFuture.runAsync(() -> repository.save(session.key, session.label, contents), storage),
                    "StoredInventorySessions#markDirty");
        });
    }

    /**
     * Saves and releases an inventory when its last viewer closes it. Others are ignored.
     *
     * @param inventory the closed inventory
     * @param closer    who closed it
     */
    public void onClose(Inventory inventory, HumanEntity closer) {
        Session session = sessionOf(inventory);
        if (session == null || open.get(session.key) != session) return;
        for (HumanEntity viewer : inventory.getViewers()) {
            if (!viewer.equals(closer)) return;
        }
        finish(session);
    }

    @SuppressWarnings("unchecked")
    private @Nullable Session sessionOf(Inventory inventory) {
        if (!(inventory.getHolder(false) instanceof SessionHolder holder)) return null;
        // A holder of another plugin's sessions is never in this map.
        Session session = (Session) holder.session;
        return open.get(session.key) == session ? session : null;
    }

    private void finish(Session session) {
        open.remove(session.key);
        ItemStack[] contents = snapshot(session.inventory);
        String server = options.server().get();
        Futures.log(CompletableFuture.runAsync(() -> {
            repository.save(session.key, session.label, contents);
            repository.unlock(session.key, server);
        }, storage), "StoredInventorySessions#finish");
    }

    private void autosave() {
        String server = options.server().get();
        long expiry = lockExpiry();
        for (Session session : open.values()) {
            boolean save = session.dirty;
            session.dirty = false;
            ItemStack[] contents = save ? snapshot(session.inventory) : null;
            Futures.log(CompletableFuture.runAsync(() -> {
                if (contents != null) repository.save(session.key, session.label, contents);
                repository.refreshLock(session.key, server, expiry);
            }, storage), "StoredInventorySessions#autosave");
        }
    }

    /**
     * Returns whether an inventory is open on this server.
     *
     * @param key the inventory
     * @return {@code true} if open
     */
    public boolean isOpen(K key) {
        return open.containsKey(key);
    }

    /**
     * Returns whether {@code inventory} is a copy opened with {@link #openReadOnly}.
     *
     * @param inventory the inventory
     * @return {@code true} if clicks on it must be cancelled
     */
    public static boolean isReadOnly(Inventory inventory) {
        return inventory.getHolder(false) instanceof ReadOnlyHolder;
    }

    /**
     * Saves every open inventory and closes it for its viewers. Call it on shutdown, before the
     * executors drain, so the saves finish before the database closes.
     */
    public void shutdown() {
        if (autosave != null) autosave.cancel();
        List<Session> sessions = new ArrayList<>(open.values());
        for (Session session : sessions) {
            finish(session);
            for (HumanEntity viewer : new ArrayList<>(session.inventory.getViewers())) viewer.closeInventory();
        }
    }

    private static ItemStack[] snapshot(Inventory inventory) {
        ItemStack[] contents = inventory.getContents();
        ItemStack[] copy = new ItemStack[contents.length];
        for (int slot = 0; slot < contents.length; slot++) {
            copy[slot] = contents[slot] == null ? null : contents[slot].clone();
        }
        return copy;
    }
}
