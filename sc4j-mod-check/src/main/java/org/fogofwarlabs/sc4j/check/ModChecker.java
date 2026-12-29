package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.classfile.*;
import java.lang.classfile.constantpool.*;
import java.util.*;

/**
 * Checks the classes of a mod before any of them is loaded: every class, method and field they name must be open to mods ({@link ModAccess}).
 * <p>
 * It reads the constant pool of each class file, which holds every name the code can use, whether an instruction uses it or not, and the
 * descriptors of the declared members. Generic signatures and annotations are not read: they reach nothing. One instance checks any number
 * of mods and keeps the engine classes it read. Not thread-safe.
 */
public final class ModChecker {
    private static final char ARRAY_START = '[';
    private static final int SHOWN_PLACES = 3;

    /**
     * Holds one refused class or member with the places that name it.
     */
    private static final class Refusal {
        private final @NotNull ProblemCode code;
        private final @NotNull String hint;
        private final @NotNull SortedSet<@NotNull String> places;

        private Refusal(@NotNull ProblemCode code, @NotNull String hint) {
            this.code   = code;
            this.hint   = hint;
            this.places = new TreeSet<>();
        }

        private @NotNull String describePlaces() {
            List<String> shown = this.places.stream().limit(SHOWN_PLACES).toList();
            int hidden = this.places.size() - shown.size();

            return String.join(", ", shown) + (hidden == 0 ? "" : " and " + hidden + " more");
        }
    }

    /**
     * Creates a {@link ModChecker} instance.
     *
     * @param access what mods may name
     * @param engine a class loader with the class files of the runtime's class path as resources: the parent class loader of the mods in the
     *               runtime, one over the runtime's jars elsewhere. No class is loaded from it.
     * @return the created {@link ModChecker} instance
     */
    public static @NotNull ModChecker create(@NotNull ModAccess access, @NotNull ClassLoader engine) {
        return new ModChecker(access, new ClassTable(engine));
    }


    private final @NotNull ModAccess access;
    private final @NotNull ClassTable engineTable;

    private ModChecker(@NotNull ModAccess access, @NotNull ClassTable engineTable) {
        this.access      = access;
        this.engineTable = engineTable;
    }

    /**
     * Checks one mod. The classes of the required mods are only looked up, not checked.
     *
     * @param mod      the opened mod jar
     * @param required the opened jars of the mods it requires, directly and indirectly, in the order its class loader searches them
     * @return the result, with one problem for each refused class or member and the classes that name it
     * @throws IOException if a jar cannot be read
     */
    public @NotNull ValidationResult check(@NotNull ModJar mod, @NotNull List<@NotNull ModJar> required) throws IOException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        Map<String, ClassSummary> modClasses = new HashMap<>();
        List<ClassModel> checked = new ArrayList<>();

        for (ModJar jar : required) {
            for (byte[] contents : jar.getClassFiles().values()) {
                try {
                    ClassSummary summary = ClassSummary.read(contents, ClassSummary.Origin.MOD);

                    modClasses.putIfAbsent(summary.getName(), summary);
                } catch (IllegalArgumentException exception) {
                    // The check of the required mod itself reports it.
                    continue;
                }
            }
        }

        for (Map.Entry<String, byte[]> entry : mod.getClassFiles().entrySet()) {
            String packageName = entry.getKey().substring(0, Math.max(0, entry.getKey().lastIndexOf('/')));

            if (this.access.isReserved(packageName)) {
                problems.add(ProblemCode.ARCHIVE_ENTRY, entry.getKey().replace('/', '.'), "The package belongs to Java or the engine. Use a package of your own.");

                continue;
            }

            try {
                ClassModel model = ClassFile.of().parse(entry.getValue());
                ClassSummary summary = ClassSummary.of(model, ClassSummary.Origin.MOD);

                modClasses.putIfAbsent(summary.getName(), summary);
                checked.add(model);
            } catch (IllegalArgumentException exception) {
                problems.add(ProblemCode.CODE_UNREADABLE, entry.getKey().replace('/', '.'), "It is not a class file of this Java version: {0}", exception.getMessage());
            }
        }

        ClassTable table = this.engineTable.withMod(modClasses);
        SortedMap<String, Refusal> refusals = new TreeMap<>();

        for (ClassModel model : checked) {
            try {
                this.checkClass(model, table, refusals);
            } catch (IllegalArgumentException exception) {
                problems.add(ProblemCode.CODE_UNREADABLE, model.thisClass().asInternalName().replace('/', '.'), "The class file is damaged: {0}", exception.getMessage());
            }
        }

