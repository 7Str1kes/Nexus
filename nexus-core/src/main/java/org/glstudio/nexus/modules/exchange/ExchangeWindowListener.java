package org.glstudio.nexus.modules.exchange;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Function;

/**
 * Routes clicks on {@link ExchangeWindow}s of one plugin and cancels a window when one of its players
 * closes it, leaves or dies. Register one per plugin.
 */
public class ExchangeWindowListener implements Listener {

    private final JavaPlugin plugin;
    private final Function<UUID, @Nullable ExchangeWindow> windows;

    /**
     * Creates the listener.
     *
     * @param plugin  the plugin
     * @param windows finds the open window of a player, or {@code null}
     */
    public ExchangeWindowListener(JavaPlugin plugin, Function<UUID, @Nullable ExchangeWindow> windows) {
        this.plugin = plugin;
        this.windows = windows;
    }

    private static @Nullable ExchangeWindow windowOf(InventoryClickEvent event) {
        return event.getView().getTopInventory().getHolder(false) instanceof ExchangeWindow window ? window : null;
    }

    /**
     * Cancels every click while a window is open, including the player's own inventory, and lets the
     * window move the items.
     *
     * @param event the click
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        ExchangeWindow window = windowOf(event);
        if (window == null || window.plugin != plugin) return;
        event.setCancelled(true);
        window.handleClick(event);
    }

    /**
     * Blocks dragging while a window is open.
     *
     * @param event the drag
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof ExchangeWindow window && window.plugin == plugin) {
            event.setCancelled(true);
        }
    }

    /**
     * Cancels the window when a player closes it, unless they stepped away to type. The cancel waits a
     * tick: closing also happens when the player disconnects or dies, and those events come right
     * after with their own reason (and, for a death, the drops). Nobody is ready meanwhile, so the
     * exchange cannot complete in between.
     *
     * @param event the close
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof ExchangeWindow window) || window.plugin != plugin) return;
        if (window.state() != ExchangeWindow.State.OPEN || window.isAway(event.getPlayer())) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        window.hold();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (window.state() == ExchangeWindow.State.OPEN) {
                window.cancel(player.isOnline() ? ExchangeWindow.CLOSED : ExchangeWindow.QUIT, player);
            }
        });
    }

    /**
     * Cancels the window of a player who leaves.
     *
     * @param event the quit
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        ExchangeWindow window = windows.apply(event.getPlayer().getUniqueId());
        if (window != null) window.cancel(ExchangeWindow.QUIT, event.getPlayer());
    }

    /**
     * Cancels the window of a player who dies; their offered items go to their drops unless they keep
     * their inventory. Late, so another plugin's keep-inventory choice is already made.
     *
     * @param event the death
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        ExchangeWindow window = windows.apply(player.getUniqueId());
        if (window != null) window.cancel(ExchangeWindow.DIED, player, event.getKeepInventory() ? null : event.getDrops());
    }
}
