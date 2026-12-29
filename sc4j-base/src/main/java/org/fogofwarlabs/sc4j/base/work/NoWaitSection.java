package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Marks a section of the calling thread that must not wait for the user, such as the frame loop of a client or a simulation tick. Code that would
 * wait reads {@link #isActive()} and refuses at once instead. Sections nest; each closes on the thread that entered it:
 * {@snippet lang = "java":
 * try (var ignored = NoWaitSection.enter()) {
 *     runFrames();
 * }
 *}
 */
public final class NoWaitSection implements AutoCloseable {
    /**
     * The innermost section of each thread.
     */
    private static final @NotNull ThreadLocal<@Nullable NoWaitSection> CURRENT = new ThreadLocal<>();

    /**
     * @return {@code true} if the calling thread is inside a section, {@code false} otherwise
     */
    public static boolean isActive() {
        return CURRENT.get() != null;
    }

    /**
     * Enters a section on the calling thread.
     *
     * @return the section, which the caller closes
     */
    public static @NotNull NoWaitSection enter() {
        NoWaitSection section = new NoWaitSection(CURRENT.get());

        CURRENT.set(section);

        return section;
    }


    private final @Nullable NoWaitSection outer;

    private NoWaitSection(@Nullable NoWaitSection outer) {
        this.outer = outer;
    }

    /**
     * Leaves the section. A section that is not the innermost one of the calling thread changes nothing.
     */
    @Override
    public void close() {
        if (CURRENT.get() == this) {
            CURRENT.set(this.outer);
        }
    }
}
