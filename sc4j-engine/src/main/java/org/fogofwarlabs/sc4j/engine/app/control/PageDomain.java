package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorParameterException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gives the pictures of a client: {@code Page.captureScreenshot}, and the event {@code Page.screenshotTaken} of the pictures that script code
 * takes.
 */
final class PageDomain implements ScriptInspectorDomain {
    private static final @NotNull String NAME = "Page";
    private static final @NotNull String PICTURE_FORMAT = "png";

    private static void refuseParameter(@NotNull ScriptInspectorRequest request, @NotNull String name) {
        if (request.getParameters().get(name) != null) {
            throw new ScriptInspectorParameterException(name, "absent");
        }
    }


    private final @NotNull ClientControl control;

    /**
     * Creates a {@link PageDomain} instance.
     *
     * @param control the control of the client
     */
    PageDomain(@NotNull ClientControl control) {
        this.control = control;
    }

    /**
     * @return the name of the domain, the text before the dot of its methods and events
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Handles a request on the client thread at the start of a frame.
     *
     * @param request the request
     * @throws ScriptInspectorParameterException if a parameter of the request is missing or has a wrong type or value
     */
    @Override
    public void handleRequest(@NotNull ScriptInspectorRequest request) {
        if (request.getMethod().equals("captureScreenshot")) {
            this.captureScreenshot(request);
        } else {
            request.failUnknownMethod();
        }
    }

    private void captureScreenshot(@NotNull ScriptInspectorRequest request) {
        String format = request.findText("format");

        if (format != null && !format.equals(PICTURE_FORMAT)) {
            throw new ScriptInspectorParameterException("format", "'" + PICTURE_FORMAT + "'");
        }

        refuseParameter(request, "clip");
        refuseParameter(request, "quality");

        ControlReply reply = new RequestReply(this.control.getInspector(), request);

        this.control.getOperations().start(new ControlPicture(this.control, reply, picture -> picture));
    }

    /**
     * Sends a picture of the script code to the connections.
     *
     * @param name    the name that the code gave the picture
     * @param picture the picture ({@link ControlPicture.Receiver#receive})
     */
    void sendPicture(@NotNull String name, @NotNull Map<@NotNull String, @Nullable Object> picture) {
        Map<String, Object> parameters = new LinkedHashMap<>();

        parameters.put("name", name);
        parameters.putAll(picture);

        this.control.sendEvent(this, "screenshotTaken", parameters);
    }
}
