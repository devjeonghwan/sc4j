package org.fogofwarlabs.sc4j.base.exception;

import org.jetbrains.annotations.NotNull;

import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;

/**
 * Creates the texts that tell a person or an external program the reason of a failure.
 */
public final class FailureTextUtils {
    private static @NotNull String getFileReason(@NotNull FileSystemException failure) {
        if (failure instanceof NoSuchFileException) {
            return "The file does not exist";
        }

        return failure instanceof AccessDeniedException ? "The access to the file is denied" : "The file cannot be used";
    }

    /**
     * Describes the reason of a failure. The message of a {@link FileSystemException} without a reason is only the path of the file; the text then
     * is the reason that its type gives, followed by the path.
     *
     * @param failure the failure
     * @return the text, otherwise the message of the failure, or the class name of a failure without a message
     */
    public static @NotNull String describe(@NotNull Throwable failure) {
        String message = failure.getMessage();

        if (message == null) {
            return failure.getClass().getName();
        }

        if (failure instanceof FileSystemException file && file.getReason() == null) {
            return getFileReason(file) + ": " + message;
        }

        return message;
    }

    private FailureTextUtils() {
    }
}
