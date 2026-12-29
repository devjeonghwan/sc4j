package org.fogofwarlabs.sc4j.base.prompt;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.jetbrains.annotations.NotNull;

/**
 * Fails every question, since the run has nobody to ask.
 */
final class UnavailableUserPrompt implements UserPrompt {
    static final @NotNull UserPrompt INSTANCE = new UnavailableUserPrompt();

    private static <T> @NotNull CompletableFuture<T> fail() {
        return CompletableFuture.failedFuture(Exceptions.newIllegalStateException("The run was started without the launcher; it has no window to ask in."));
    }


    private UnavailableUserPrompt() {
    }

    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        return fail();
    }

    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return fail();
    }

    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return fail();
    }
}
