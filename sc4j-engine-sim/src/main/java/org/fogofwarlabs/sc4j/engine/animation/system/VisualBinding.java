package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds an entity kind to the standard animation system: which visual an entity of the kind shows and which animation it plays. The engine
 * bindings are {@link UnitVisualBinding} and {@link ProjectileVisualBinding}; a game binds its own kinds the same way, for example its effect
 * entities or the images of its overlay hierarchy.
 * <p>
 * Determinism contract: the system asks the binding once per tick for each allocated entity of the kind, in pool order, then for each retired
 * entity (a dying unit, {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#getFirstRetired()}), in retire order; the binding reads game
 * state only, changes nothing and draws no random value.
 *
 * @param <E> the entity type of the kind
 */
public interface VisualBinding<E extends Entity> {
    /**
     * @return the entity kind the binding animates
     */
    @NotNull EntityKind<E> getKind();

    /**
     * Resolves what the binding uses from the game. The animation system calls it once, when it is attached.
     *
     * @param game the game
     * @implSpec Does nothing.
     */
    default void attach(@NotNull Game game) {
    }

    /**
     * Finds the visual type an entity shows, usually the one its type names.
     *
     * @param entity the allocated or retired entity
     * @return the visual type, or {@code null} for an entity without visual
     */
    @Nullable VisualType findVisualType(@NotNull E entity);

    /**
     * Selects the animation an entity plays from what it does. The system starts it when it differs from the running one, and plays
     * {@link AnimationKind#IDLE} instead of an animation its set does not have.
     *
     * @param entity the allocated or retired entity with a visual
     * @return the kind, or {@code null} to leave the animation to the game ({@link AnimationSystem#play})
     */
    @Nullable AnimationKind selectAnimation(@NotNull E entity);
}
