/**
 * Defines the mod API: the {@link org.fogofwarlabs.sc4j.engine.mod.Mod} life cycle, what a mod host gives a mod when it loads
 * ({@link org.fogofwarlabs.sc4j.engine.mod.ModContext}) and takes from it ({@link org.fogofwarlabs.sc4j.engine.mod.ModRegistration}), what a
 * run is given ({@link org.fogofwarlabs.sc4j.engine.mod.ModRun} with its {@link org.fogofwarlabs.sc4j.engine.mod.ModServices}) and what it is
 * asked to start ({@link org.fogofwarlabs.sc4j.engine.mod.LaunchRequest}).
 * <p>
 * A mod registers its simulation as a {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition}. An engine-only mod also registers the first
 * scene of its client and a {@link org.fogofwarlabs.sc4j.engine.mod.HeadlessRunner}; a mod with its own application loop registers a
 * {@link org.fogofwarlabs.sc4j.engine.mod.ModApplication} that the host runs instead. The tools of the manifest run inside the mod's run
 * ({@link org.fogofwarlabs.sc4j.engine.mod.ModTool}). The host itself is in the subpackage {@code host}.
 */
package org.fogofwarlabs.sc4j.engine.mod;
