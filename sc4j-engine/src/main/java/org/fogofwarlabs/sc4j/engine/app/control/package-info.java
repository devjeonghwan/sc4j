/**
 * Lets a program outside drive a client that was started with a control port
 * ({@link org.fogofwarlabs.sc4j.engine.mod.LaunchRequest#findControlPort()}). The client's
 * {@link org.fogofwarlabs.sc4j.engine.app.control.ClientControl} listens on the port, holds the games and the client time, and offers the
 * domains {@code Game}, {@code Page} and {@code Input} of the Chrome DevTools Protocol and the object {@code control} to script code.
 */
package org.fogofwarlabs.sc4j.engine.app.control;
