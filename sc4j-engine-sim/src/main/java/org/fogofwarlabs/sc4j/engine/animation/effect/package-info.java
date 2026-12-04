/**
 * Declares the engine effect services of the animations and their engine defaults: {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffects}
 * ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardSoundEffects}, played on the client through the tick effect journal by a
 * {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener}, which hands each sound to the client's
 * {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer} as a {@link org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect} with
 * the values the game took when it raised it), {@link org.fogofwarlabs.sc4j.engine.animation.effect.MovementEffects}
 * ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardMovementEffects}) and
 * {@link org.fogofwarlabs.sc4j.engine.animation.effect.WeaponEffects} ({@link org.fogofwarlabs.sc4j.engine.animation.effect.StandardWeaponEffects},
 * through the combat system's mount fire). Child visuals such as overlays are entities of a game's own kind, spawned by its own instruction and
 * service.
 * <p>
 * A game registers the services its animations use in the {@link org.fogofwarlabs.sc4j.engine.animation.AnimationServices} of its animation
 * system, one instance per game; an instruction looks a service up by its interface and fails if the game has none. A game adds an effect of
 * its own by declaring another service interface the same way.
 */
package org.fogofwarlabs.sc4j.engine.animation.effect;
