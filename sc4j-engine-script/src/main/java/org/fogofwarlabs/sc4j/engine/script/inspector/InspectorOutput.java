package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntFunction;

/**
 * Holds the messages of a session that wait for its writer, in their order. Of the log lines only the newest {@value #LOG_LINE_LIMIT} wait: an
 * older one is dropped, and one line that counts the dropped ones takes the place of the first of them. The other messages, the answers and
 * the other events, are never dropped; the output refuses one when {@value #MESSAGE_LIMIT} of them wait.
 */
final class InspectorOutput {
    /**
     * The largest number of log lines that wait.
     */
    static final int LOG_LINE_LIMIT = 5_000;
    /**
     * The largest number of other messages that wait.
     */
    static final int MESSAGE_LIMIT = 10_000;

    /**
     * A message with its place in the order.
     */
    private static final class Message {
        private final long place;
        private final @NotNull String text;

        private Message(long place, @NotNull String text) {
            this.place = place;
            this.text  = text;
        }
    }


    private static long getPlace(@Nullable Message message) {
        return message == null ? Long.MAX_VALUE : message.place;
    }


    private final @NotNull IntFunction<@NotNull String> droppedLines;

    private final @NotNull Deque<@NotNull Message> messages;
    private final @NotNull Deque<@NotNull Message> logLines;
    private long nextPlace;

    private long droppedPlace;
    private int droppedCount;

    private boolean ended;

    /**
     * Creates an {@link InspectorOutput} instance without messages.
     *
     * @param droppedLines writes the log line that stands for a number of dropped log lines
     */
    InspectorOutput(@NotNull IntFunction<@NotNull String> droppedLines) {
        this.droppedLines = droppedLines;

        this.messages  = new ArrayDeque<>();
        this.logLines  = new ArrayDeque<>();
        this.nextPlace = 0;

        this.droppedPlace = Long.MAX_VALUE;
        this.droppedCount = 0;

        this.ended = false;
    }

    /**
     * @return {@code true} if the output ended and no message waits, {@code false} otherwise
     */
    synchronized boolean isFinished() {
        return this.ended && this.messages.isEmpty() && this.logLines.isEmpty() && this.droppedCount == 0;
    }


    /**
     * Adds a message that is never dropped; does nothing after the end.
     *
     * @param text the message
     * @return {@code false} if too many messages wait, {@code true} otherwise
     */
    synchronized boolean add(@NotNull String text) {
        if (this.ended) {
            return true;
        }

        if (this.messages.size() >= MESSAGE_LIMIT) {
            return false;
        }

        this.messages.addLast(new Message(this.nextPlace++, text));
        this.notifyAll();

        return true;
    }

    /**
     * Adds a log line and drops the oldest one when too many wait; does nothing after the end.
     *
     * @param text the log line
     */
    synchronized void addLogLine(@NotNull String text) {
        if (this.ended) {
            return;
        }

        this.logLines.addLast(new Message(this.nextPlace++, text));

        if (this.logLines.size() > LOG_LINE_LIMIT) {
            Message dropped = this.logLines.removeFirst();

            this.droppedPlace = Math.min(this.droppedPlace, dropped.place);
            this.droppedCount++;
        }

        this.notifyAll();
    }

    /**
     * Takes the next message, waiting for one unless the output ended.
     *
     * @param timeoutMilliseconds the longest wait
     * @return the message, or {@code null} if none came
     * @throws InterruptedException if the thread is interrupted while it waits
     */
    synchronized @Nullable String poll(long timeoutMilliseconds) throws InterruptedException {
        if (!this.ended && this.messages.isEmpty() && this.logLines.isEmpty()) {
            this.wait(timeoutMilliseconds);
        }

        long messagePlace = getPlace(this.messages.peekFirst());
        long logPlace = getPlace(this.logLines.peekFirst());

        if (this.droppedCount > 0 && this.droppedPlace < messagePlace) {
            String line = this.droppedLines.apply(this.droppedCount);

            this.droppedPlace = Long.MAX_VALUE;
            this.droppedCount = 0;

            return line;
        }

        Message next = messagePlace < logPlace ? this.messages.pollFirst() : this.logLines.pollFirst();

        return next == null ? null : next.text;
    }

    /**
     * Ends the output: the waiting messages stay, later ones are ignored.
     */
    synchronized void end() {
        this.ended = true;

        this.notifyAll();
    }
}