        for (Map.Entry<String, Refusal> entry : refusals.entrySet()) {
            Refusal refusal = entry.getValue();

            problems.add(refusal.code, entry.getKey(), "{0} In: {1}", refusal.hint, refusal.describePlaces());
        }

        return problems.build();
    }

    private void checkClass(@NotNull ClassModel model, @NotNull ClassTable table, @NotNull Map<@NotNull String, @NotNull Refusal> refusals) {
        String place = model.thisClass().asInternalName().replace('/', '.');

        for (PoolEntry entry : model.constantPool()) {
            switch (entry) {
                case ClassEntry type -> this.checkClassName(type.asInternalName(), place, table, refusals);
                case MemberRefEntry member -> this.checkMember(member, place, table, refusals);
                case MethodTypeEntry type -> this.checkDescriptor(type.descriptor().stringValue(), place, table, refusals);
                case DynamicConstantPoolEntry dynamic -> this.checkDescriptor(dynamic.type().stringValue(), place, table, refusals);
                default -> {
                }
            }
        }

        for (MethodModel method : model.methods()) {
            this.checkDescriptor(method.methodType().stringValue(), place, table, refusals);
        }

        for (FieldModel field : model.fields()) {
            this.checkDescriptor(field.fieldType().stringValue(), place, table, refusals);
        }
    }

    private void checkDescriptor(@NotNull String descriptor, @NotNull String place,
                                 @NotNull ClassTable table, @NotNull Map<@NotNull String, @NotNull Refusal> refusals) {
        for (String name : MemberSummary.findTypes(descriptor)) {
            this.checkClassName(name, place, table, refusals);
        }
    }

    private void checkClassName(@NotNull String name, @NotNull String place,
                                @NotNull ClassTable table, @NotNull Map<@NotNull String, @NotNull Refusal> refusals) {
        if (name.charAt(0) == ARRAY_START) {
            this.checkDescriptor(name, place, table, refusals);

            return;
        }

        ClassSummary type = table.find(name);

        if (type != null) {
            String hint = this.access.findRefusal(type, table);

            if (hint != null) {
                addRefusal(refusals, name, ProblemCode.CODE_REFUSED, hint, place);
            }

            return;
        }

        // A name nobody provides cannot be loaded, such as the optional part of a library. Only a part of the engine is worth a message.
        if (this.access.isReserved(name.substring(0, Math.max(0, name.lastIndexOf('/'))))) {
            addRefusal(refusals, name, ProblemCode.CODE_MISSING, "This engine version does not have it.", place);
        }
    }

    private void checkMember(@NotNull MemberRefEntry reference, @NotNull String place,
                             @NotNull ClassTable table, @NotNull Map<@NotNull String, @NotNull Refusal> refusals) {
        String ownerName = reference.owner().asInternalName();

        if (ownerName.charAt(0) == ARRAY_START || table.find(ownerName) == null) {
            // Arrays only have clone and the methods of Object; a missing owner is reported by its class entry.
            return;
        }

        String name = reference.name().stringValue();
        String descriptor = reference.type().stringValue();
        ClassTable.Resolved resolved = table.resolve(ownerName, name, descriptor);

        if (resolved == null) {
            if (this.isComplete(ownerName, table)) {
                addRefusal(refusals, ownerName + "." + name + descriptor, ProblemCode.CODE_MISSING, "The class does not have it.", place);
            }

            return;
        }

        ClassSummary owner = resolved.getOwner();

        if (owner.getOrigin() == ClassSummary.Origin.MOD) {
            return;
        }

        String hint = this.access.findRefusal(owner, table);

        if (hint != null) {
            addRefusal(refusals, owner.getName(), ProblemCode.CODE_REFUSED, hint, place);

            return;
        }

        hint = this.access.findRefusal(owner, resolved.getMember(), table);

        if (hint != null) {
            addRefusal(refusals, owner.getName() + "." + resolved.getMember().describe(), ProblemCode.CODE_REFUSED, hint, place);
        }
    }

    /**
     * Checks whether every supertype of a class is known, so that a member that was not found does not exist.
     */
    private boolean isComplete(@NotNull String className, @NotNull ClassTable table) {
        ClassSummary type = table.find(className);

        if (type == null) {
            return false;
        }

        for (String superName : type.getInterfaceNames()) {
            if (!this.isComplete(superName, table)) {
                return false;
            }
        }

        return type.findSuperName() == null || this.isComplete(type.findSuperName(), table);
    }

    private static void addRefusal(@NotNull Map<@NotNull String, @NotNull Refusal> refusals, @NotNull String subject,
                                   @NotNull ProblemCode code, @NotNull String hint, @NotNull String place) {
        refusals.computeIfAbsent(subject.replace('/', '.'), key -> new Refusal(code, hint)).places.add(place);
    }
}
