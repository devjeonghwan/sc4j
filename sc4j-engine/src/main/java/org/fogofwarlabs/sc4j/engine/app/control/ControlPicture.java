package org.fogofwarlabs.sc4j.engine.app.control;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Takes the next drawn frame as a PNG picture. During an advance it is the frame after the last tick.
 */
final class ControlPicture extends ControlOperation {
    private static final @NotNull String MINIMIZED_MESSAGE = "The window is minimized";

    /**
     * Hands a taken picture on.
     */
    @FunctionalInterface
    interface Receiver {
        /**
         * Takes the picture.
         *
         * @param picture {@code data} (the PNG file as Base64), {@code width}, {@code height} and {@code tick}
         * @return the answer of the operation
         */
        @NotNull Map<@NotNull String, @Nullable Object> receive(@NotNull Map<@NotNull String, @Nullable Object> picture);
    }


    private final @NotNull ClientControl control;
    private final @NotNull Receiver receiver;

    private @Nullable CompletableFuture<byte @NotNull []> picture;

    private boolean taken;
    private int width;
    private int height;
    private int tick;

    /**
     * Creates a {@link ControlPicture} instance that did not start.
     *
     * @param control  the control of the client
     * @param reply    takes the answer
     * @param receiver takes the picture
     */
    ControlPicture(@NotNull ClientControl control, @NotNull ControlReply reply, @NotNull Receiver receiver) {
        super(control.getSimulation(), reply);

        this.control  = control;
        this.receiver = receiver;

        this.picture = null;

        this.taken  = false;
        this.width  = 0;
        this.height = 0;
        this.tick   = 0;
    }

    /**
     * @return {@code true}: a picture waits for no advance
     */
    @Override
    boolean isReady() {
        return true;
    }

    /**
     * @return {@code true} if the operation waits for a drawn frame, {@code false} otherwise
     */
    @Override
    boolean isPictureWanted() {
        return !this.taken;
    }


    /**
     * Starts the operation, on the client thread while no script code runs.
     */
    @Override
    void start() {
        if (this.control.isMinimized()) {
            this.fail(MINIMIZED_MESSAGE);

            return;
        }

        this.picture = this.control.getClient().captureFrame();
    }

    /**
     * Cancels the operation before it started.
     */
    @Override
    void cancel() {
        this.fail("The picture was canceled");
    }

    /**
     * Continues the operation at the end of a frame.
     *
     * @param drawn whether the frame was drawn
     */
    @Override
    void endFrame(boolean drawn) {
        CompletableFuture<byte[]> started = this.picture;

        if (started == null) {
            return;
        }

        if (!this.taken && this.control.isMinimized()) {
            started.cancel(false);
            this.fail(MINIMIZED_MESSAGE);

            return;
        }

        if (!this.taken && drawn) {
            this.taken  = true;
            this.width  = this.control.getFramebufferWidth();
            this.height = this.control.getFramebufferHeight();
            this.tick   = this.getSimulation().getTick();
        }

        if (this.taken && started.isDone()) {
            this.answer(started);
        }
    }

    private void answer(@NotNull CompletableFuture<byte @NotNull []> started) {
        byte[] data;

        try {
            data = started.join();
        } catch (CompletionException exception) {
            this.fail("The picture was not taken: " + exception.getCause().getMessage());

            return;
        }

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("data", Base64.getEncoder().encodeToString(data));
        result.put("width", this.width);
        result.put("height", this.height);
        result.put("tick", this.tick);

        this.succeed(this.receiver.receive(result));
    }
}
