package org.glstudio.nexus.modules.inventory;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Where a plugin keeps the inventories that {@link StoredInventorySessions} opens: vaults, private
 * chests, editable copies. Every method blocks and is only called on the ordered executor given to the
 * sessions, so calls for one key never overlap or run out of order.
 *
 * @param <K> what names one inventory, such as an owner and a number
 */
public interface StoredInventoryRepository<K> {

    /**
     * Stored contents.
     *
     * @param contents the slots, possibly fewer than the inventory has
     * @param intact   {@code false} if the stored data could not be fully read; such an inventory is
     *                 never opened, so it is never saved over
     */
    record Loaded(ItemStack[] contents, boolean intact) {

        /**
         * Returns an empty, readable inventory, for one that was never stored.
         *
         * @return the contents
         */
        public static Loaded empty() {
            return new Loaded(new ItemStack[0], true);
        }
    }

    /**
     * The answer to a lock request.
     *
     * @param acquired whether this server holds the lock now
     * @param holder   the server holding it when it was not acquired, if known
     */
    record LockResult(boolean acquired, @Nullable String holder) {

        /** The lock was taken. */
        public static final LockResult ACQUIRED = new LockResult(true, null);
    }

    /**
     * Reads an inventory.
     *
     * @param key the inventory
     * @return its contents; {@link Loaded#empty()} if it was never stored
     */
    Loaded load(K key);

    /**
     * Stores an inventory.
     *
     * @param key      the inventory
     * @param label    a name stored with it, such as its owner's name
     * @param contents the slots
     */
    void save(K key, String label, ItemStack[] contents);

    /**
     * Takes the lock of an inventory for a server, if no other server holds an unexpired one. A server
     * that already holds it takes it again.
     *
     * @param key       the inventory
     * @param server    this server's name
     * @param expiresAt epoch milliseconds when the lock lapses unless refreshed
     * @return whether it was taken, and by whom it is held if not
     */
    LockResult lock(K key, String server, long expiresAt);

    /**
     * Extends a lock this server holds.
     *
     * @param key       the inventory
     * @param server    this server's name
     * @param expiresAt the new expiry, epoch milliseconds
     */
    void refreshLock(K key, String server, long expiresAt);

    /**
     * Releases a lock this server holds.
     *
     * @param key    the inventory
     * @param server this server's name
     */
    void unlock(K key, String server);
}
