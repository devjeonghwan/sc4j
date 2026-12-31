package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates the full wasmtime library of this platform, which the repository does not hold, and opens the script runtime of the tests on it.
 * The library is read from {@code <folder>/lib}, the folder named by the system property {@value #WASMTIME_FOLDER_PROPERTY}, which the Gradle
 * task {@code wasmtimeTest} sets; the tests that need it ({@link RequiresWasmtime}) fail when it is not set. The runtime compiles the QuickJS
 * build once and stays open until the test JVM ends, as does the work service of the tests ({@link #getWork()}).
 */
public final class WasmtimeTestResources {
    /**
     * The system property that names the folder of an extracted wasmtime C API release archive.
     */
    public static final @NotNull String WASMTIME_FOLDER_PROPERTY = "sc4j.wasmtime.dir";

    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String LIBRARY_NAME = "wasmtime";

    private static final @NotNull WorkService WORK = WorkService.create(WorkSettings.createDefault());

    private static @Nullable ScriptRuntime runtime;

    /**
     * @return the root scope of the work service of the tests
     */
    public static @NotNull WorkScope getWork() {
        return WORK.getRoot();
    }

    /**
     * Returns the file of the full wasmtime library, failing the calling test when the wasmtime folder is not set or holds no library of this
     * platform.
     *
     * @return the file of the library
     */
    public static @NotNull Path requireLibraryFile() {
        String folder = System.getProperty(WASMTIME_FOLDER_PROPERTY, "");

        Assertions.assertFalse(folder.isBlank(), "Set the Gradle property sc4j.wasmtime.dir to the folder of the wasmtime C API release archive");

        Path file = Path.of(folder).resolve(LIBRARY_FOLDER).resolve(System.mapLibraryName(LIBRARY_NAME));

        Assertions.assertTrue(Files.isRegularFile(file), "The wasmtime folder holds no " + file);

        return file;
    }

    /**
     * Returns the script runtime that the tests share, failing the calling test when the wasmtime folder is not set or holds no library of
     * this platform.
     *
     * @return the opened runtime
     * @throws IOException if the library cannot load the QuickJS build
     */
    public static synchronized @NotNull ScriptRuntime requireScriptRuntime() throws IOException {
        if (runtime != null) {
            return runtime;
        }

        runtime = openScriptRuntime();

        return runtime;
    }

    /**
     * Opens a script runtime of its own, failing the calling test when the wasmtime folder is not set or holds no library of this platform.
     *
     * @return the opened runtime, which the caller closes
     * @throws IOException if the library cannot load the QuickJS build
     */
    public static @NotNull ScriptRuntime openScriptRuntime() throws IOException {
        return ScriptRuntime.open(requireLibraryFile().getParent(), WORK.getRoot());
    }

    private WasmtimeTestResources() {
    }
}
