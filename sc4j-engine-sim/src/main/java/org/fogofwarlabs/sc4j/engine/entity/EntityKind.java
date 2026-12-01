package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.capacity.CapacityKey;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Names one kind of entity of a game, such as the units or the projectiles: an open key the owner declares once, as a constant, and registers
 * in the game definition, where the mod sets its capacity, its slot policy and, for a subclass of its own, its factory. Every game creates one
 * pool per registered kind. The engine kinds are {@link Unit#KIND} and {@link Projectile#KIND}; a mod declares its own kinds the same way. Kinds
 * compare by identity.
 * <p>
 * The kind's capacity ({@link #getCapacityKey()}) is named like the kind and goes up to {@link EntityRef#MAXIMUM_SLOT_INDEX}.
 *
 * @param <E> the entity type
 */
public final class EntityKind<E extends Entity> {
    /**
     * The pattern of a kind name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    private static @NotNull String requireName(@NotNull String name) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid entity kind name: {0}", name);
        }

        return name;
    }


    private final @NotNull String name;
    private final @NotNull EntityFactory<? extends E> factory;

    private final @NotNull CapacityKey capacityKey;

    /**
     * Creates an {@link EntityKind} instance.
     *
     * @param name    the name in diagnostics and of the kind's capacity
     * @param factory creates the entity of each slot unless the game definition sets another factory for the kind
     * @throws IllegalArgumentException if the name is not a valid kind name
     */
    public EntityKind(@NotNull String name, @NotNull EntityFactory<? extends E> factory) {
        this.name    = requireName(name);
        this.factory = factory;

        this.capacityKey = new CapacityKey(name, EntityRef.MAXIMUM_SLOT_INDEX);
    }

    /**
     * @return the name in diagnostics and of the kind's capacity
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the factory of the kind's own entity class, used unless the game definition sets another one
     */
    public @NotNull EntityFactory<? extends E> getFactory() {
        return this.factory;
    }

    /**
     * @return the capacity of the kind's pool
     */
    public @NotNull CapacityKey getCapacityKey() {
        return this.capacityKey;
    }


    /**
     * @return the kind name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
