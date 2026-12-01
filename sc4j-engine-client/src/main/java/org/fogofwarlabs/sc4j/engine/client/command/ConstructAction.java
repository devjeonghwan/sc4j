package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructBuildingCommandType;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Constructs a building with a selected worker: a targeted action whose target is the site's center, which submits one
 * {@link ConstructBuildingCommandType} command for the first selected worker ({@link UnitTag#WORKER}) the game's rules let build the type
 * ({@link PlayerActions#checkConstruction(Player, Unit, UnitType)}). While it waits for its target, the game screen shows the building's footprint
 * of the construction system's placement rules ({@link #getFootprintWidth()}, {@link #getFootprintHeight()}) under the pointer and points at the
 * snapped site; the game checks the command again when it runs. The action is refused ({@link #findRefusal}) while no selected worker may build
 * the type, with the verdict of the first selected worker of the player.
 */
public final class ConstructAction implements CommandAction {
    private final @NotNull Game game;
    private final @NotNull ConstructBuildingCommandType commandType;
    private final @NotNull UnitType buildingType;

    private final int footprintWidth;
    private final int footprintHeight;

    private final @NotNull PlayerActions actions;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull ProductionSystem production;
    private final @NotNull RefusalCache refusals;

    /**
     * Creates a {@link ConstructAction} instance; the footprint is the one of the game's placement rules
     * ({@link ConstructionSystem#getPlacementRules()}).
     *
     * @param game         the game the selected units belong to
     * @param commandType  the construction command of the mod's command stream
     * @param buildingType the building type
     */
    public ConstructAction(@NotNull Game game, @NotNull ConstructBuildingCommandType commandType, @NotNull UnitType buildingType) {
        ConstructionSystem gameConstruction = game.getSystem(ConstructionSystem.KEY);
        PlacementRules rules = gameConstruction.getPlacementRules();

        this.game         = game;
        this.commandType  = commandType;
        this.buildingType = buildingType;

        this.footprintWidth  = rules.getFootprintWidth(buildingType);
        this.footprintHeight = rules.getFootprintHeight(buildingType);

        this.actions      = game.getPlayerActions();
        this.construction = gameConstruction;
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.refusals     = new RefusalCache();
    }

    /**
     * @return the building type
     */
    public @NotNull UnitType getBuildingType() {
        return this.buildingType;
    }

    /**
     * @return the width of the building's footprint in world units
     */
    public int getFootprintWidth() {
        return this.footprintWidth;
    }

    /**
     * @return the height of the building's footprint in world units
     */
    public int getFootprintHeight() {
        return this.footprintHeight;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: construction needs its site
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Returns the resources the action spends.
     *
     * @return the cost of the building type in the game's construction system
     */
    @Override
    public @NotNull ResourceCost getCost() {
        return this.construction.getCost(this.buildingType);
    }

    /**
     * Returns the capacity of each kind the action's unit uses.
     *
     * @return the capacity amounts of the building type
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost() {
        return this.production.getCapacityCost(this.buildingType);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the translator's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Submits one construction command at the target for the first selected worker of the local player that may build the type.
     *
     * @param translator the translator: the local player, the selection and the command sink
     * @param target     the target the player pointed at, or {@code null} for an action without a target
     * @param queued     whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if the action took the target, {@code false} if it refused the target: without a target or if no selected worker may build the type
     */
    @Override
    public boolean issue(@NotNull CommandTranslator translator, @Nullable CommandTarget target, boolean queued) {
        Unit worker = this.findWorker(translator);

        if (target == null || worker == null) {
            return false;
        }

        translator.getSink().submit(translator.getPlayer(), this.commandType,
                                    this.commandType.create(this.game, worker, this.buildingType, target.getX(), target.getY()));

        return true;
    }

    /**
     * Finds why the action cannot run now for the translator's player and selection, for example a missing requirement or resource.
     * <p>
     * Without a selected worker that may build the type, the verdict of the game's rules for the first selected worker of the player.
     *
     * @param translator the translator: the local player and the selection
     * @return the refusal, or {@code null} if the action may run
     */
    @Override
    public @Nullable CommandRefusal findRefusal(@NotNull CommandTranslator translator) {
        Player player = translator.getPlayer();

        if (this.findWorker(translator) != null) {
            return null;
        }

        for (Unit unit : translator.getSelection().getUnits()) {
            if (unit.getOwner() == player && this.isWorker(unit)) {
                ActionVerdict verdict = this.actions.checkConstruction(player, unit, this.buildingType);

                return this.refusals.toRefusal(verdict);
            }
        }

        return null;
    }

    private @Nullable Unit findWorker(@NotNull CommandTranslator translator) {
        Player player = translator.getPlayer();

        for (Unit unit : translator.getSelection().getUnits()) {
            if (unit.getOwner() == player && this.isWorker(unit) && this.actions.checkConstruction(player, unit, this.buildingType).isAllowed()) {
                return unit;
            }
        }

        return null;
    }

    private boolean isWorker(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null && this.game.getContent().getTable(UnitType.KIND).has(UnitProperties.TAGS, type, UnitTag.WORKER);
    }
}
