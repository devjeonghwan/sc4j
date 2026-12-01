/**
 * Runs animation programs: {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationState} holds the running
 * animation of every animated object in arrays (set, kind, program, position, wait timer, call stack, running flag),
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationRunner} executes the instructions on it with one reused
 * context, and {@link org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem} with its engine default
 * {@link org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem} animates the pool of the image kind
 * ({@link org.fogofwarlabs.sc4j.engine.animation.Image#KIND}), which a mod that uses it registers in its game definition.
 * <p>
 * A mod whose animated objects are an entity kind of its own keeps an {@code AnimationState} sized to that kind's pool and an
 * {@code AnimationRunner} with its own {@link org.fogofwarlabs.sc4j.engine.animation.AnimationTarget}, and updates them in its own loop order.
 * <p>
 * Running is part of the simulation: it allocates nothing, iterates in index or pool order and draws random values only
 * through the game generator.
 */
package org.fogofwarlabs.sc4j.engine.animation.system;
