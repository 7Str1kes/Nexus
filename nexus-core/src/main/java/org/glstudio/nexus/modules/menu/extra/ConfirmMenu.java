package org.glstudio.nexus.modules.menu.extra;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.glstudio.nexus.modules.menu.Menu;
import org.glstudio.nexus.modules.menu.MenuManager;
import org.glstudio.nexus.modules.menu.button.Button;
import org.glstudio.nexus.modules.menu.button.ButtonBuilder;
import org.glstudio.nexus.modules.menu.config.MenuConfig;
import org.glstudio.nexus.modules.menu.placeholder.Placeholders;
import org.glstudio.nexus.utils.CC;
import org.glstudio.nexus.utils.TextFormat;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A generic yes/no confirmation dialog: a display item, a confirm button and a cancel button.
 * Guarded against double-firing (a fast double click only ever triggers one outcome), and treats
 * closing the menu without deciding as an implicit cancel.
 *
 * <p>Build one with {@link #builder(MenuManager, Player)}, or lay it out from a menu file with
 * {@link #fromConfig(MenuManager, Player, MenuConfig, Object...)}.
 */
public final class ConfirmMenu extends Menu {

    private final int displaySlot;
    private final ItemStack displayItem;
    private final List<Integer> confirmSlots;
    private final ItemStack confirmItem;
    private final List<Integer> cancelSlots;
    private final ItemStack cancelItem;
    private final ItemStack borderItem;
    private final Map<Integer, ItemStack> extraItems;
    private final Map<Integer, Button> actionButtons;
    private final Runnable onConfirm;
    private final Runnable onCancel;
    private final Runnable onClosed;

    private final AtomicBoolean decided = new AtomicBoolean(false);

    private ConfirmMenu(MenuManager manager, Player viewer, String title, int size,
                         int displaySlot, ItemStack displayItem,
                         List<Integer> confirmSlots, ItemStack confirmItem,
                         List<Integer> cancelSlots, ItemStack cancelItem,
                         ItemStack borderItem, ItemStack fillerItem, ItemStack innerFillerItem,
                         Map<Integer, ItemStack> extraItems,
                         Map<Integer, Button> actionButtons, Runnable onConfirm, Runnable onCancel, Runnable onClosed) {
        super(manager, viewer, title, size);
        setFiller(fillerItem);
        setInnerFiller(innerFillerItem);
        this.displaySlot = displaySlot;
        this.displayItem = displayItem;
        this.confirmSlots = List.copyOf(confirmSlots);
        this.confirmItem = confirmItem;
        this.cancelSlots = List.copyOf(cancelSlots);
        this.cancelItem = cancelItem;
        this.borderItem = borderItem;
        this.extraItems = extraItems;
        this.actionButtons = Map.copyOf(actionButtons);
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        this.onClosed = onClosed;
    }

    private void decide(boolean confirmed) {
        if (!decided.compareAndSet(false, true)) return;
        close();
        if (confirmed) {
            if (onConfirm != null) onConfirm.run();
        } else {
            if (onCancel != null) onCancel.run();
        }
    }

    @Override
    protected void render() {
        clear();
        if (borderItem != null) fillBorder(borderItem);
        if (extraItems != null) {
            for (Map.Entry<Integer, ItemStack> entry : extraItems.entrySet()) {
                place(entry.getKey(), Button.of(entry.getValue()));
            }
        }
        place(actionButtons);
        if (displayItem != null && displaySlot >= 0) place(displaySlot, Button.of(displayItem));
        if (confirmItem != null) {
            Button confirm = Button.of(confirmItem, () -> decide(true));
            for (int slot : confirmSlots) if (slot >= 0) place(slot, confirm);
        }
        if (cancelItem != null) {
            Button cancel = Button.of(cancelItem, () -> decide(false));
            for (int slot : cancelSlots) if (slot >= 0) place(slot, cancel);
        }
    }

    @Override
    protected void onClose() {
        // Closed without a decision (escape, another menu, disconnect via close-on-quit): runs once,
        // the cancel action unless the builder set a different one for closing.
        if (!decided.compareAndSet(false, true)) return;
        Runnable action = onClosed != null ? onClosed : onCancel;
        if (action != null) action.run();
    }

    /**
     * Starts building a dialog.
     *
     * @param manager the plugin's menu manager
     * @param viewer  the player who decides
     * @return the builder
     */
    public static Builder builder(MenuManager manager, Player viewer) {
        return new Builder(manager, viewer);
    }

    /**
     * Starts a dialog laid out by a menu file: {@code title}, {@code size} (27 by default),
     * {@code filler} (and {@code inner-filler} for another colour off the outer ring), the items
     * {@code items.display}, {@code items.confirm} and {@code items.cancel}
     * (each with {@code slot} or {@code slots}), and the decorative {@code extra} section. Any of them can be turned off with {@code none}
     * ({@link MenuConfig#isDisabled(String)}). Set what happens with {@link Builder#onConfirm(Runnable)}
     * and {@link Builder#onCancel(Runnable)}, and replace the display item with
     * {@link Builder#display(ItemStack)} when it shows something of the plugin, such as an item for sale.
     *
     * <p>Tokens written one by one in the call, with a {@code String} first ({@code "{number}", number}),
     * make Java pick {@link #fromConfig(MenuManager, Player, MenuConfig, String, Object...)} with the first
     * token as the section: the dialog then opens empty and titled "Confirm". Pass them as an {@code Object[]},
     * or call that overload with {@code ""} as the section.
     *
     * @param manager the plugin's menu manager
     * @param viewer  the player who decides
     * @param config  the menu file
     * @param pairs   alternating tokens and values for the title, names and lore
     * @return the builder
     */
    public static Builder fromConfig(MenuManager manager, Player viewer, MenuConfig config, Object... pairs) {
        return fromConfig(manager, viewer, config, "", pairs);
    }

    /**
     * Starts a dialog laid out by a section of a menu file, for a confirmation kept inside another
     * menu's file: the same keys as {@link #fromConfig(MenuManager, Player, MenuConfig, Object...)}, under
     * {@code root}.
     *
     * @param manager the plugin's menu manager
     * @param viewer  the player who decides
     * @param config  the menu file
     * @param root    the section holding the dialog, such as {@code confirm-delete}; {@code ""} for the file
     * @param pairs   alternating tokens and values for the title, names and lore
     * @return the builder
     */
    public static Builder fromConfig(MenuManager manager, Player viewer, MenuConfig config, String root, Object... pairs) {
        String p = root == null || root.isEmpty() ? "" : root + ".";
        String title = p.isEmpty() ? config.title("Confirm", pairs) : Placeholders.apply(config.string(p + "title", "Confirm"), pairs);
        Builder builder = builder(manager, viewer)
                .title(config.format() == TextFormat.MINIMESSAGE ? CC.legacy(CC.miniMessage(title)) : CC.t(title))
                .size(p.isEmpty() ? config.size(27) : config.integer(p + "size", 27))
                .filler(config.filler(p + "filler"))
                .innerFiller(config.filler(p + "inner-filler"));
        if (config.has(p + "items.display")) builder.display(config.slot(p + "items.display"), config.item(p + "items.display", pairs));
        builder.confirmSlots = config.slots(p + "items.confirm");
        builder.confirmItem = config.has(p + "items.confirm") ? config.item(p + "items.confirm", pairs) : null;
        builder.cancelSlots = config.slots(p + "items.cancel");
        builder.cancelItem = config.has(p + "items.cancel") ? config.item(p + "items.cancel", pairs) : null;
        Map<Integer, Button> extras = new HashMap<>();
        config.putExtras(extras, p + "extra");
        extras.forEach((slot, button) -> builder.extra(slot, button.getItem()));
        return builder;
    }

    /**
     * Convenience matching the shape every migrated plugin's own confirm-dialog helper used
     * before extending this class directly: a title, a display item, and confirm/cancel text
     * (lore optional) — confirm at slot 11 on lime concrete, cancel at slot 15 on red concrete,
     * display at slot 13, in a 27-slot dialog. Pass a border item to decorate the rest, or null
     * for none.
     *
     * @param manager      the plugin's menu manager
     * @param viewer       the player who decides
     * @param title        the dialog title
     * @param displayItem  the item shown in the middle, may be {@code null}
     * @param confirmName  name of the confirm button
     * @param confirmLore  lore of the confirm button, may be {@code null}
     * @param cancelName   name of the cancel button
     * @param borderItem   decorative border, may be {@code null}
     * @param onConfirm    run once on confirm
     * @param onCancel     run once on cancel or close
     */
    public static void confirm(MenuManager manager, Player viewer, String title, Button displayItem,
                                String confirmName, List<String> confirmLore, String cancelName,
                                ItemStack borderItem, Runnable onConfirm, Runnable onCancel) {
        Builder builder = builder(manager, viewer).title(title);
        if (displayItem != null) builder.display(13, displayItem.getItem());

        ItemStack confirmStack = ButtonBuilder.of(Material.LIME_CONCRETE)
                .name(confirmName)
                .lore(confirmLore == null ? List.of() : confirmLore)
                .toItemStack();
        ItemStack cancelStack = ButtonBuilder.of(Material.RED_CONCRETE)
                .name(cancelName)
                .toItemStack();

        builder.confirm(11, confirmStack, onConfirm).cancel(15, cancelStack, onCancel);
        if (borderItem != null) builder.border(borderItem);
        builder.open();
    }

    /**
     * Configures a {@link ConfirmMenu}.
     */
    public static final class Builder {
        private final MenuManager manager;
        private final Player viewer;
        private String title = "Confirm";
        private int size = 27;
        private int displaySlot = -1;
        private ItemStack displayItem;
        private List<Integer> confirmSlots = List.of(11);
        private ItemStack confirmItem;
        private List<Integer> cancelSlots = List.of(15);
        private ItemStack cancelItem;
        private final Map<Integer, Button> actionButtons = new HashMap<>();
        private ItemStack borderItem;
        private ItemStack fillerItem;
        private ItemStack innerFillerItem;
        private Map<Integer, ItemStack> extraItems;
        private Runnable onConfirm = () -> {
        };
        private Runnable onCancel = () -> {
        };
        private Runnable onClosed;

        private Builder(MenuManager manager, Player viewer) {
            this.manager = manager;
            this.viewer = viewer;
        }

        /**
         * Sets the title.
         *
         * @param title the title, legacy colour codes allowed
         * @return this builder
         */
        public Builder title(String title) {
            this.title = title;
            return this;
        }

        /**
         * Sets the size, 27 by default.
         *
         * @param size the size in slots
         * @return this builder
         */
        public Builder size(int size) {
            this.size = size;
            return this;
        }

        /**
         * Shows an informational item.
         *
         * @param slot the slot
         * @param item the item
         * @return this builder
         */
        public Builder display(int slot, ItemStack item) {
            this.displaySlot = slot;
            this.displayItem = item;
            return this;
        }

        /**
         * Replaces the informational item, keeping its slot (13 when none was set).
         *
         * @param item the item
         * @return this builder
         */
        public Builder display(ItemStack item) {
            if (displaySlot < 0) displaySlot = 13;
            this.displayItem = item;
            return this;
        }

        /**
         * Sets what happens on confirm, keeping the button.
         *
         * @param action run once on confirm
         * @return this builder
         */
        public Builder onConfirm(Runnable action) {
            this.onConfirm = action;
            return this;
        }

        /**
         * Sets what happens on cancel, keeping the button.
         *
         * @param action run once on cancel, and when the dialog is closed undecided unless {@link #onClosed(Runnable)} is set
         * @return this builder
         */
        public Builder onCancel(Runnable action) {
            this.onCancel = action;
            return this;
        }

        /**
         * Sets what happens when the dialog is closed without a decision, instead of the cancel action.
         *
         * @param action run once when closed undecided; {@code null} to run the cancel action
         * @return this builder
         */
        public Builder onClosed(Runnable action) {
            this.onClosed = action;
            return this;
        }

        /**
         * Sets the confirm button.
         *
         * @param slot   the slot
         * @param item   the item
         * @param action run once on confirm
         * @return this builder
         */
        public Builder confirm(int slot, ItemStack item, Runnable action) {
            this.confirmSlots = List.of(slot);
            this.confirmItem = item;
            this.onConfirm = action;
            return this;
        }

        /**
         * Sets the cancel button.
         *
         * @param slot   the slot
         * @param item   the item
         * @param action run once on cancel, and when the dialog is closed undecided unless {@link #onClosed(Runnable)} is set
         * @return this builder
         */
        public Builder cancel(int slot, ItemStack item, Runnable action) {
            this.cancelSlots = List.of(slot);
            this.cancelItem = item;
            this.onCancel = action;
            return this;
        }

        /**
         * Fills the border with a decorative item.
         *
         * @param item the item
         * @return this builder
         */
        public Builder border(ItemStack item) {
            this.borderItem = item;
            return this;
        }

        /**
         * Adds a button that does something without deciding, such as showing what an item holds.
         *
         * @param slots  the slots
         * @param item   the item
         * @param action run on every click
         * @return this builder
         */
        public Builder button(Collection<Integer> slots, ItemStack item, Runnable action) {
            Button button = Button.of(item, action);
            for (int slot : slots) actionButtons.put(slot, button);
            return this;
        }

        /**
         * Fills every slot without a button with a decorative item.
         *
         * @param item the item, or {@code null} for none
         * @return this builder
         */
        public Builder filler(ItemStack item) {
            this.fillerItem = item;
            return this;
        }

        /**
         * Fills the slots off the outer ring with another decorative item, so the filler only covers the
         * ring.
         *
         * @param item the item, or {@code null} to draw the filler everywhere
         * @return this builder
         */
        public Builder innerFiller(ItemStack item) {
            this.innerFillerItem = item;
            return this;
        }

        /**
         * Adds a decorative or informational item at a fixed slot.
         *
         * @param slot the slot
         * @param item the item
         * @return this builder
         */
        public Builder extra(int slot, ItemStack item) {
            if (this.extraItems == null) this.extraItems = new HashMap<>();
            this.extraItems.put(slot, item);
            return this;
        }

        /**
         * Creates the dialog without opening it.
         *
         * @return the dialog
         */
        public ConfirmMenu build() {
            return new ConfirmMenu(manager, viewer, title, size, displaySlot, displayItem,
                    confirmSlots, confirmItem, cancelSlots, cancelItem, borderItem, fillerItem, innerFillerItem,
                    extraItems, actionButtons,
                    onConfirm, onCancel, onClosed);
        }

        /**
         * Creates and opens the dialog.
         */
        public void open() {
            build().open();
        }

        /**
         * Creates the dialog and opens it on the next tick.
         */
        public void openLater() {
            build().openLater();
        }
    }
}
