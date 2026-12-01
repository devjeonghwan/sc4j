package org.fogofwarlabs.sc4j.engine.content.requirement.declarative;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.content.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.content.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.content.requirement.StandardRequirementResult;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Checks requirements from data: the engine default {@link RequirementSystem}.
 * <p>
 * A check runs the built-in check of the action on the game's player tables ({@link PlayerProperties}) first and then the
 * {@link Requirement} the mod declared for the type, if any:
 * <ul>
 *     <li>{@link RequirementAction#BUILD_UNIT}: the unit type must be available to the player.</li>
 *     <li>{@link RequirementAction#RESEARCH_UPGRADE}: the player's level must be below the maximum level.</li>
 *     <li>{@link RequirementAction#RESEARCH_TECH}: the tech must be available and not researched yet.</li>
 *     <li>{@link RequirementAction#USE_TECH}: the tech must be researched.</li>
 *     <li>{@link RequirementAction#ISSUE_ORDER}: no built-in check.</li>
 * </ul>
 * The declared requirements are resolved to arrays by type index when the system is attached; a check is then two
 * array reads and the conditions, without allocation.
 */
public final class DeclarativeRequirementSystem implements RequirementSystem {
    /**
     * Holds the per-player columns the built-in checks read, resolved when the system is attached.
     */
    private static final class PlayerColumns {
        private final @NotNull BooleanColumn unitAvailable;
        private final int unitTypeCount;
        private final @NotNull IntColumn upgradeLevel;
        private final @NotNull IntColumn maximumUpgradeLevel;
        private final int upgradeCount;
        private final @NotNull BooleanColumn techAvailable;
        private final @NotNull BooleanColumn techResearched;
        private final int techCount;

        private PlayerColumns(@NotNull GameContent content) {
            PlayerTable<UnitType> units = content.getPlayerTable(UnitType.KIND);
            PlayerTable<UpgradeType> upgrades = content.getPlayerTable(UpgradeType.KIND);
            PlayerTable<TechType> techs = content.getPlayerTable(TechType.KIND);

            this.unitAvailable       = units.getColumn(PlayerProperties.UNIT_AVAILABLE);
            this.unitTypeCount       = units.getTypeCount();
            this.upgradeLevel        = upgrades.getColumn(PlayerProperties.UPGRADE_LEVEL);
            this.maximumUpgradeLevel = upgrades.getColumn(PlayerProperties.MAXIMUM_UPGRADE_LEVEL);
            this.upgradeCount        = upgrades.getTypeCount();
            this.techAvailable       = techs.getColumn(PlayerProperties.TECH_AVAILABLE);
            this.techResearched      = techs.getColumn(PlayerProperties.TECH_RESEARCHED);
            this.techCount           = techs.getTypeCount();
        }
    }

    private static @NotNull RequirementResult checkBuiltIn(@NotNull PlayerColumns progress, @NotNull RequirementAction action, int typeIndex,
                                                           int player) {
        return switch (action) {
            case BUILD_UNIT -> progress.unitAvailable.get(player * progress.unitTypeCount + typeIndex)
                               ? StandardRequirementResult.MET
                               : StandardRequirementResult.UNAVAILABLE;
            case RESEARCH_UPGRADE -> {
                int row = player * progress.upgradeCount + typeIndex;

                yield progress.upgradeLevel.get(row) < progress.maximumUpgradeLevel.get(row)
                      ? StandardRequirementResult.MET
                      : StandardRequirementResult.MAXIMUM_LEVEL_REACHED;
            }
            case RESEARCH_TECH -> {
                int row = player * progress.techCount + typeIndex;

                if (!progress.techAvailable.get(row)) {
                    yield StandardRequirementResult.UNAVAILABLE;
                }

                yield progress.techResearched.get(row) ? StandardRequirementResult.ALREADY_RESEARCHED : StandardRequirementResult.MET;
            }
            case USE_TECH -> progress.techResearched.get(player * progress.techCount + typeIndex)
                             ? StandardRequirementResult.MET
                             : StandardRequirementResult.MISSING_TECH;
            case ISSUE_ORDER -> StandardRequirementResult.MET;
        };
    }

    private final @NotNull DeclarativeRequirements requirements;

    private @Nullable GameContent content;
    private @Nullable PlayerColumns progress;
    private @NotNull TypeRegistry<?> @Nullable [] registries;
    private @Nullable Requirement @Nullable [] @NotNull [] resolved;

    /**
     * Creates a {@link DeclarativeRequirementSystem} instance; it is attached to its game afterwards.
     *
     * @param requirements the declared requirements, shared by every game
     */
    public DeclarativeRequirementSystem(@NotNull DeclarativeRequirements requirements) {
        this.requirements = requirements;

        this.content    = null;
        this.progress   = null;
        this.registries = null;
        this.resolved   = null;
    }

    /**
     * Resolves the game content and the declared requirements by type index.
     *
     * @param game the game
     * @throws IllegalArgumentException if a requirement names a type that is not registered
     */
    @Override
    public void attach(@NotNull Game game) {
        GameContent gameContent = game.getContent();
        ContentDefinition definition = gameContent.getDefinition();
        RequirementAction[] actions = RequirementAction.values();
        TypeRegistry<?>[] byActionRegistries = new TypeRegistry<?>[actions.length];
        Requirement[][] byAction = new Requirement[actions.length][];

        for (RequirementAction action : actions) {
            TypeRegistry<?> registry = switch (action) {
                case BUILD_UNIT -> definition.getTypes(UnitType.KIND);
                case RESEARCH_UPGRADE -> definition.getTypes(UpgradeType.KIND);
                case RESEARCH_TECH, USE_TECH -> definition.getTypes(TechType.KIND);
                case ISSUE_ORDER -> definition.getTypes(OrderType.KIND);
            };

            byActionRegistries[action.ordinal()] = registry;
            byAction[action.ordinal()]           = this.requirements.resolve(action, registry);
        }

        this.content    = gameContent;
        this.progress   = new PlayerColumns(gameContent);
        this.registries = byActionRegistries;
        this.resolved   = byAction;
    }

    /**
     * Checks whether a player may do an action with a type: the built-in check of the action, then the declared
     * requirement of the type.
     *
     * @param action the action
     * @param type   the type, of the content kind the action names
     * @param player the player
     * @param actor  the acting unit, whose type the declared requirement tests, or {@code null} without one
     * @return the result; {@link RequirementResult#isMet()} if the player may do it
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull RequirementResult check(@NotNull RequirementAction action, @NotNull ContentType type, @NotNull Player player, @Nullable Unit actor) {
        GameContent gameContent = this.content;
        PlayerColumns playerColumns = this.progress;
        TypeRegistry<?>[] byActionRegistries = this.registries;
        Requirement[][] byAction = this.resolved;

        if (gameContent == null || playerColumns == null || byActionRegistries == null || byAction == null) {
            throw Exceptions.newIllegalStateException("The requirement system is not attached.");
        }

        int typeIndex = byActionRegistries[action.ordinal()].indexOf(type);

        if (typeIndex == TypeRegistry.NO_INDEX) {
            throw Exceptions.newIllegalArgumentException("The type {0} of {1} is not registered.", type, action);
        }

        RequirementResult builtIn = checkBuiltIn(playerColumns, action, typeIndex, player.getIndex());

        if (!builtIn.isMet()) {
            return builtIn;
        }

        Requirement requirement = byAction[action.ordinal()][typeIndex];

        if (requirement == null) {
            return StandardRequirementResult.MET;
        }

        return requirement.test(gameContent, player, actor != null ? actor.getType() : null);
    }
}
