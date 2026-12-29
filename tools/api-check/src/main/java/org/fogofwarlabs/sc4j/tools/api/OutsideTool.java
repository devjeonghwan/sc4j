package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.check.ClassTable;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Checks for the engine's own build that every member mods can call and that reaches outside is decided, and that no open member hides a
 * refused type and that no closed object is handed out that a cast opens. The Gradle task {@code checkOutside} runs it over the jars of all modules.
 * <p>
 * Usage: {@code OutsideTool MODULE_JAR... -- LIBRARY_JAR...}
 */
public final class OutsideTool {
    private static final @NotNull String HARMLESS_RESOURCE = "harmless-jdk.txt";
    private static final @NotNull String SEPARATOR = "--";
    private static final @NotNull String CLASS_SUFFIX = ".class";

    /**
     * Runs the check.
     *
     * @param arguments the jars of the engine modules, {@code --} and the library jars
     * @throws IOException if a jar cannot be read
     */
    public static void main(@NotNull String @NotNull [] arguments) throws IOException {
        List<URL> classPath = new ArrayList<>();
        Map<String, ClassModel> classes = new TreeMap<>();
        boolean modules = true;

        for (String argument : arguments) {
            if (argument.equals(SEPARATOR)) {
                modules = false;

                continue;
            }

            classPath.add(Path.of(argument).toUri().toURL());

            if (modules) {
                readClasses(Path.of(argument), classes);
            }
        }

        OutsideScan scan;

        try (URLClassLoader engine = new URLClassLoader(classPath.toArray(URL[]::new), null)) {
            scan = new OutsideScan(ModAccess.read(), new ClassTable(engine), readHarmless(), classes);

            List<String> undecided = scan.findUndecided();
            List<String> hidden = scan.findHiddenTypes();
            List<String> casts = scan.findCasts();

            undecided.forEach(problem -> System.out.println("undecided: " + problem));
            hidden.forEach(problem -> System.out.println("hidden: " + problem));
            casts.forEach(problem -> System.out.println("cast: " + problem));
            System.out.println(undecided.size() + " undecided, " + hidden.size() + " hidden types, " + casts.size() + " casts");

            if (!undecided.isEmpty() || !hidden.isEmpty() || !casts.isEmpty()) {
                System.exit(1);
            }
        }
    }

    private static void readClasses(@NotNull Path jar, @NotNull Map<@NotNull String, @NotNull ClassModel> classes) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (entry.getName().endsWith(CLASS_SUFFIX) && !entry.getName().endsWith("-info.class")) {
                    try (InputStream input = zip.getInputStream(entry)) {
                        ClassModel model = ClassFile.of().parse(input.readAllBytes());

                        classes.putIfAbsent(model.thisClass().asInternalName(), model);
                    }
                }
            }
        }
    }

    private static @NotNull Set<@NotNull String> readHarmless() throws IOException {
        Set<String> names = new HashSet<>();

        try (InputStream input = Objects.requireNonNull(OutsideTool.class.getResourceAsStream(HARMLESS_RESOURCE))) {
            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    names.add(line.strip().replace('.', '/'));
                }
            }
        }

        return names;
    }


    private OutsideTool() {
    }
}
