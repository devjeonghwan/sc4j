package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks a mod jar from the command line, for the Gradle task {@code checkMod} of the mod plugin.
 * <p>
 * Usage: {@code ModCheckMain ENGINE_CLASS_PATH REPORT_FILE MOD_JAR [REQUIRED_MOD_JAR...]}. The exit status is {@code 1} if the mod does not pass.
 */
public final class ModCheckMain {
    private static final int MINIMUM_ARGUMENTS = 3;
    private static final int REFUSED_STATUS = 1;
    private static final int USAGE_STATUS = 2;

    /**
     * Runs the check, writes every problem to the report and to the error output.
     *
     * @param arguments the class path of the runtime, the report file, the mod jar and the jars of the mods it requires
     * @throws IOException if a jar cannot be read or the report cannot be written
     */
    public static void main(@NotNull String @NotNull [] arguments) throws IOException {
        if (arguments.length < MINIMUM_ARGUMENTS) {
            System.err.println("Usage: ENGINE_CLASS_PATH REPORT_FILE MOD_JAR [REQUIRED_MOD_JAR...]");
            System.exit(USAGE_STATUS);
        }

        List<URL> classPath = new ArrayList<>();
        List<ModJar> jars = new ArrayList<>();

        for (String part : arguments[0].split(File.pathSeparator)) {
            classPath.add(Path.of(part).toUri().toURL());
        }

        for (String jar : List.of(arguments).subList(MINIMUM_ARGUMENTS - 1, arguments.length)) {
            jars.add(ModJar.open(Path.of(jar)));
        }

        ValidationResult result = ModChecker.create(ModAccess.read(), new URLClassLoader(classPath.toArray(URL[]::new), null))
                                            .check(jars.getFirst(), jars.subList(1, jars.size()));

        Files.createDirectories(Path.of(arguments[1]).toAbsolutePath().getParent());
        Files.writeString(Path.of(arguments[1]), result.describe());

        if (!result.isValid()) {
            System.err.println(result.describe());
            System.exit(REFUSED_STATUS);
        }
    }


    private ModCheckMain() {
    }
}
