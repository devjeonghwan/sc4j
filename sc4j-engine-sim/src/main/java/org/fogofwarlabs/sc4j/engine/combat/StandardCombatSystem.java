package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.property.CollisionShapeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.RuleSet;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageHit;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Attacks and deals damage with the weapon mounts of the unit types: the engine default {@link CombatSystem}. A mod registers it under
 * {@link CombatSystem#KEY} and registers an {@link AttackBehavior} for its attack order and a {@link GuardBehavior} for the idle order of its
 * fighting units. The system declares its unit columns ({@link #declareColumns}): hit points, kill counts, one ready tick per weapon mount up to
 * the largest mount count of the unit types.
 * {@snippet :
 * builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setSplashTargets(SplashTargets.ALL).build());
 *}
 * <p>
 * Hit points are a unit column of this system with eight fraction bits ({@link #FRACTION_BITS}), as are the points of the damage layers; the table
 * values are whole points. A unit is an enemy of another when its owner treats the other's owner as an enemy ({@link PlayerRelations#isEnemy}); a
 * unit without owner is nobody's enemy. A unit can attack only a target its owner detects by the game's visibility system
 * ({@link VisibilitySystem#isDetected}). A unit attacks a target with the first mount of its type ({@link UnitProperties#WEAPONS}) whose weapon filter
 * ({@link WeaponProperties#TARGETS}) and mount filter both select the target's type, by its movement layer ({@link UnitProperties#MOVEMENT_LAYER})
 * and tags ({@link UnitProperties#TAGS}); a unit without type is never a target. The range is the Euclidean distance between the collision boxes of
 * the two unit types around the unit positions ({@link UnitProperties#COLLISION}, {@code 0} when they touch; a unit without type is its position),
 * from the weapon's minimum range up to its maximum range after the {@link Stat#WEAPON_RANGE} modifiers. Each mount of a unit has its own cooldown in
 * its unit column ({@link #getReadyTickColumn}); a mount fires when its column says it is ready, and is ready again after the weapon's cooldown after
 * the {@link Stat#WEAPON_COOLDOWN} modifiers, at least one tick. A unit acquires the nearest unit it can attack within its target acquisition range
 * after the {@link Stat#TARGET_ACQUISITION_RANGE} modifiers, found through the game's spatial index ({@link #findTarget}). The modifiers are the
 * content's rule set ({@link RuleSet}). A fired weapon with a projectile launches it with the game's projectile system ({@link #fireWeapon}).
 * The system is the targeting ({@link Targeting}) and the weapon role ({@link WeaponFire}) of the game's combat.
 * <p>
 * A weapon hit ({@link #dealWeaponDamage}): the damage is the weapon damage after the {@link Stat#WEAPON_DAMAGE} modifiers times the damage factor.
 * The damage layers of the hit unit's type ({@link RuleSet#getDamageLayers}) take their parts first, in chain order, each by its own rules
 * ({@link DamageLayer#absorbDamage}), and lose the absorbed points at once; the armor ({@link Stat#ARMOR}) is taken off the rest, at most down to
 * {@code 0}. The {@link #DAMAGE_SCALE} hooks then change the rest by the weapon's damage kind, and a hit no layer absorbed any of deals at least the
 * minimum damage of the settings ({@link Builder#setMinimumDamage}, {@code 0} unless the mod sets one). Damage that leaves no hit point kills the
 * unit: the unit lifecycle removes it as a death ({@link UnitLifecycle#remove} with {@link RemovalCause#DEATH}), and every system that keeps
 * per-unit state hears it. A unit that kills another, by a hit or a projectile it launched while it still lives, counts the kill in its
 * {@link #KILL_COUNT} column ({@link #getKillCount}).
 * <p>
 * The system hears the unit lifecycle ({@link UnitLifecycleListener}): a spawned unit gets the hit points of its type after the
 * {@link Stat#HIT_POINTS} modifiers and every damage layer of its type full ({@link DamageLayer#getMaximumPoints}).
 * <p>
 * A hit first asks the {@link #MISS} hooks in registration order whether it misses its target; without an answer it hits. A missed hit deals no
 * damage at all. A weapon with a splash profile ({@link WeaponProperties#SPLASH}) hits every unit around the point of the hit (the target's
 * position, or where a projectile lands) whose position is within its outermost ring, with the share of the first ring that reaches the unit,
 * before damage layers and armor; the units are the ones the weapon's own filter selects, other than the attacker, that the splash targets of the
 * settings reach ({@link SplashTargets}); the target itself always takes at least the share of the innermost ring. The target comes first, then
 * the other units in slot order; the distance is the Euclidean distance between the positions.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached; the miss and damage scale hooks run in
 * registration order. Its state is the engine unit fields and its unit columns, which the unit pool mixes into the state hash.
 */
public final class StandardCombatSystem implements CombatSystem, UnitLifecycleListener {
    /**
     * The number of fraction bits of hit points, damage layer points and damage.
     */
    public static final int FRACTION_BITS = 8;
    /**
     * The point a weapon hit's damage after armor is changed at by the weapon's damage kind ({@link HookComposition#CHAINED}; the first hook
     * receives the damage after armor). It runs only for a weapon with a damage kind.
     */
    public static final @NotNull HookPoint<DamageScaleHook> DAMAGE_SCALE = HookPoint.of("combat.damage-scale", DamageScaleHook.class,
                                                                                        HookComposition.CHAINED);
    /**
     * The point a hit asks whether it misses its target at ({@link HookComposition#FIRST_ANSWER}; the default is that it hits).
     */
    public static final @NotNull HookPoint<MissHook> MISS = HookPoint.of("combat.miss", MissHook.class, HookComposition.FIRST_ANSWER);
    /**
     * The unit column holding the number of units a unit killed, {@code 0} for a new unit.
     */
    public static final @NotNull ColumnKey<IntColumn> KILL_COUNT = ColumnKey.ofInt("combat.kill-count", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the hit points, in the fixed-point unit of this system.
     */
    private static final @NotNull ColumnKey<IntColumn> HIT_POINTS = ColumnKey.ofInt("combat.hit-points", 0, ColumnReset.ON_ALLOCATE);

    /**
     * The name of the unit column of a mount's ready tick, before the mount index.
     */
    private static final @NotNull String READY_TICK_COLUMN_NAME = "combat.mount-ready-tick.";
    /**
     * The unit columns holding the tick from which each mount of a unit is ready, by mount index, created when first asked for.
     */
    private static final @NotNull List<@NotNull ColumnKey<IntColumn>> READY_TICK_COLUMNS = new ArrayList<>();
    /**
     * The mount index of a unit that has no mount for a target.
     */
    private static final int NO_MOUNT = -1;
    /**
     * The smallest number of ticks between two shots of a weapon.
     */
    private static final int MINIMUM_COOLDOWN = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;

    /**
     * Builds {@link StandardCombatSystem} instances: which units a splash reaches and the minimum damage.
     */
    public static final class Builder {
        private @NotNull SplashTargets splashTargets;
        private int minimumDamage;

        /**
         * Creates a {@link Builder} instance with the neutral settings: the splash reaching the enemies of the attacker and no minimum damage.
         */
        public Builder() {
            this.splashTargets = SplashTargets.ENEMIES;
            this.minimumDamage = 0;
        }

        /**
         * Sets which units around a hit the splash reaches.
         *
         * @param splashTargets the splash targets
         * @return this instance for chaining
         */
        public @NotNull Builder setSplashTargets(@NotNull SplashTargets splashTargets) {
            this.splashTargets = splashTargets;

            return this;
        }

        /**
         * Sets the smallest damage a hit deals to the hit points when no damage layer absorbed any of it.
         *
         * @param minimumDamage the damage with {@link #FRACTION_BITS} fraction bits, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the damage is negative
         */
        public @NotNull Builder setMinimumDamage(int minimumDamage) {
            if (minimumDamage < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid minimum damage: {0}", minimumDamage);
            }

            this.minimumDamage = minimumDamage;

            return this;
        }

        /**
         * Builds a {@link StandardCombatSystem} instance with these settings.
         *
         * @return the built {@link StandardCombatSystem} instance
         */
        public @NotNull StandardCombatSystem build() {
            return new StandardCombatSystem(this);
        }
    }

    /**
     * Returns the unit column of the ready tick of one mount: the tick from which the mount of a unit is ready, {@code 0} when it is.
     *
     * @param mountIndex the mount index, at least {@code 0}
     * @return the column key, the same instance for every call with the index
     * @throws IllegalArgumentException if the mount index is negative
     */
    public static synchronized @NotNull ColumnKey<IntColumn> getReadyTickColumn(int mountIndex) {
        if (mountIndex < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid mount index: {0}", mountIndex);
        }

        while (READY_TICK_COLUMNS.size() <= mountIndex) {
            READY_TICK_COLUMNS.add(ColumnKey.ofInt(READY_TICK_COLUMN_NAME + READY_TICK_COLUMNS.size(), 0, ColumnReset.ON_ALLOCATE));
        }

        return READY_TICK_COLUMNS.get(mountIndex);
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard combat system is not attached.");
        }

        return value;
    }


    private final @NotNull SplashTargets splashTargets;
    private final int minimumDamage;

    private @Nullable Game game;
    private @Nullable RuleSet rules;

    private @Nullable EntityPool<Unit> units;
    private @Nullable TypeRegistry<UnitType> unitTypes;
    private @Nullable TypeRegistry<WeaponType> weaponTypes;

    private @Nullable IntColumn layers;
    private @Nullable IntColumn tags;
    private @Nullable IntColumn collisions;
    private @Nullable IntColumn targetAcquisitionRanges;
    private @Nullable IntColumn armors;
    private @Nullable TypeTable<WeaponType> weapons;

    private @NotNull WeaponType @NotNull [] @NotNull [] mountWeapons;
    private @Nullable TargetFilter.Resolved @NotNull [] @NotNull [] mountFilters;
    private TargetFilter.@NotNull Resolved @NotNull [] weaponFilters;
    private @NotNull SplashProfile @NotNull [] splashProfiles;
    private @NotNull IntColumn @NotNull [] readyTicks;
    private @Nullable IntColumn killCounts;
    private @Nullable IntColumn hitPoints;

    private @Nullable HookList<DamageScaleHook> damageScaleHooks;
    private @Nullable HookList<MissHook> missHooks;
    private @Nullable VisibilitySystem visibility;
    private @Nullable ProjectileSystem projectiles;

    private @Nullable StatQuery<UnitType> unitQuery;
    private @Nullable StatQuery<WeaponType> weaponQuery;
    private @NotNull UnitList splashUnits;
    private final @NotNull DamageHit hit;

    private final @NotNull UnitFilter targetFilter;
    private @Nullable Unit searchingUnit;

    /**
     * Creates a {@link StandardCombatSystem} instance with the default settings of {@link Builder}; it serves nothing until it is attached.
     */
    public StandardCombatSystem() {
        this(new Builder());
    }

    private StandardCombatSystem(@NotNull Builder builder) {
        this.splashTargets = builder.splashTargets;
        this.minimumDamage = builder.minimumDamage;

        this.game  = null;
        this.rules = null;

        this.units       = null;
        this.unitTypes   = null;
        this.weaponTypes = null;

        this.layers                  = null;
        this.tags                    = null;
        this.collisions              = null;
        this.targetAcquisitionRanges = null;
        this.armors                  = null;
        this.weapons                 = null;

        this.mountWeapons   = new WeaponType[0][];
        this.mountFilters   = new TargetFilter.Resolved[0][];
        this.weaponFilters  = new TargetFilter.Resolved[0];
        this.splashProfiles = new SplashProfile[0];
        this.readyTicks     = new IntColumn[0];
        this.killCounts     = null;
        this.hitPoints      = null;

        this.damageScaleHooks = null;
        this.missHooks        = null;
        this.visibility       = null;
        this.projectiles      = null;

        this.unitQuery   = null;
        this.weaponQuery = null;
        this.splashUnits = new UnitList(1);
        this.hit         = new DamageHit();

        this.targetFilter  = this::isTargetCandidate;
        this.searchingUnit = null;
    }

    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of this system: the hit points, the kill count, one ready tick column per mount index up to the largest number of
     * weapon mounts of a unit type of the content.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        ContentDefinition definition = registrar.getContent();
        TypeRegistry<UnitType> unitRegistry = definition.getTypes(UnitType.KIND);
        int mountCount = 0;

        for (int typeIndex = 0; typeIndex < unitRegistry.getCount(); typeIndex++) {
            List<WeaponMount> mounts = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.WEAPONS);

            mountCount = Math.max(mountCount, mounts != null ? mounts.size() : 0);
        }

        registrar.addColumn(Unit.KIND, HIT_POINTS);
        registrar.addColumn(Unit.KIND, KILL_COUNT);

        for (int mountIndex = 0; mountIndex < mountCount; mountIndex++) {
            registrar.addColumn(Unit.KIND, getReadyTickColumn(mountIndex));
        }

    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the content, the rule set, the unit pool with this system's columns, the miss and damage scale hooks, the visibility system and the
     * projectile system; resolves the mounts and filters of every unit type and the filter and splash profile of every weapon type; holds the
     * list of the units a splash reaches.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system ({@link #declareColumns}), also for a unit type with more mounts
     *                                  than the ready tick columns, or a filter names a type that is not registered
     */
    @Override
    public void attach(@NotNull Game game) {
        GameContent gameContent = game.getContent();
        ContentDefinition definition = gameContent.getDefinition();
        TypeTable<UnitType> unitTable = gameContent.getTable(UnitType.KIND);
        TypeTable<WeaponType> weaponTable = gameContent.getTable(WeaponType.KIND);
        TypeRegistry<UnitType> unitRegistry = definition.getTypes(UnitType.KIND);
        TypeRegistry<WeaponType> weaponRegistry = definition.getTypes(WeaponType.KIND);
        WeaponType[][] typeWeapons = new WeaponType[unitRegistry.getCount()][];
        TargetFilter.Resolved[][] typeFilters = new TargetFilter.Resolved[unitRegistry.getCount()][];
        TargetFilter.Resolved[] filters = new TargetFilter.Resolved[weaponRegistry.getCount()];
        SplashProfile[] profiles = new SplashProfile[weaponRegistry.getCount()];
        int mountCount = 0;

        for (int typeIndex = 0; typeIndex < typeWeapons.length; typeIndex++) {
            List<WeaponMount> mounts = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.WEAPONS);
            List<WeaponMount> typeMounts = mounts != null ? mounts : List.of();

            typeWeapons[typeIndex] = new WeaponType[typeMounts.size()];
            typeFilters[typeIndex] = new TargetFilter.Resolved[typeMounts.size()];

            for (int mountIndex = 0; mountIndex < typeMounts.size(); mountIndex++) {
                WeaponMount mount = typeMounts.get(mountIndex);
                TargetFilter mountTargets = mount.getTargets();

                weaponRegistry.requireIndex(mount.getWeapon());

                typeWeapons[typeIndex][mountIndex] = mount.getWeapon();
                typeFilters[typeIndex][mountIndex] = mountTargets != null ? mountTargets.resolve(definition) : null;
            }

            mountCount = Math.max(mountCount, typeMounts.size());
        }

        for (int weaponIndex = 0; weaponIndex < filters.length; weaponIndex++) {
            WeaponType weapon = weaponRegistry.get(weaponIndex);

            filters[weaponIndex]  = weaponTable.get(WeaponProperties.TARGETS, weapon).resolve(definition);
            profiles[weaponIndex] = weaponTable.get(WeaponProperties.SPLASH, weapon);
        }

        IntColumn[] mountReadyTicks = new IntColumn[mountCount];

        for (int mountIndex = 0; mountIndex < mountCount; mountIndex++) {
            mountReadyTicks[mountIndex] = game.getPool(Unit.KIND).getColumn(getReadyTickColumn(mountIndex));
        }

        this.game  = game;
        this.rules = definition.getRules();

        this.units       = game.getPool(Unit.KIND);
        this.unitTypes   = unitRegistry;
        this.weaponTypes = weaponRegistry;

        this.layers                  = unitTable.getColumn(UnitProperties.MOVEMENT_LAYER);
        this.tags                    = unitTable.getColumn(UnitProperties.TAGS);
        this.collisions              = unitTable.getColumn(UnitProperties.COLLISION);
        this.targetAcquisitionRanges = unitTable.getColumn(UnitProperties.TARGET_ACQUISITION_RANGE);
        this.armors                  = unitTable.getColumn(UnitProperties.ARMOR);
        this.weapons                 = weaponTable;

        this.mountWeapons   = typeWeapons;
        this.mountFilters   = typeFilters;
        this.weaponFilters  = filters;
        this.splashProfiles = profiles;
        this.readyTicks     = mountReadyTicks;
        this.killCounts     = game.getPool(Unit.KIND).getColumn(KILL_COUNT);
        this.hitPoints      = game.getPool(Unit.KIND).getColumn(HIT_POINTS);

        this.damageScaleHooks = game.getHooks(DAMAGE_SCALE);
        this.missHooks        = game.getHooks(MISS);
        this.visibility       = game.getSystem(VisibilitySystem.KEY);
        this.projectiles      = game.getSystem(ProjectileSystem.KEY);

        this.unitQuery   = new StatQuery<>(gameContent);
        this.weaponQuery = new StatQuery<>(gameContent);
        this.splashUnits = new UnitList(game.getPool(Unit.KIND).getCapacity());
    }

    /**
     * Returns the hit points of a unit, which this system keeps per unit.
     *
     * @param unit the unit
     * @return the hit points with eight fraction bits ({@link #FRACTION_BITS})
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getHitPoints(@NotNull Unit unit) {
        return requireAttached(this.hitPoints).get(unit.getIndex());
    }

    /**
     * Returns the hit points of a unit at full health: those of its type after its owner's modifiers.
     * <p>
     * The standard full hit points are the type's {@link UnitProperties#HIT_POINTS} after the owner's {@link Stat#HIT_POINTS} modifiers.
     *
     * @param unit the unit
     * @return the full hit points with eight fraction bits ({@link #FRACTION_BITS}), {@code 0} for a unit without type or owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getMaximumHitPoints(@NotNull Unit unit) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner == null || type == null) {
            return 0;
        }

        int hitPoints = requireAttached(this.game).getContent().getTable(UnitType.KIND).get(UnitProperties.HIT_POINTS, type);

        return this.getUnitStat(Stat.HIT_POINTS, owner, type, unit, hitPoints) << FRACTION_BITS;
    }

    /**
     * Sets the hit points of a unit, for a unit that is placed, built or healed; damage goes through {@link #dealDamage}.
     *
     * @param unit      the unit
     * @param hitPoints the hit points with eight fraction bits ({@link #FRACTION_BITS})
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setHitPoints(@NotNull Unit unit, int hitPoints) {
        requireAttached(this.hitPoints).set(unit.getIndex(), hitPoints);
    }

    /**
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     * <p>
     * Gives the unit the hit points of its type after its owner's {@link Stat#HIT_POINTS} modifiers and fills every damage layer of its type.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onSpawned(@NotNull Unit unit) {
        Game attachedGame = requireAttached(this.game);
        UnitType type = unit.getType();

        if (unit.getOwner() == null || type == null) {
            return;
        }

        List<DamageLayer> damageLayers = requireAttached(this.rules).getDamageLayers(type);

        this.setHitPoints(unit, this.getMaximumHitPoints(unit));

        for (int index = 0; index < damageLayers.size(); index++) {
            DamageLayer layer = damageLayers.get(index);

            layer.setPoints(attachedGame, unit, layer.getMaximumPoints(attachedGame, unit));
        }
    }

    /**
     * Checks whether a unit can attack a target at all: it has a weapon for the target and the target can be attacked.
     * <p>
     * The standard rule needs another living enemy unit the owner detects ({@link VisibilitySystem#isDetected}) and a mount of the unit whose
     * filters select the target.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit, or {@code null} for none
     * @return {@code true} if the unit can attack the target, {@code false} otherwise or without target
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean canAttack(@NotNull Unit unit, @Nullable Unit targetUnit) {
        if (targetUnit == null || targetUnit == unit || this.getHitPoints(targetUnit) <= 0 || !this.isEnemy(unit, targetUnit)) {
            return false;
        }

        Player owner = unit.getOwner();

        if (owner != null && !requireAttached(this.visibility).isDetected(owner, targetUnit)) {
            return false;
        }

        return this.getTargetMount(unit, targetUnit) != NO_MOUNT;
    }

    /**
     * Checks whether a target is within the range of the weapon a unit would use against it.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the target is in range, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit) {
        WeaponType weapon = this.getTargetWeapon(unit, targetUnit);

        return weapon != null && this.isInRange(unit, targetUnit, weapon);
    }

    /**
     * Checks whether a target is within the range of a weapon of a unit, after the owner's {@link Stat#WEAPON_RANGE} modifiers.
     */
    private boolean isInRange(@NotNull Unit unit, @NotNull Unit targetUnit, @NotNull WeaponType weapon) {
        TypeTable<WeaponType> weaponTable = requireAttached(this.weapons);
        long minimumRange = weaponTable.get(WeaponProperties.MINIMUM_RANGE, weapon);
        long maximumRange = weaponTable.get(WeaponProperties.MAXIMUM_RANGE, weapon);
        Player owner = unit.getOwner();

        if (owner != null) {
            maximumRange = this.getWeaponStat(Stat.WEAPON_RANGE, owner, weapon, unit, (int) maximumRange);
        }

        int typeIndex = this.getTypeIndex(unit);
        int targetTypeIndex = this.getTypeIndex(targetUnit);
        long distanceX = Math.max(0, Math.max(this.getEdge(targetUnit, targetTypeIndex, CollisionShapeProperty.LEFT_OFFSET, -1) -
                                              this.getEdge(unit, typeIndex, CollisionShapeProperty.RIGHT_OFFSET, 1),
                                              this.getEdge(unit, typeIndex, CollisionShapeProperty.LEFT_OFFSET, -1) -
                                              this.getEdge(targetUnit, targetTypeIndex, CollisionShapeProperty.RIGHT_OFFSET, 1)));
        long distanceY = Math.max(0, Math.max(this.getEdge(targetUnit, targetTypeIndex, CollisionShapeProperty.UP_OFFSET, -1) -
                                              this.getEdge(unit, typeIndex, CollisionShapeProperty.DOWN_OFFSET, 1),
                                              this.getEdge(unit, typeIndex, CollisionShapeProperty.UP_OFFSET, -1) -
                                              this.getEdge(targetUnit, targetTypeIndex, CollisionShapeProperty.DOWN_OFFSET, 1)));
        long distanceSquare = distanceX * distanceX + distanceY * distanceY;

        return distanceSquare >= minimumRange * minimumRange && distanceSquare <= maximumRange * maximumRange;
    }

    /**
     * Returns one edge of a unit's collision box: its position plus or minus one extent of its type's collision shape.
     *
     * @param unit      the unit
     * @param typeIndex the unit type index, or {@link TypeRegistry#NO_INDEX} for a unit without type, whose box is its position
     * @param offset    the offset of the extent in a row of the collision column
     * @param sign      {@code -1} for the left and top edges, {@code 1} for the right and bottom edges
     * @return the coordinate of the edge
     */
    private int getEdge(@NotNull Unit unit, int typeIndex, int offset, int sign) {
        boolean horizontal = offset == CollisionShapeProperty.LEFT_OFFSET || offset == CollisionShapeProperty.RIGHT_OFFSET;
        int position = horizontal ? unit.getPositionX() : unit.getPositionY();

        if (typeIndex == TypeRegistry.NO_INDEX) {
            return position;
        }

        return position + sign * requireAttached(this.collisions).get(typeIndex * CollisionShapeProperty.VALUE_COUNT + offset);
    }

    /**
     * Returns the number of weapon mounts of a unit: the mounts of its type.
     *
     * @param unit the unit
     * @return the mount count, {@code 0} for a unit without type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getMountCount(@NotNull Unit unit) {
        int typeIndex = this.getTypeIndex(unit);

        return typeIndex != TypeRegistry.NO_INDEX ? this.mountWeapons[typeIndex].length : 0;
    }

    /**
     * Returns the weapon of one mount of a unit.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the weapon, or {@code null} if the unit has no mount of the index
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable WeaponType getWeapon(@NotNull Unit unit, int mountIndex) {
        int typeIndex = this.getTypeIndex(unit);

        if (typeIndex == TypeRegistry.NO_INDEX || mountIndex < 0 || mountIndex >= this.mountWeapons[typeIndex].length) {
            return null;
        }

        return this.mountWeapons[typeIndex][mountIndex];
    }

    /**
     * Keeps a unit after the target of its attack: it moves towards the target until the target is in range.
     * <p>
     * The standard pursuit stops a unit that has the target in range ({@link MovementSystem#stop}) and makes it immovable
     * ({@link CollisionSystem#makeImmovable}), so that units pressing in from behind go around it instead of pushing it while it fights; otherwise
     * it moves the unit after the target ({@link MovementSystem#setTargetUnit}), which makes it movable again. The pursuit ends for a unit that
     * cannot move (top speed {@code 0}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the pursuit goes on, {@code false} if it ended: the unit arrived without reaching the target, or another system took the unit over
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean pursueTarget(@NotNull Unit unit, @NotNull Unit targetUnit) {
        Game attachedGame = requireAttached(this.game);
        MovementSystem movement = attachedGame.getSystem(MovementSystem.KEY);

        if (this.isInRange(unit, targetUnit)) {
            movement.stop(unit);
            attachedGame.getSystem(CollisionSystem.KEY).makeImmovable(unit);

            return true;
        }

        if (movement.getMotionState().getTopSpeed(unit) == 0) {
            return false;
        }

        movement.setTargetUnit(unit, targetUnit);

        return true;
    }

    /**
     * Deals damage to a unit that armor and damage layers no longer reduce; a unit whose hit points run out dies, and a living attacker counts
     * the kill.
     * <p>
     * The standard damage has eight fraction bits; a unit without hit points takes none.
     *
     * @param targetUnit   the damaged unit
     * @param amount       the damage, in the implementation's fixed-point unit
     * @param attackerUnit the attacking unit, or {@code null} without attacker
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealDamage(@NotNull Unit targetUnit, int amount, @Nullable Unit attackerUnit) {
        if (this.getHitPoints(targetUnit) <= 0) {
            return;
        }

        if (amount < this.getHitPoints(targetUnit)) {
            this.setHitPoints(targetUnit, this.getHitPoints(targetUnit) - amount);

            return;
        }

        this.setHitPoints(targetUnit, 0);

        if (attackerUnit != null && attackerUnit != targetUnit && this.getHitPoints(attackerUnit) > 0) {
            IntColumn kills = requireAttached(this.killCounts);

            kills.set(attackerUnit.getIndex(), kills.get(attackerUnit.getIndex()) + 1);
        }

        requireAttached(this.game).getUnitLifecycle().remove(targetUnit, RemovalCause.DEATH);
    }

    /**
     * Returns the weapon mount a unit attacks a target with.
     * <p>
     * The standard mount is the first mount of the unit's type whose weapon filter and mount filter select the target's type.
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the mount index, or {@code -1} if the unit has no mount for the target or either unit has no type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getTargetMount(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int typeIndex = this.getTypeIndex(unit);
        int targetTypeIndex = this.getTypeIndex(targetUnit);

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX) {
            return NO_MOUNT;
        }

        for (int mountIndex = 0; mountIndex < this.mountWeapons[typeIndex].length; mountIndex++) {
            if (this.isMountTarget(typeIndex, mountIndex, targetTypeIndex)) {
                return mountIndex;
            }
        }

        return NO_MOUNT;
    }

    /**
     * Checks whether the weapon filter and the mount filter of one mount of a unit type select a target type.
     */
    private boolean isMountTarget(int typeIndex, int mountIndex, int targetTypeIndex) {
        IntColumn tagColumn = requireAttached(this.tags);
        int layerIndex = requireAttached(this.layers).get(targetTypeIndex);
        int weaponIndex = requireAttached(this.weaponTypes).indexOf(this.mountWeapons[typeIndex][mountIndex]);
        TargetFilter.Resolved mountFilter = this.mountFilters[typeIndex][mountIndex];

        return this.weaponFilters[weaponIndex].matches(layerIndex, tagColumn, targetTypeIndex) &&
               (mountFilter == null || mountFilter.matches(layerIndex, tagColumn, targetTypeIndex));
    }

    /**
     * Returns the weapon a unit uses against a target: the weapon of the mount it attacks the target with ({@link #getTargetMount}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return the weapon, or {@code null} if the unit has none for the target
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable WeaponType getTargetWeapon(@NotNull Unit unit, @NotNull Unit targetUnit) {
        int mountIndex = this.getTargetMount(unit, targetUnit);

        return mountIndex != NO_MOUNT ? this.mountWeapons[this.getTypeIndex(unit)][mountIndex] : null;
    }

    /**
     * Finds the target a unit acquires on its own, for example a guarding unit or a unit that moves attacking.
     * <p>
     * The standard target is the nearest unit the unit can attack ({@link #canAttack}) within its target acquisition range after the
     * {@link Stat#TARGET_ACQUISITION_RANGE} modifiers, in world units, measured to the unit bounds of the game's spatial index; equally near units
     * go in index order ({@link SpatialIndex#findNearest}).
     *
     * @param unit the searching unit
     * @return the target, or {@code null} if no unit is in range or the unit has no type or owner
     * @throws IllegalStateException if the system is not attached or the game has no spatial index
     */
    @Override
    public @Nullable Unit findTarget(@NotNull Unit unit) {
        Game attachedGame = requireAttached(this.game);
        UnitType type = unit.getType();
        Player owner = unit.getOwner();
        int typeIndex = this.getTypeIndex(unit);

        if (type == null || owner == null || typeIndex == TypeRegistry.NO_INDEX) {
            return null;
        }

        int range = this.getUnitStat(Stat.TARGET_ACQUISITION_RANGE, owner, type, unit, requireAttached(this.targetAcquisitionRanges).get(typeIndex));
        SpatialIndex index = attachedGame.getSystem(SpatialIndex.KEY);

        this.searchingUnit = unit;

        try {
            return index.findNearest(unit.getPositionX(), unit.getPositionY(), range, this.targetFilter);
        } finally {
            this.searchingUnit = null;
        }
    }

    /**
     * Returns how many ticks a mount of a unit still needs before it is ready.
     *
     * @param unit       the unit
     * @param mountIndex the mount index
     * @return the remaining ticks, {@code 0} if the mount is ready
     * @throws IllegalArgumentException if the game has no ready tick column of the mount index
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingCooldown(@NotNull Unit unit, int mountIndex) {
        int readyTick = this.getReadyTicks(mountIndex).get(unit.getIndex());

        return Math.max(0, readyTick - requireAttached(this.game).getClock().getGameTime());
    }

    /**
     * Returns how many units a unit killed since it was made.
     *
     * @param unit the unit
     * @return the kill count
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getKillCount(@NotNull Unit unit) {
        return requireAttached(this.killCounts).get(unit.getIndex());
    }

    /**
     * Fires the mount a unit attacks a target with if the mount is ready and the target can be attacked and is in range; the mount then waits
     * for its weapon's cooldown.
     * <p>
     * A weapon with a projectile launches it with the game's projectile system ({@link ProjectileSystem#launch}), which hits on arrival; a weapon
     * without one, or whose projectile is not launched, hits the target at once ({@link #dealWeaponDamage}).
     *
     * @param unit       the attacking unit
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, @NotNull Unit targetUnit) {
        return this.fireWeapon(unit, this.getTargetMount(unit, targetUnit), targetUnit);
    }

    /**
     * Fires one mount of a unit at a target if the mount is ready, its weapon selects the target, the target can be attacked and is within the
     * range of that weapon; the mount then waits for its weapon's cooldown. An animation program that names its mount fires this way.
     * <p>
     * The standard fire launches the weapon's projectile or hits at once, as {@link #fireWeapon(Unit, Unit)} does.
     *
     * @param unit       the attacking unit
     * @param mountIndex the mount index
     * @param targetUnit the target unit
     * @return {@code true} if the weapon fired, {@code false} otherwise, also for a mount index the unit does not have
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean fireWeapon(@NotNull Unit unit, int mountIndex, @NotNull Unit targetUnit) {
        int typeIndex = this.getTypeIndex(unit);
        int targetTypeIndex = this.getTypeIndex(targetUnit);

        if (typeIndex == TypeRegistry.NO_INDEX || targetTypeIndex == TypeRegistry.NO_INDEX || mountIndex < 0 ||
            mountIndex >= this.mountWeapons[typeIndex].length) {
            return false;
        }

        WeaponType weapon = this.mountWeapons[typeIndex][mountIndex];

        if (!this.isMountTarget(typeIndex, mountIndex, targetTypeIndex) || !this.canAttack(unit, targetUnit) ||
            !this.isInRange(unit, targetUnit, weapon) || this.getRemainingCooldown(unit, mountIndex) != 0) {
            return false;
        }

        TypeTable<WeaponType> weaponTable = requireAttached(this.weapons);
        Game attachedGame = requireAttached(this.game);
        GameClock clock = attachedGame.getClock();
        Player owner = unit.getOwner();
        int cooldown = weaponTable.get(WeaponProperties.COOLDOWN, weapon);

        if (owner != null) {
            cooldown = this.getWeaponStat(Stat.WEAPON_COOLDOWN, owner, weapon, unit, cooldown);
        }

        this.getReadyTicks(mountIndex).set(unit.getIndex(), clock.getGameTime() + Math.max(MINIMUM_COOLDOWN, cooldown));

        if (weaponTable.get(WeaponProperties.PROJECTILE, weapon) == null || !requireAttached(this.projectiles).launch(weapon, unit, targetUnit)) {
            this.dealWeaponDamage(weapon, unit, targetUnit);
        }

        return true;
    }

    /**
     * Deals the damage of one hit of a weapon to a unit: the weapon's damage after the attacker's modifiers, reduced by the unit's damage layers
     * ({@link DamageLayer}) and armor by the rules of the implementation, then {@link #dealDamage}. A projectile system calls it when a projectile
     * arrives.
     * <p>
     * The standard hit: the miss hooks, weapon damage and factor, the splash share, the damage layers, armor, the damage scale hooks and the
     * minimum damage, as the class description says; without attacker the weapon's table damage counts. A splash weapon hits around the
     * target's position.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the hit unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealWeaponDamage(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        this.dealWeaponDamageAt(weapon, attackerUnit, targetUnit, targetUnit.getPositionX(), targetUnit.getPositionY());
    }

    /**
     * Deals the damage of one hit of a weapon at a point: the hit of {@link #dealWeaponDamage} on the target, if there is one, and, for an
     * implementation with splash damage, the units around the point. A projectile system that does not home calls it where its projectile
     * lands. The default hits only the target.
     * <p>
     * The standard hit asks the miss hooks for a target, then hits the target alone, or with a splash weapon every unit around the point the
     * splash reaches, as the class description says.
     *
     * @param weapon       the weapon
     * @param attackerUnit the attacking unit, or {@code null} if it no longer lives
     * @param targetUnit   the unit hit at the point, or {@code null} if the hit lands on no unit
     * @param x            the x coordinate of the point
     * @param y            the y coordinate of the point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void dealWeaponDamageAt(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y) {
        if (targetUnit != null && this.isMiss(weapon, attackerUnit, targetUnit)) {
            return;
        }

        int weaponIndex = requireAttached(this.weaponTypes).requireIndex(weapon);
        SplashProfile splash = this.splashProfiles[weaponIndex];

        if (splash.isEmpty()) {
            if (targetUnit != null) {
                this.dealHit(weapon, attackerUnit, targetUnit, PERCENT);
            }

            return;
        }

        UnitList found = this.collectSplashUnits(weaponIndex, attackerUnit, targetUnit, x, y, splash.getOuterRadius());
        int innerPercent = splash.getPercent(0);

        for (int index = 0; index < found.size(); index++) {
            Unit unit = found.get(index);
            long distanceX = unit.getPositionX() - x;
            long distanceY = unit.getPositionY() - y;
            int share = splash.getPercentAt(distanceX * distanceX + distanceY * distanceY);

            this.dealHit(weapon, attackerUnit, unit, unit == targetUnit ? Math.max(share, innerPercent) : share);
        }
    }

    /**
     * Collects the units a splash around a point reaches: the target first, then the other units in slot order.
     */
    private @NotNull UnitList collectSplashUnits(int weaponIndex, @Nullable Unit attackerUnit, @Nullable Unit targetUnit, int x, int y,
                                                 int outerRadius) {
        UnitList found = this.splashUnits;
        long radius = outerRadius;

        found.clear();

        if (targetUnit != null) {
            found.add(targetUnit);
        }

        EntityPool<Unit> pool = requireAttached(this.units);

        for (Unit unit = pool.getFirstUsed(); unit != null && !found.isFull(); unit = pool.getNextUsed(unit)) {
            long distanceX = unit.getPositionX() - x;
            long distanceY = unit.getPositionY() - y;

            if (unit != targetUnit && distanceX * distanceX + distanceY * distanceY <= radius * radius &&
                this.isSplashTarget(weaponIndex, attackerUnit, unit)) {
                found.add(unit);
            }
        }

        return found;
    }

    private boolean isSplashTarget(int weaponIndex, @Nullable Unit attackerUnit, @NotNull Unit unit) {
        int typeIndex = this.getTypeIndex(unit);

        if (unit == attackerUnit || this.getHitPoints(unit) <= 0 || typeIndex == TypeRegistry.NO_INDEX) {
            return false;
        }

        if (!this.weaponFilters[weaponIndex].matches(requireAttached(this.layers).get(typeIndex), requireAttached(this.tags), typeIndex)) {
            return false;
        }

        return this.splashTargets == SplashTargets.ALL || attackerUnit == null || this.isEnemy(attackerUnit, unit);
    }

    private boolean isMiss(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit) {
        HookList<MissHook> hooks = requireAttached(this.missHooks);

        for (int index = 0; index < hooks.size(); index++) {
            MissAnswer answer = hooks.get(index).answerMiss(weapon, attackerUnit, targetUnit);

            if (answer != MissAnswer.NONE) {
                return answer == MissAnswer.MISS;
            }
        }

        return false;
    }

    /**
     * Deals one hit's share of a weapon's damage to a unit, reduced by its damage layers and armor and changed by the damage scale hooks.
     */
    private void dealHit(@NotNull WeaponType weapon, @Nullable Unit attackerUnit, @NotNull Unit targetUnit, int share) {
        if (this.getHitPoints(targetUnit) <= 0) {
            return;
        }

        Game attachedGame = requireAttached(this.game);
        TypeTable<WeaponType> weaponTable = requireAttached(this.weapons);
        Player attackerOwner = attackerUnit != null ? attackerUnit.getOwner() : null;
        Player targetOwner = targetUnit.getOwner();
        UnitType targetType = targetUnit.getType();
        int targetTypeIndex = this.getTypeIndex(targetUnit);
        int damage = weaponTable.get(WeaponProperties.DAMAGE, weapon);

        if (attackerUnit != null && attackerOwner != null) {
            damage = this.getWeaponStat(Stat.WEAPON_DAMAGE, attackerOwner, weapon, attackerUnit, damage);
        }

        damage = (damage * weaponTable.get(WeaponProperties.DAMAGE_FACTOR, weapon) << FRACTION_BITS) * share / PERCENT;

        DamageKind damageKind = weaponTable.get(WeaponProperties.DAMAGE_KIND, weapon);
        int absorbed = 0;

        if (targetTypeIndex != TypeRegistry.NO_INDEX) {
            List<DamageLayer> layersOfType = requireAttached(this.rules).getDamageLayers(targetTypeIndex);

            this.hit.set(targetUnit, attackerUnit, damageKind, damage);

            for (int index = 0; index < layersOfType.size(); index++) {
                DamageLayer layer = layersOfType.get(index);
                int layerDamage = layer.absorbDamage(attachedGame, this.hit);

                layer.setPoints(attachedGame, targetUnit, layer.getPoints(attachedGame, targetUnit) - layerDamage);
                absorbed += layerDamage;
            }

            damage = this.hit.getDamage();
        }

        int baseArmor = targetTypeIndex != TypeRegistry.NO_INDEX ? requireAttached(this.armors).get(targetTypeIndex) : 0;
        int armor = (targetOwner != null && targetType != null
                     ? this.getUnitStat(Stat.ARMOR, targetOwner, targetType, targetUnit, baseArmor)
                     : baseArmor) << FRACTION_BITS;

        damage = damage > armor ? damage - armor : 0;

        if (damageKind != null) {
            HookList<DamageScaleHook> hooks = requireAttached(this.damageScaleHooks);

            for (int index = 0; index < hooks.size(); index++) {
                damage = hooks.get(index).scaleDamage(damageKind, targetUnit, damage);
            }
        }

        if (absorbed == 0 && damage < this.minimumDamage) {
            damage = this.minimumDamage;
        }

        this.dealDamage(targetUnit, damage, attackerUnit);
    }

    private boolean isTargetCandidate(@NotNull Unit candidate) {
        Unit unit = this.searchingUnit;

        return unit != null && this.canAttack(unit, candidate);
    }

    private int getUnitStat(@NotNull Stat<UnitType> stat, @NotNull Player owner, @NotNull UnitType type, @NotNull Unit unit, int value) {
        return requireAttached(this.rules).apply(stat, requireAttached(this.unitQuery).set(owner, type, type, unit), value);
    }

    private int getWeaponStat(@NotNull Stat<WeaponType> stat, @NotNull Player owner, @NotNull WeaponType weapon, @NotNull Unit unit, int value) {
        return requireAttached(this.rules).apply(stat, requireAttached(this.weaponQuery).set(owner, weapon, unit.getType(), unit), value);
    }

    private int getTypeIndex(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null ? requireAttached(this.unitTypes).indexOf(type) : TypeRegistry.NO_INDEX;
    }

    /**
     * Checks whether the owner of a unit treats the owner of another unit as an enemy; a unit without owner is nobody's enemy.
     */
    private boolean isEnemy(@NotNull Unit unit, @NotNull Unit otherUnit) {
        Player owner = unit.getOwner();
        Player otherOwner = otherUnit.getOwner();

        return owner != null && otherOwner != null && requireAttached(this.game).getRelations().isEnemy(owner, otherOwner);
    }

    private @NotNull IntColumn getReadyTicks(int mountIndex) {
        requireAttached(this.game);

        if (mountIndex < 0 || mountIndex >= this.readyTicks.length) {
            throw Exceptions.newIllegalArgumentException("The game has no ready tick column of the mount {0}.", mountIndex);
        }

        return this.readyTicks[mountIndex];
    }
}
