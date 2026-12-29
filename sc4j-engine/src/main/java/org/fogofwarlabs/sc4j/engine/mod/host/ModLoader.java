package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.manifest.ModArchive;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates a mod from its jar: a {@link ModClassLoader} for the jar, then an instance of the manifest's {@code entry} class through its public
 * constructor without arguments. Every failure becomes a {@link ModException} that names the jar and the reason.
 */
final class ModLoader {
    private final @NotNull ClassLoader parent;
    private final @NotNull ModAccess access;

    /**
     * Creates a {@link ModLoader} instance.
     *
     * @param parent the class loader that provides the JDK and the engine to mods
     * @param access what belongs to the parent
     */
    ModLoader(@NotNull ClassLoader parent, @NotNull ModAccess access) {
        this.parent = parent;
        this.access = access;
    }

    /**
     * Creates the class loader of a checked mod over the class loaders of the mods it requires; a mod required twice gets one class loader.
     *
     * @param mod the mod with the mods it requires
     * @return the created class loader
     */
    @NotNull ModClassLoader createClassLoader(@NotNull ResolvedMod mod) {
        return this.createClassLoader(mod, new HashMap<>());
    }

    private @NotNull ModClassLoader createClassLoader(@NotNull ResolvedMod mod, @NotNull Map<@NotNull ResolvedMod, @NotNull ModClassLoader> created) {
        ModClassLoader known = created.get(mod);

        if (known != null) {
            return known;
        }

        List<ModClassLoader> requiredLoaders = new ArrayList<>();

        for (ResolvedMod required : mod.getRequired()) {
            requiredLoaders.add(this.createClassLoader(required, created));
        }

        String modId = mod.getArchive().getManifest().getId();
        ModClassLoader classLoader = new ModClassLoader(modId, mod.getJar(), this.access, requiredLoaders, this.parent);

        created.put(mod, classLoader);

        return classLoader;
    }

    /**
     * Creates the mod of a checked jar. The entry class must be a concrete class in the mod jar that implements {@link Mod} and has a public
     * constructor without arguments.
     *
     * @param classLoader the class loader of the mod jar
     * @param archive     the mod jar with its validated manifest
     * @return the created mod
     * @throws ModException if the entry class is missing or breaks these rules, or its constructor fails
     */
    @NotNull Mod createMod(@NotNull ModClassLoader classLoader, @NotNull ModArchive archive) throws ModException {
        String entry = archive.getManifest().getEntry();
        Class<?> entryClass;

        try {
            entryClass = Class.forName(entry, false, classLoader);
        } catch (ClassNotFoundException | LinkageError exception) {
            throw ModException.create(exception, "The entry class {0} of {1} cannot be loaded: {2}", entry, archive.getPath(), exception.toString());
        }

        if (entryClass.getClassLoader() != classLoader) {
            throw ModException.create("The entry class {0} of {1} is not in the mod jar.", entry, archive.getPath());
        }

        if (!Mod.class.isAssignableFrom(entryClass)) {
            throw ModException.create("The entry class {0} of {1} does not implement {2}.", entry, archive.getPath(), Mod.class.getName());
        }

        if (entryClass.isInterface() || Modifier.isAbstract(entryClass.getModifiers())) {
            throw ModException.create("The entry class {0} of {1} is not a concrete class.", entry, archive.getPath());
        }

        Constructor<? extends Mod> constructor;

        try {
            constructor = entryClass.asSubclass(Mod.class).getConstructor();
        } catch (NoSuchMethodException exception) {
            throw ModException.create(exception, "The entry class {0} of {1} has no public constructor without arguments.", entry, archive.getPath());
        }

        try {
            return constructor.newInstance();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() != null ? exception.getCause() : exception;

            throw ModException.create(cause, "The constructor of the entry class {0} of {1} failed: {2}", entry, archive.getPath(), cause.toString());
        } catch (ReflectiveOperationException | LinkageError exception) {
            throw ModException.create(exception, "The entry class {0} of {1} cannot be created: {2}", entry, archive.getPath(), exception.toString());
        }
    }
}
