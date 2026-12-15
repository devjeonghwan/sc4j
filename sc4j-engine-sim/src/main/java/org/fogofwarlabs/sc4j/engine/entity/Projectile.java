package org.fogofwarlabs.sc4j.engine.entity;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine fields of a projectile: its position. Motion, weapon, source and target are columns that the projectile system declares.
 * A mod with fields of its own extends this class and sets its factory for {@link #KIND} in the game definition.
 */
public class Projectile extends PositionedEntity {
    /**
     * The engine kind of the projectiles in flight.
     */
    public static final @NotNull EntityKind<Projectile> KIND = new EntityKind<>("projectiles", Projectile::new);

    /**
     * Creates a {@link Projectile} instance for one pool slot at {@code (0, 0)}.
     *
     * @param index the entity index in its pool, within the pool's index range, or {@code 0} for a scratch entity
     */
    public Projectile(int index) {
        super(index);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}. A part made of other
     * contributors answers for them too.
     * <p>
     * Writing reads only the fields of this entity. A subclass writes fields of its own and answers for them.
     *
     * @return {@code true} for this class, {@code false} for a subclass unless it answers for its own fields
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.getClass() == Projectile.class;
    }
}
