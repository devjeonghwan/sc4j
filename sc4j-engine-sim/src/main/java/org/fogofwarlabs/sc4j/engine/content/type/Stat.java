package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Identifies one value that {@link org.fogofwarlabs.sc4j.engine.content.modifier.StatModifier}s change: the effective value a system computes from a
 * table value, the player and the type. Every content registers the engine stats first, in the order of {@link #getEngineStats()}; a mod registers
 * its own stats after them.
 * <p>
 * A unit stat is computed for a unit type (the weapon type is {@code null}); a weapon stat for a weapon type used by a
 * unit type.
 */
public final class Stat extends ContentType {
    /**
     * The kind of the stats.
     */
    public static final @NotNull ContentKind<Stat> KIND = new ContentKind<>("stats", Stat::new);

    /**
     * The maximum hit points of a unit type.
     */
    public static final @NotNull Stat HIT_POINTS = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "hit-points"));
    /**
     * The armor of a unit type.
     */
    public static final @NotNull Stat ARMOR = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "armor"));
    /**
     * The sight range of a unit type.
     */
    public static final @NotNull Stat SIGHT_RANGE = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "sight-range"));
    /**
     * The top speed of a unit type.
     */
    public static final @NotNull Stat TOP_SPEED = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "top-speed"));
    /**
     * The acceleration of a unit type.
     */
    public static final @NotNull Stat ACCELERATION = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "acceleration"));
    /**
     * The maximum energy of a unit type.
     */
    public static final @NotNull Stat MAXIMUM_ENERGY = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "maximum-energy"));
    /**
     * The damage of one hit of a weapon type.
     */
    public static final @NotNull Stat WEAPON_DAMAGE = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-damage"));
    /**
     * The ticks between two attacks with a weapon type.
     */
    public static final @NotNull Stat WEAPON_COOLDOWN = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-cooldown"));
    /**
     * The maximum range of a weapon type.
     */
    public static final @NotNull Stat WEAPON_RANGE = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-range"));
    /**
     * The range within which a unit type acquires targets on its own.
     */
    public static final @NotNull Stat TARGET_ACQUISITION_RANGE = new Stat(ContentId.of(ContentId.ENGINE_NAMESPACE, "target-acquisition-range"));

    private static final @NotNull List<@NotNull Stat> ENGINE_STATS = List.of(HIT_POINTS, ARMOR, SIGHT_RANGE, TOP_SPEED, ACCELERATION, MAXIMUM_ENERGY,
                                                                             WEAPON_DAMAGE, WEAPON_COOLDOWN, WEAPON_RANGE, TARGET_ACQUISITION_RANGE);

    /**
     * @return the engine stats in the order every content registers them, so they have the same index in every content
     */
    public static @NotNull List<@NotNull Stat> getEngineStats() {
        return ENGINE_STATS;
    }

    /**
     * Creates a {@link Stat} instance, for a stat of a mod.
     *
     * @param id the content id
     */
    public Stat(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the stats, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<Stat> getKind() {
        return KIND;
    }
}
