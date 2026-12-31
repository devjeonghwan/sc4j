package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a domain that a host adds to the Chrome DevTools Protocol of a {@link ScriptInspector}: a named group of methods, which a client
 * calls as {@code <domain>.<method>}, and of events ({@link ScriptInspector#sendEvent}).
 * <p>
 * The inspector answers the methods {@code enable} and {@code disable} of the domain itself: a connection receives the events of the domain
 * while it has the domain enabled.
 */
public interface ScriptInspectorDomain {
    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @NotNull String getName();

    /**
     * Handles a request on the thread that calls {@link ScriptInspector#runRequests()}, never within a pause of the debugger. The requests of
     * a connection come in the order it sent them; an answer may follow later and from any thread.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    void handleRequest(@NotNull ScriptInspectorRequest request);
}
