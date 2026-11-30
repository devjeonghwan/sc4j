/**
 * Defines commands, the only input to the simulation: the command type with the codec of its payload and its effect, the payload input and
 * output, and the registry of the types of a command stream. A command from outside this machine is decoded and refused when malformed
 * before any tick runs it ({@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry#readCommand}); a command that throws when it executes
 * fails the game.
 */
package org.fogofwarlabs.sc4j.engine.command;
