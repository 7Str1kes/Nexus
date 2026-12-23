package org.glstudio.nexus.modules.exchange;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.glstudio.nexus.utils.InventoryUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A window where two players put items, agree and swap them, such as a trade. Both see the same
 * inventory, and every click on it is cancelled ({@link ExchangeWindowListener}): the window moves the
 * items itself, a whole stack (left click) or one item (right click), from the player's inventory to
 * their side and back, so no vanilla click (drag, number keys, double click, off-hand) can copy or lose
 * an item. Offered items live only in this window until it completes or is cancelled, and both players
 * always end with exactly one side:
 * <ul>
 *     <li>any change to the offers makes both players not ready and stops the countdown;</li>
 *     <li>when both are ready a countdown of {@link #countdownSeconds()} runs, and then
 *     {@link #beforeComplete()} and {@link #onComplete(ItemStack[], ItemStack[])};</li>
 *     <li>closing the window, leaving or dying cancels it and gives everything back (to the death drops
 *     of a player who died without keeping their inventory).</li>
 * </ul>
 * A plugin draws its buttons in {@link #draw()} and handles them in {@link #onButton(Player, int)}.
 * Main thread only.
 */
public abstract class ExchangeWindow implements InventoryHolder {

    /** Cancel reason: a player closed the window. */
    public static final String CLOSED = "closed";
    /** Cancel reason: a player left the server. */
    public static final String QUIT = "quit";
    /** Cancel reason: a player died. */
    public static final String DIED = "died";

    /** Where the window is. */
    public enum State {
        /** Players can change it. */
        OPEN,
        /** Finished: completed or cancelled. Nothing changes any more. */
        CLOSED
    }

    /** The plugin. */
    protected final JavaPlugin plugin;
    private final Player left;
    private final Player right;
    private final List<Integer> leftSlots;
    private final List<Integer> rightSlots;
    private final Inventory inventory;
    private final Set<UUID> away = new HashSet<>();
    private boolean leftReady;
    private boolean rightReady;
    private State state = State.OPEN;
    private @Nullable BukkitTask countdown;
    private int secondsLeft;

    /**
     * Creates the window; {@link #open()} shows it. The two sides get the same number of slots: a slot
     * in both lists stays on the left, and the longer list is cut.
     *
     * @param plugin     the plugin
     * @param left       one player, usually who asked
     * @param right      the other player
     * @param size       the inventory size, a multiple of 9 up to 54
     * @param title      the inventory title
     * @param leftSlots  the slots of the left player's offer
     * @param rightSlots the slots of the right player's offer
     */
    protected ExchangeWindow(JavaPlugin plugin, Player left, Player right, int size, Component title,
                             List<Integer> leftSlots, List<Integer> rightSlots) {
        this.plugin = plugin;
        this.left = left;
        this.right = right;
        List<Integer> leftUsable = leftSlots.stream().filter(slot -> slot >= 0 && slot < size).distinct().toList();
        List<Integer> rightUsable = new ArrayList<>(rightSlots.stream().filter(slot -> slot >= 0 && slot < size).distinct().toList());
        rightUsable.removeAll(leftUsable);
        int pairs = Math.min(leftUsable.size(), rightUsable.size());
        this.leftSlots = List.copyOf(leftUsable.subList(0, pairs));
        this.rightSlots = List.copyOf(rightUsable.subList(0, pairs));
        this.inventory = Bukkit.createInventory(this, size, title);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    // ─── what plugins fill in ───────────────────────────────────────────────────

    /**
     * Draws everything but the offers: heads, ready buttons, decoration. Called after every change;
     * use {@link #setButton(int, ItemStack)}, which never covers an offer slot.
     */
    protected abstract void draw();

    /**
     * Handles a click on a slot of the window that is not an offer slot.
     *
     * @param player who clicked
     * @param slot   the raw slot
     */
    protected abstract void onButton(Player player, int slot);

    /**
     * Runs once the countdown ends with both players ready, before anything moves: the place to take
     * money. Returning {@code false} stops the exchange; call {@link #cancel(String, Player)} to end it.
     *
     * @return {@code true} to go on
     */
    protected boolean beforeComplete() {
        return true;
    }

    /**
     * Runs once the exchange is final. The items are already out of the window; give them (usually each
     * side to the other player with {@link InventoryUtils#giveOrDrop}).
     *
     * @param leftItems  what the left player offered, copies
     * @param rightItems what the right player offered, copies
     */
    protected abstract void onComplete(ItemStack[] leftItems, ItemStack[] rightItems);

    /**
     * Runs once the exchange is cancelled, after both players got their items back. Tell them why.
     *
     * @param reason {@link #CLOSED}, {@link #QUIT}, {@link #DIED} or the plugin's own
     * @param cause  the player who caused it
     */
    protected abstract void onCancelled(String reason, Player cause);

    /**
     * Returns whether a player may offer an item; tell them why not before returning {@code false}.
     *
     * @param player who offers it
     * @param item   the item
     * @return {@code true} to accept it
     */
    protected boolean mayOffer(Player player, ItemStack item) {
        return true;
    }

    /**
     * Called when a player's side has no room for what they offered.
     *
     * @param player the player
     */
    protected void onSideFull(Player player) {
    }

    /**
     * Called when a player's inventory has no room for an item taken back.
     *
     * @param player the player
     */
    protected void onNoRoom(Player player) {
    }

    /**
     * Returns how many seconds the countdown lasts once both are ready; 0 completes at once.
     *
     * @return the seconds
     */
    protected int countdownSeconds() {
        return 3;
    }

    // ─── state ──────────────────────────────────────────────────────────────────

    /**
     * Returns the left player.
     *
     * @return the player
     */
    public final Player left() {
        return left;
    }

    /**
     * Returns the right player.
     *
     * @return the player
     */
    public final Player right() {
        return right;
    }

    /**
     * Returns the other player.
     *
     * @param player one of them
     * @return the other one
     */
    public final Player other(Player player) {
        return isLeft(player) ? right : left;
    }

    /**
     * Returns whether a player is the left one.
     *
     * @param player the player
     * @return {@code true} for the left player
     */
    public final boolean isLeft(HumanEntity player) {
        return player.getUniqueId().equals(left.getUniqueId());
    }

    /**
     * Returns where the window is.
     *
     * @return the state
     */
    public final State state() {
        return state;
    }

    /**
     * Returns whether a player marked themselves ready.
     *
     * @param player the player
     * @return {@code true} if ready
     */
    public final boolean isReady(HumanEntity player) {
        return isLeft(player) ? leftReady : rightReady;
    }

    /**
     * Returns the seconds the countdown has left.
     *
     * @return the seconds, 0 when it does not run
     */
    public final int secondsLeft() {
        return secondsLeft;
    }

    /**
     * Returns the offer slots of a player.
     *
     * @param player the player
     * @return the slots
     */
    public final List<Integer> offerSlots(HumanEntity player) {
        return isLeft(player) ? leftSlots : rightSlots;
    }

    /**
     * Returns whether a slot holds an offer of either player.
     *
     * @param slot the raw slot
     * @return {@code true} for an offer slot
     */
    public final boolean isOffer(int slot) {
        return leftSlots.contains(slot) || rightSlots.contains(slot);
    }

    // ─── opening and clicks ─────────────────────────────────────────────────────

    /**
     * Shows the window to both players.
     */
    public void open() {
        draw();
        left.openInventory(inventory);
        right.openInventory(inventory);
    }

    /**
     * Handles a click on the window or on the player's own inventory while it is open. The listener
     * has already cancelled it. Only left, right and shift clicks do anything.
     *
     * @param event the click
     */
    public final void handleClick(InventoryClickEvent event) {
        if (state != State.OPEN || !(event.getWhoClicked() instanceof Player player)) return;
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) {
            return;
        }
        boolean one = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
        Inventory clicked = event.getClickedInventory();
        if (clicked == null) return;
        if (clicked instanceof PlayerInventory) {
            offer(player, event.getSlot(), one);
            return;
        }
        int slot = event.getRawSlot();
        if (offerSlots(player).contains(slot)) {
            takeBack(player, slot, one);
        } else if (!isOffer(slot)) {
            onButton(player, slot);
        }
    }

    private void offer(Player player, int inventorySlot, boolean one) {
        PlayerInventory own = player.getInventory();
        ItemStack stack = own.getItem(inventorySlot);
        if (stack == null || stack.getType().isAir()) return;
        if (!mayOffer(player, stack)) return;
        int wanted = one ? 1 : stack.getAmount();
        int placed = 0;
        // First top up the same items already offered, then use free slots.
        for (int slot : offerSlots(player)) {
            if (placed >= wanted) break;
            ItemStack there = inventory.getItem(slot);
            if (there != null && there.isSimilar(stack) && there.getAmount() < there.getMaxStackSize()) {
                int add = Math.min(wanted - placed, there.getMaxStackSize() - there.getAmount());
                there.setAmount(there.getAmount() + add);
                inventory.setItem(slot, there);
                placed += add;
            }
        }
        for (int slot : offerSlots(player)) {
            if (placed >= wanted) break;
            ItemStack there = inventory.getItem(slot);
            if (there == null || there.getType().isAir()) {
                ItemStack put = stack.clone();
                int add = Math.min(wanted - placed, put.getMaxStackSize());
                put.setAmount(add);
                inventory.setItem(slot, put);
                placed += add;
            }
        }
        if (placed == 0) {
            onSideFull(player);
            return;
        }
        if (placed >= stack.getAmount()) {
            own.setItem(inventorySlot, null);
        } else {
            stack.setAmount(stack.getAmount() - placed);
            own.setItem(inventorySlot, stack);
        }
        changed();
    }

    private void takeBack(Player player, int slot, boolean one) {
        ItemStack there = inventory.getItem(slot);
        if (there == null || there.getType().isAir()) return;
        int amount = one ? 1 : there.getAmount();
        ItemStack moving = there.clone();
        moving.setAmount(amount);
        int notMoved = 0;
        for (ItemStack leftover : player.getInventory().addItem(moving).values()) notMoved += leftover.getAmount();
        int moved = amount - notMoved;
        if (moved == 0) {
            onNoRoom(player);
            return;
        }
        if (moved >= there.getAmount()) {
            inventory.setItem(slot, null);
        } else {
            there.setAmount(there.getAmount() - moved);
            inventory.setItem(slot, there);
        }
        changed();
    }

    // ─── readiness and countdown ────────────────────────────────────────────────

    /**
     * Marks a player ready or not; when both are, the countdown starts.
     *
     * @param player the player
     */
    public final void toggleReady(Player player) {
        if (state != State.OPEN) return;
        if (isLeft(player)) leftReady = !leftReady;
        else rightReady = !rightReady;
        if (leftReady && rightReady) startCountdown();
        else stopCountdown();
        if (state == State.OPEN) draw();
    }

    /**
     * Makes both players not ready, stops the countdown and redraws. Call it after any change to what
     * is offered outside the item slots, such as money.
     */
    public final void changed() {
        leftReady = false;
        rightReady = false;
        stopCountdown();
        draw();
    }

    /**
     * Makes both players not ready without changing the offers. The listener uses it when a player
     * closes the window, until the cancel on the next tick.
     */
    public final void hold() {
        if (state == State.OPEN) changed();
    }

    private void startCountdown() {
        stopCountdown();
        secondsLeft = countdownSeconds();
        if (secondsLeft <= 0) {
            complete();
            return;
        }
        countdown = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.OPEN || !leftReady || !rightReady) {
                stopCountdown();
                return;
            }
            secondsLeft--;
            if (secondsLeft <= 0) {
                stopCountdown();
                complete();
            } else {
                draw();
            }
        }, 20L, 20L);
    }

    private void stopCountdown() {
        if (countdown != null) {
            countdown.cancel();
            countdown = null;
        }
        secondsLeft = 0;
    }

    private void complete() {
        if (state != State.OPEN || !leftReady || !rightReady) return;
        if (!left.isOnline() || !right.isOnline()) {
            cancel(QUIT, left.isOnline() ? right : left);
            return;
        }
        if (!beforeComplete() || state != State.OPEN) return;
        // From here nothing can stop it: take the items out of the window before anyone gets them.
        state = State.CLOSED;
        ItemStack[] leftItems = takeAll(leftSlots);
        ItemStack[] rightItems = takeAll(rightSlots);
        closeViews();
        onComplete(leftItems, rightItems);
    }

    // ─── stepping away ──────────────────────────────────────────────────────────

    /**
     * Closes the window for a player without cancelling, so they can type something in chat. Bring
     * them back with {@link #comeBack(Player)}.
     *
     * @param player the player
     */
    public final void stepAway(Player player) {
        away.add(player.getUniqueId());
        player.closeInventory();
    }

    /**
     * Opens the window again for a player who stepped away, if it is still open.
     *
     * @param player the player
     */
    public final void comeBack(Player player) {
        away.remove(player.getUniqueId());
        if (state == State.OPEN && player.isOnline()) player.openInventory(inventory);
    }

    /**
     * Returns whether a player closed the window with {@link #stepAway(Player)}.
     *
     * @param player the player
     * @return {@code true} while away
     */
    public final boolean isAway(HumanEntity player) {
        return away.contains(player.getUniqueId());
    }

    // ─── cancel ─────────────────────────────────────────────────────────────────

    /**
     * Cancels the exchange and gives each player back what they offered.
     *
     * @param reason {@link #CLOSED}, {@link #QUIT}, {@link #DIED} or the plugin's own
     * @param cause  the player who caused it
     */
    public final void cancel(String reason, Player cause) {
        cancel(reason, cause, null);
    }

    /**
     * Cancels the exchange; a player who died without keeping their inventory gets their items in their
     * death drops, so they are not wiped with it.
     *
     * @param reason     {@link #CLOSED}, {@link #QUIT}, {@link #DIED} or the plugin's own
     * @param cause      the player who caused it
     * @param deathDrops the drops of {@code cause}, or {@code null}
     */
    public final void cancel(String reason, Player cause, @Nullable List<ItemStack> deathDrops) {
        if (state != State.OPEN) return;
        state = State.CLOSED;
        stopCountdown();
        ItemStack[] leftItems = takeAll(leftSlots);
        ItemStack[] rightItems = takeAll(rightSlots);
        closeViews();
        giveBack(left, leftItems, deathDrops != null && cause.equals(left) ? deathDrops : null);
        giveBack(right, rightItems, deathDrops != null && cause.equals(right) ? deathDrops : null);
        onCancelled(reason, cause);
    }

    private static void giveBack(Player player, ItemStack[] items, @Nullable List<ItemStack> deathDrops) {
        if (deathDrops != null) {
            for (ItemStack item : items) if (item != null) deathDrops.add(item);
            return;
        }
        InventoryUtils.giveOrDrop(player, items);
    }

    private ItemStack[] takeAll(List<Integer> slots) {
        List<ItemStack> items = new ArrayList<>();
        for (int slot : slots) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && !item.getType().isAir()) items.add(item.clone());
            inventory.setItem(slot, null);
        }
        return items.toArray(ItemStack[]::new);
    }

    private void closeViews() {
        for (HumanEntity viewer : new ArrayList<>(inventory.getViewers())) viewer.closeInventory();
    }

    // ─── drawing helpers ────────────────────────────────────────────────────────

    /**
     * Puts an item in a slot that is not an offer slot.
     *
     * @param slot the raw slot; ignored when it is an offer slot or outside the window
     * @param item the item, or {@code null} to empty it
     */
    protected final void setButton(int slot, @Nullable ItemStack item) {
        if (slot >= 0 && slot < inventory.getSize() && !isOffer(slot)) inventory.setItem(slot, item);
    }

    /**
     * Puts an item in every empty slot that is not an offer slot.
     *
     * @param item the filler, or {@code null} to do nothing
     */
    protected final void fillEmpty(@Nullable ItemStack item) {
        if (item == null) return;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (isOffer(slot)) continue;
            ItemStack there = inventory.getItem(slot);
            if (there == null || there.getType().isAir()) inventory.setItem(slot, item);
        }
    }
}
