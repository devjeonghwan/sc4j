package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconKind;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.faction.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the icon kinds the engine HUD widgets look up in an {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog}. A widget
 * shows text where the catalog has no icon.
 */
public final class HudIcons {
    /**
     * The icon of the command buttons of an order type.
     */
    public static final @NotNull IconKind<OrderType> ORDER = IconKind.of("order");
    /**
     * The icon of a unit type: the picture of the command buttons that train or build it and of its queue entries.
     */
    public static final @NotNull IconKind<UnitType> UNIT = IconKind.of("unit");
    /**
     * The portrait of a unit type, shown with its owner's team colour in the selection panel.
     */
    public static final @NotNull IconKind<UnitType> PORTRAIT = IconKind.of("portrait");
    /**
     * The icon of a resource kind in the resource bar.
     */
    public static final @NotNull IconKind<ResourceKind> RESOURCE = IconKind.of("resource");
    /**
     * The icon of a faction's supply in the resource bar.
     */
    public static final @NotNull IconKind<Faction> SUPPLY = IconKind.of("supply");
    /**
     * The icon of a command button without content subject, by the command name ({@link #CANCEL_COMMAND}, {@link #RALLY_COMMAND}).
     */
    public static final @NotNull IconKind<String> COMMAND = IconKind.of("command");
    /**
     * The command name of the cancel button.
     */
    public static final @NotNull String CANCEL_COMMAND = "cancel";
    /**
     * The command name of the rally button.
     */
    public static final @NotNull String RALLY_COMMAND = "rally";

    private HudIcons() {
    }
}
