/**
 * Defines the script console of the engine: a script machine whose code comes from the connection of a
 * {@link org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector}, such as test code that drives a program.
 * <p>
 * An owner opens a {@link org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole} with one or more
 * {@link org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi}, which give the code its functions and preludes. The console calls the
 * listeners of the code for the events of the owner, tests its conditions and settles the promises of its operations. Its machine is no part
 * of a game: no save, replay, snapshot or state hash holds it.
 */
package org.fogofwarlabs.sc4j.engine.script.console;
