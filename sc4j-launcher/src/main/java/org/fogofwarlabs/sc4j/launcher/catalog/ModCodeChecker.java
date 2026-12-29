package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.check.ModChecker;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.*;

/**
 * Checks the code of the mods of an install against the runtime of the same install, without starting it. The result of a jar is kept until
 * the jar or a jar it requires changes. The check only tells the user early: the runtime repeats it before it loads a mod.
 */
public final class ModCodeChecker {
    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String JAR_PATTERN = "*.jar";

    /**
     * Holds the result of one jar with the state of the files it was read from.
     */
    private static final class CheckedJar {
        private final @NotNull List<@NotNull Object> state;
        private final @NotNull ValidationResult result;

        private CheckedJar(@NotNull List<@NotNull Object> state, @NotNull ValidationResult result) {
            this.state  = state;
            this.result = result;
        }
    }


    private final @NotNull InstallLayout install;
    private final @NotNull Map<@NotNull Path, @NotNull CheckedJar> checkedJars;

    private @Nullable ModChecker checker;

    /**
     * Creates a {@link ModCodeChecker} instance.
     *
     * @param install the install whose runtime the mods run on
     */
    public ModCodeChecker(@NotNull InstallLayout install) {
        this.install     = install;
        this.checkedJars = new HashMap<>();

        this.checker = null;
    }

    /**
     * Checks a mod jar. Any thread may call it; it takes a fraction of a second for each jar that was not checked yet.
     *
     * @param jar      the mod jar
     * @param required the installed jars of the mods it requires, directly and indirectly, in the order the runtime searches them
     * @return the result, valid if the mod may start
     * @throws IOException if a jar or the runtime of the install cannot be read
     */
    public synchronized @NotNull ValidationResult check(@NotNull Path jar, @NotNull List<@NotNull Path> required) throws IOException {
        List<Object> state = new ArrayList<>();

        for (Path file : concatenate(jar, required)) {
            FileTime modified = Files.getLastModifiedTime(file);

            Collections.addAll(state, file, Files.size(file), modified);
        }

        CheckedJar known = this.checkedJars.get(jar);

        if (known != null && known.state.equals(state)) {
            return known.result;
        }

        List<ModJar> opened = new ArrayList<>();

        try {
            for (Path file : concatenate(jar, required)) {
                opened.add(ModJar.open(file));
            }

            ValidationResult result = this.getChecker().check(opened.getFirst(), opened.subList(1, opened.size()));

            this.checkedJars.put(jar, new CheckedJar(state, result));

            return result;
        } finally {
            for (ModJar file : opened) {
                file.close();
            }
        }
    }

    private static @NotNull List<@NotNull Path> concatenate(@NotNull Path jar, @NotNull List<@NotNull Path> required) {
        List<Path> files = new ArrayList<>(List.of(jar));

        files.addAll(required);

        return files;
    }

    private @NotNull ModChecker getChecker() throws IOException {
        if (this.checker == null) {
            List<URL> classPath = new ArrayList<>();

            try (DirectoryStream<Path> jars = Files.newDirectoryStream(this.install.getRuntimeDirectory().resolve(LIBRARY_FOLDER), JAR_PATTERN)) {
                for (Path library : jars) {
                    classPath.add(library.toUri().toURL());
                }
            }

            if (classPath.isEmpty()) {
                throw new IOException(Exceptions.format("The runtime of {0} has no libraries.", this.install.getRoot()));
            }

            // Only a source of class files. It has no parent, so the launcher's own classes are not found.
            this.checker = ModChecker.create(ModAccess.read(), new URLClassLoader(classPath.toArray(URL[]::new), null));
        }

        return this.checker;
    }
}
