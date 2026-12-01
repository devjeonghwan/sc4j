package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one button of a {@link CommandCard}: its shown label, its hotkey, the {@link CommandAction} it runs, for example an
 * {@link org.fogofwarlabs.sc4j.engine.client.command.OrderAction} of one order type, and how it finds its icon in the theme's icon catalog
 * ({@link HudStyles#ICONS}), for example the icon of the unit type it trains.
 */
public final class CommandButton {
    /**
     * Finds the icon of a button in an icon catalog.
     */
    @FunctionalInterface
    public interface IconLookup {
        /**
         * Finds the icon.
         *
         * @param icons the icon catalog of the theme
         * @return the icon, or {@code null} if the catalog has none
         */
        @Nullable Icon find(@NotNull IconCatalog icons);
    }

    private final @NotNull String label;
    private final @Nullable Key hotkey;
    private final @NotNull CommandAction action;
    private final @Nullable IconLookup icon;

    /**
     * Creates a {@link CommandButton} instance without icon.
     *
     * @param label  the shown label
     * @param hotkey the key that presses the button without modifiers, or {@code null} for none
     * @param action the action the button runs
     */
    public CommandButton(@NotNull String label, @Nullable Key hotkey, @NotNull CommandAction action) {
        this(label, hotkey, action, null);
    }

    /**
     * Creates a {@link CommandButton} instance.
     *
     * @param label  the shown label
     * @param hotkey the key that presses the button without modifiers, or {@code null} for none
     * @param action the action the button runs
     * @param icon   the lookup of the button's icon, or {@code null} for a button that shows its label
     */
    public CommandButton(@NotNull String label, @Nullable Key hotkey, @NotNull CommandAction action, @Nullable IconLookup icon) {
        this.label  = label;
        this.hotkey = hotkey;
        this.action = action;
        this.icon   = icon;
    }

    /**
     * @return the shown label
     */
    public @NotNull String getLabel() {
        return this.label;
    }

    /**
     * @return the key that presses the button without modifiers, or {@code null} for none
     */
    public @Nullable Key getHotkey() {
        return this.hotkey;
    }

    /**
     * @return the action the button runs
     */
    public @NotNull CommandAction getAction() {
        return this.action;
    }


    /**
     * Finds the button's icon in an icon catalog.
     *
     * @param icons the icon catalog of the theme
     * @return the icon, or {@code null} if the button has no icon lookup or the catalog has none
     */
    public @Nullable Icon findIcon(@NotNull IconCatalog icons) {
        IconLookup lookup = this.icon;

        return lookup != null ? lookup.find(icons) : null;
    }
}
