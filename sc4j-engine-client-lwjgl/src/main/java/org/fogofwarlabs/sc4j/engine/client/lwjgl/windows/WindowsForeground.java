package org.fogofwarlabs.sc4j.engine.client.lwjgl.windows;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lets another process bring its window to the front through {@code AllowSetForegroundWindow} of {@code user32.dll}. Windows allows it only from the
 * process whose window has the focus.
 */
@ApiStatus.Internal
public final class WindowsForeground {
    private static final @NotNull String LIBRARY_NAME = "user32.dll";
    private static final @NotNull String FUNCTION_NAME = "AllowSetForegroundWindow";

    /**
     * Creates a {@link WindowsForeground} instance on Windows.
     *
     * @return the created {@link WindowsForeground} instance, or {@code null} on another platform, without the function or without native access
     */
    @SuppressWarnings("restricted")
    public static @Nullable WindowsForeground create() {
        if (!OperatingSystemUtils.isCurrentSystemWindows()) {
            return null;
        }

        try {
            MemorySegment function = SymbolLookup.libraryLookup(LIBRARY_NAME, Arena.global()).find(FUNCTION_NAME).orElse(null);

            if (function == null) {
                return null;
            }

            return new WindowsForeground(Linker.nativeLinker().downcallHandle(function,
                                                                              FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)));
        } catch (IllegalArgumentException | IllegalCallerException exception) {
            return null;
        }
    }


    private final @NotNull MethodHandle allowSetForegroundWindow;

    /**
     * Creates a {@link WindowsForeground} instance.
     *
     * @param allowSetForegroundWindow the bound {@code AllowSetForegroundWindow} function
     */
    private WindowsForeground(@NotNull MethodHandle allowSetForegroundWindow) {
        this.allowSetForegroundWindow = allowSetForegroundWindow;
    }

    /**
     * Lets the process that started this one, the launcher, bring its window to the front until the next input.
     *
     * @return {@code true} if it may, {@code false} if there is no such process or Windows refused
     */
    public boolean allowParent() {
        ProcessHandle parent = ProcessHandle.current().parent().orElse(null);

        try {
            return parent != null && (int) this.allowSetForegroundWindow.invokeExact((int) parent.pid()) != 0;
        } catch (Throwable exception) {
            return false;
        }
    }
}
