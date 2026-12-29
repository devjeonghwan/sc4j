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
 * A thread keeps its sections, one for each depth, and enters them again, so entering allocates only the first time.
 */
public final class NoWaitSection implements AutoCloseable {
    /**
     * The innermost section of each thread, or the thread's outermost instance, which is no section, outside of all.
     */
    private static final @NotNull ThreadLocal<@Nullable NoWaitSection> CURRENT = new ThreadLocal<>();

    /**
     * @return {@code true} if the calling thread is inside a section, {@code false} otherwise
     */
    public static boolean isActive() {
        NoWaitSection current = CURRENT.get();

        return current != null && current.outer != null;
    }

    /**
     * Enters a section on the calling thread.
     *
     * @return the section, which the caller closes once
     */
    public static @NotNull NoWaitSection enter() {
        NoWaitSection current = CURRENT.get();
        NoWaitSection outer = current != null ? current : new NoWaitSection(null);
        NoWaitSection section = outer.inner != null ? outer.inner : new NoWaitSection(outer);

        outer.inner = section;

        CURRENT.set(section);

        return section;
    }


    private final @Nullable NoWaitSection outer;
    private @Nullable NoWaitSection inner;

    private NoWaitSection(@Nullable NoWaitSection outer) {
        this.outer = outer;
        this.inner = null;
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
