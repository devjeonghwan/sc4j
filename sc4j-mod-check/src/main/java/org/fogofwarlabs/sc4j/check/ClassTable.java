package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * Finds classes by name and members the way the Java virtual machine resolves them, from class files. It loads no class.
 * <p>
 * The JDK is the one that runs the check. The engine and its libraries are the resources of a class loader. A table of a mod adds the classes
 * of the mod and of the mods it requires in the order its class loader searches them; only the packages of {@link ModAccess#isReserved} come
 * from below.
 */
public final class ClassTable {
    private static final @NotNull String CLASS_SUFFIX = ".class";
    // The methods of these classes have one descriptor per call, so only the name counts.
    private static final @NotNull Set<@NotNull String> SIGNATURE_POLYMORPHIC = Set.of("java/lang/invoke/MethodHandle", "java/lang/invoke/VarHandle");

    /**
     * Holds a member with the class that declares it.
     */
    public static final class Resolved {
        private final @NotNull ClassSummary owner;
        private final @NotNull MemberSummary member;

        private Resolved(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
            this.owner  = owner;
            this.member = member;
        }

        /**
         * @return the class that declares the member
         */
        public @NotNull ClassSummary getOwner() {
            return this.owner;
        }

        /**
         * @return the member
         */
        public @NotNull MemberSummary getMember() {
            return this.member;
        }
    }

    private final @NotNull ClassLoader engine;
    private final @Nullable ClassTable below;
    private final @NotNull Map<@NotNull String, @NotNull ClassSummary> modClasses;

    private final @NotNull Map<@NotNull String, @NotNull Optional<ClassSummary>> found;

    /**
     * Creates a {@link ClassTable} instance of the JDK and the engine.
     *
     * @param engine a class loader with the engine's class files as resources
     */
    public ClassTable(@NotNull ClassLoader engine) {
        this(engine, null, Map.of());
    }

    /**
     * Creates a {@link ClassTable} instance.
     *
     * @param engine     a class loader with the engine's class files as resources
     * @param below      the table of the JDK and the engine, or {@code null} if this is that table
     * @param modClasses the classes of a mod and its required mods by internal name
     */
    private ClassTable(@NotNull ClassLoader engine, @Nullable ClassTable below, @NotNull Map<@NotNull String, @NotNull ClassSummary> modClasses) {
        this.engine     = engine;
        this.below      = below;
        this.modClasses = modClasses;

        this.found = new HashMap<>();
    }

    /**
     * Creates the {@link ClassTable} instance of a mod over this table.
     *
     * @param classes the classes of the mod and its required mods by internal name
     * @return the created {@link ClassTable} instance
     */
    @NotNull ClassTable withMod(@NotNull Map<@NotNull String, @NotNull ClassSummary> classes) {
        return new ClassTable(this.engine, this, classes);
    }

    /**
     * Finds a class.
     *
     * @param className the internal name
     * @return the class, or {@code null} if there is none
     */
    public @Nullable ClassSummary find(@NotNull String className) {
        ClassSummary modClass = this.modClasses.get(className);

        if (modClass != null) {
            return modClass;
        }

        return this.below != null ? this.below.find(className) : this.found.computeIfAbsent(className, this::read).orElse(null);
    }

    private @NotNull Optional<ClassSummary> read(@NotNull String className) {
        ClassSummary.Origin origin = ClassSummary.Origin.JDK;
        InputStream resource = ClassLoader.getPlatformClassLoader().getResourceAsStream(className + CLASS_SUFFIX);

        if (resource == null) {
            origin   = ClassSummary.Origin.ENGINE;
            resource = this.engine.getResourceAsStream(className + CLASS_SUFFIX);
        }

        if (resource == null) {
            return Optional.empty();
        }

        try (InputStream input = resource) {
            return Optional.of(ClassSummary.read(input.readAllBytes(), origin));
        } catch (IOException exception) {
            throw new UncheckedIOException(Exceptions.format("The class {0} of the engine cannot be read.", className), exception);
        }
    }

    /**
     * Resolves a member reference: the class and its superclasses first, then all their interfaces.
     *
     * @param ownerName  the class the reference names, not an array
     * @param name       the member name
     * @param descriptor the member descriptor
     * @return the member and the class that declares it, or {@code null} if there is none
     */
    public @Nullable Resolved resolve(@NotNull String ownerName, @NotNull String name, @NotNull String descriptor) {
        String key = name + descriptor;

        for (ClassSummary type = this.find(ownerName); type != null; type = type.findSuperName() == null ? null : this.find(type.findSuperName())) {
            MemberSummary member = type.getMembers().get(key);

            if (member == null && SIGNATURE_POLYMORPHIC.contains(type.getName())) {
                member = type.getMembers().values().stream().filter(candidate -> candidate.getName().equals(name)).findFirst().orElse(null);
            }

            if (member != null) {
                return new Resolved(type, member);
            }
        }

        for (ClassSummary type : this.findSupertypes(ownerName)) {
            MemberSummary member = type.isInterface() ? type.getMembers().get(key) : null;

            if (member != null) {
                return new Resolved(type, member);
            }
        }

        return null;
    }

    /**
     * Lists the superclasses and interfaces of a class, direct and indirect, each once. A type that is not found is left out.
     *
     * @param className the internal name
     * @return the supertypes without the class itself, nearer ones first
     */
    public @NotNull Collection<@NotNull ClassSummary> findSupertypes(@NotNull String className) {
        Map<String, ClassSummary> supertypes = new LinkedHashMap<>();
        Deque<String> open = new ArrayDeque<>(List.of(className));

        while (!open.isEmpty()) {
            ClassSummary type = this.find(open.poll());

            if (type == null || supertypes.putIfAbsent(type.getName(), type) != null) {
                continue;
            }

            if (type.findSuperName() != null) {
                open.add(type.findSuperName());
            }

            open.addAll(type.getInterfaceNames());
        }

        supertypes.remove(className);

        return supertypes.values();
    }
}
