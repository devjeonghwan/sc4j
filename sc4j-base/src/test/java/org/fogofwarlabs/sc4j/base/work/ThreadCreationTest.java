package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks that the main sources of the engine create threads, executors and parallel streams only through the work service.
 */
final class ThreadCreationTest {
    /**
     * The system property that names the root folder of the engine's sources, set by the build.
     */
    private static final @NotNull String SOURCE_ROOT_PROPERTY = "sc4j.sourceRoot";
    private static final @NotNull String MAIN_SOURCES = "src/main/java";
    private static final @NotNull String WORK_PACKAGE = "/org/fogofwarlabs/sc4j/base/work/";
    private static final @NotNull String JAVA_SUFFIX = ".java";
    /**
     * The folders that hold modules instead of being one.
     */
    private static final @NotNull List<@NotNull String> MODULE_GROUPS = List.of("mods", "tools");

    /**
     * The sources outside the work service's rule: the launcher and the Beacon.Link node, and the launcher's side of the runtime link.
     */
    private static final @NotNull List<@NotNull String> ALLOWED = List.of(
            "sc4j-launcher/",
            "sc4j-beaconlink-node/",
            "sc4j-runtime-link/src/main/java/org/fogofwarlabs/sc4j/runtime/link/LauncherLinkServer.java"
    );

    private static final @NotNull Pattern THREAD_CREATION = Pattern.compile(
            "new\\s+Thread\\s*\\(" +
            "|\\bThread\\s*\\.\\s*(ofPlatform|ofVirtual|startVirtualThread)\\b" +
            "|\\bExecutors\\s*\\." +
            "|new\\s+(ForkJoinPool|ThreadPoolExecutor|ScheduledThreadPoolExecutor)\\b" +
            "|\\bForkJoinPool\\s*\\.\\s*commonPool\\b" +
            "|\\.\\s*parallelStream\\s*\\(" +
            "|\\.\\s*parallel\\s*\\(\\s*\\)"
    );

    /**
     * Removes the comments of a source, keeping string and character literals and line breaks.
     *
     * @param source the source
     * @return the source without comments
     */
    private static @NotNull String removeComments(@NotNull String source) {
        StringBuilder code = new StringBuilder(source.length());
        int index = 0;

        while (index < source.length()) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';

            if (current == '/' && next == '/') {
                while (index < source.length() && source.charAt(index) != '\n') {
                    index++;
                }
            } else if (current == '/' && next == '*') {
                int end = source.indexOf("*/", index + 2);
                int stop = end < 0 ? source.length() : end + 2;

                for (int skipped = index; skipped < stop; skipped++) {
                    if (source.charAt(skipped) == '\n') {
                        code.append('\n');
                    }
                }

                index = stop;
            } else if (current == '"' || current == '\'') {
                int end = index + 1;

                while (end < source.length() && source.charAt(end) != current) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }

                code.append(source, index, Math.min(end + 1, source.length()));
                index = end + 1;
            } else {
                code.append(current);
                index++;
            }
        }

        return code.toString();
    }

    /**
     * Lists the main source folders of the modules: the folders of the root and those of the folders that group modules.
     *
     * @param root the root folder of the engine's sources
     * @return the main source folders
     * @throws IOException if a folder cannot be listed
     */
    private static @NotNull List<@NotNull Path> findSourceFolders(@NotNull Path root) throws IOException {
        List<Path> folders = new ArrayList<>();

        try (Stream<Path> modules = Files.list(root)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                if (MODULE_GROUPS.contains(module.getFileName().toString())) {
                    try (Stream<Path> grouped = Files.list(module)) {
                        grouped.map(folder -> folder.resolve(MAIN_SOURCES)).filter(Files::isDirectory).forEach(folders::add);
                    }
                }

                Path sources = module.resolve(MAIN_SOURCES);

                if (Files.isDirectory(sources)) {
                    folders.add(sources);
                }
            }
        }

        return folders;
    }

    private static boolean isChecked(@NotNull String relative) {
        if (!relative.endsWith(JAVA_SUFFIX) || relative.contains(WORK_PACKAGE)) {
            return false;
        }

        for (String allowed : ALLOWED) {
            if (relative.startsWith(allowed)) {
                return false;
            }
        }

        return true;
    }

    @Test
    void main_sources_create_threads_only_through_the_work_service() throws IOException {
        Path root = Path.of(System.getProperty(SOURCE_ROOT_PROPERTY));
        List<String> found = new ArrayList<>();
        int checked = 0;

        for (Path folder : findSourceFolders(root)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String relative = root.relativize(file).toString().replace('\\', '/');

                    if (!isChecked(relative)) {
                        continue;
                    }

                    String code = removeComments(Files.readString(file, StandardCharsets.UTF_8));
                    Matcher matcher = THREAD_CREATION.matcher(code);

                    checked++;

                    while (matcher.find()) {
                        int line = 1 + (int) code.substring(0, matcher.start()).chars().filter(character -> character == '\n').count();

                        found.add(relative + ":" + line + ": " + matcher.group());
                    }
                }
            }
        }

        Assertions.assertTrue(checked > 0, "no main source found under " + root);
        Assertions.assertEquals(List.of(), found, "threads created outside the work service (org.fogofwarlabs.sc4j.base.work)");
    }
}
