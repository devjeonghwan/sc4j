package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.check.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.*;
import java.lang.classfile.constantpool.*;
import java.lang.classfile.instruction.*;
import java.util.*;

/**
 * Finds the engine members that mods can call, whose code reaches outside the mod folder, and that carry no decision
 * ({@code @ClosedToMods} or {@code @OpenToMods}).
 * <p>
 * A method reaches outside if its code calls a refused member of the JDK, a library, or an engine method that reaches outside. An open mark
 * ends the chain. An engine method that a reaching method overrides or implements reaches too, also when a closed module implements it. A
 * lambda belongs to the method that creates it.
 */
final class OutsideScan {
    private static final @NotNull String CLASS_INITIALIZER = "<clinit>";

    /**
     * Holds one method of the engine.
     */
    private static final class Method {
        private final @NotNull ClassSummary owner;
        private final @NotNull MemberSummary member;
        private final @NotNull Set<@NotNull Method> callers;
        private final @NotNull List<@NotNull String> direct;

        private boolean reaching;
        private @Nullable String reason;

        private Method(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
            this.owner   = owner;
            this.member  = member;
            this.callers = new LinkedHashSet<>();
            this.direct  = new ArrayList<>();

            this.reaching = false;
            this.reason   = null;
        }

        private @NotNull String describe() {
            return this.owner.getName().replace('/', '.') + "." + this.member.describe();
        }
    }

    private final @NotNull ModAccess access;
    private final @NotNull ClassTable table;
    private final @NotNull Set<@NotNull String> harmless;

    private final @NotNull Map<@NotNull String, @NotNull ClassModel> classes;
    private final @NotNull Map<@NotNull String, @NotNull Method> methods;

    /**
     * Creates an {@link OutsideScan} instance.
     *
     * @param access   what mods may name
     * @param table    the table that finds the classes of the JDK, the engine and its libraries
     * @param harmless the packages, types and members of the JDK that reach nothing outside, with slashes and {@code #} before a member
     * @param classes  the classes of all engine modules, also of the closed ones, by internal name
     */
    OutsideScan(@NotNull ModAccess access, @NotNull ClassTable table, @NotNull Set<@NotNull String> harmless,
                @NotNull Map<@NotNull String, @NotNull ClassModel> classes) {
        this.access   = access;
        this.table    = table;
        this.harmless = harmless;

        this.classes = classes;
        this.methods = new TreeMap<>();
    }

    /**
     * Finds the members that need a decision. Each problem names one member and the chain to what it reaches; members that only reach outside
     * through a listed one are left out, they follow once it is decided.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findUndecided() {
        for (String name : this.classes.keySet()) {
            ClassSummary type = Objects.requireNonNull(this.table.find(name));

            for (MemberSummary member : type.getMembers().values()) {
                if (member.isMethod()) {
                    this.methods.put(name + "." + member.getKey(), new Method(type, member));
                }
            }
        }

        this.classes.forEach(this::readCalls);
        this.linkOverrides();

        Deque<Method> open = new ArrayDeque<>();

        for (Method method : this.methods.values()) {
            if (!method.direct.isEmpty()) {
                method.reaching = true;
                method.reason   = method.direct.getFirst();
                open.add(method);
            }
        }

        SortedSet<String> undecided = new TreeSet<>();

        while (!open.isEmpty()) {
            Method method = open.poll();

            if (this.isOpen(method)) {
                continue;
            }

            if (this.isCallable(method)) {
                undecided.add(method.describe() + "  <- " + method.reason);

                continue;
            }

            for (Method caller : method.callers) {
                if (!caller.reaching) {
                    caller.reaching = true;
                    caller.reason   = method.describe() + " <- " + method.reason;
                    open.add(caller);
                }
            }
        }

        return List.copyOf(undecided);
    }

    /**
     * Finds the open members that hide a refused type: in a generic signature, or by an override that returns or takes a wider type.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findHiddenTypes() {
        SortedSet<String> hidden = new TreeSet<>();

        for (Map.Entry<String, ClassModel> entry : this.classes.entrySet()) {
            ClassSummary type = Objects.requireNonNull(this.table.find(entry.getKey()));

            if (!this.isVisible(type) || this.access.findRefusal(type, this.table) != null) {
                continue;
            }

            String place = entry.getKey().replace('/', '.');
            String signature = entry.getValue().findAttribute(Attributes.signature()).map(found -> found.signature().stringValue()).orElse(null);
            String named = signature == null ? null : this.findRefused(signature);

            if (named != null) {
                hidden.add(place + " has " + named + " in its generic supertypes");
            }

            for (MemberSummary member : type.getMembers().values()) {
                if (!member.isVisible() || member.isSynthetic() && !this.isBridge(type, member)) {
                    continue;
                }

                if (member.isSynthetic()) {
                    String target = this.findBridged(type, member);

                    if (target != null) {
                        hidden.add(place + "." + member.describe() + " hides " + target);
                    }

                    continue;
                }

                if (this.access.findRefusal(type, member, this.table) == null && member.findSignature() != null) {
                    named = this.findRefused(member.findSignature());

                    if (named != null) {
                        hidden.add(place + "." + member.describe() + " has " + named + " in its generic signature");
                    }
                }
            }
        }

        return List.copyOf(hidden);
    }

    /**
     * Finds the closed classes that a mod gets as an open engine type and could cast to another open type whose methods do something: the check of a mod
     * sees only the open type it names. A class with an open mark on the method is left out.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findCasts() {
        Set<String> handedOut = this.findHandedOut();
        SortedSet<String> casts = new TreeSet<>();

        for (String name : this.classes.keySet()) {
            ClassSummary type = Objects.requireNonNull(this.table.find(name));

            if (type.isInterface() || this.isOpenType(type)) {
                continue;
            }

            Map<String, ClassSummary> others = new LinkedHashMap<>();
            Set<String> known = new LinkedHashSet<>();

            for (ClassSummary supertype : this.table.findSupertypes(name)) {
                others.put(supertype.getName(), supertype);

                if (handedOut.contains(supertype.getName())) {
                    known.add(supertype.getName());
                }
            }

            if (known.isEmpty()) {
                continue;
            }

            for (String handed : known) {
                others.remove(handed);
                this.table.findSupertypes(handed).forEach(supertype -> others.remove(supertype.getName()));
            }

            Set<String> effects = new HashSet<>();

            for (ClassSummary other : others.values()) {
                MemberSummary effect = this.isOpenType(other) ? this.findEffect(type, other) : null;

                if (effect != null && effects.add(effect.getKey())) {
                    casts.add(name.replace('/', '.') + " is handed out as " + known.iterator().next().replace('/', '.') + " and casts to "
                              + other.getName().replace('/', '.') + "." + effect.describe());
                }
            }
        }

        return List.copyOf(casts);
    }

    /**
     * Collects the open engine types that a mod gets an object of: from a field or method, or as an argument of a method that a mod implements.
     */
    private @NotNull Set<@NotNull String> findHandedOut() {
        Set<String> handedOut = new HashSet<>();

        for (String name : this.classes.keySet()) {
            ClassSummary type = Objects.requireNonNull(this.table.find(name));

            if (!this.isOpenType(type)) {
                continue;
            }

            for (MemberSummary member : type.getMembers().values()) {
                if (!member.isVisible() || this.access.findRefusal(type, member, this.table) != null) {
                    continue;
                }

                String text = member.findSignature() != null ? member.findSignature() : member.getDescriptor();

                for (String part : text.substring(member.isOverridable() ? 0 : text.indexOf(')') + 1).split("[^A-Za-z0-9_/$]+")) {
                    ClassSummary named = part.length() < 2 ? null : this.table.find(part.substring(1));

                    if (named != null && this.classes.containsKey(named.getName()) && this.isOpenType(named)) {
                        handedOut.add(named.getName());
                    }
                }
            }
        }

        return handedOut;
    }

    private boolean isOpenType(@NotNull ClassSummary type) {
        return this.isVisible(type) && this.access.findRefusal(type, this.table) == null;
    }

    /**
     * Finds a method of an open type that does something when it is called: one without code of its own and without a result.
     */
    private @Nullable MemberSummary findEffect(@NotNull ClassSummary type, @NotNull ClassSummary other) {
        for (MemberSummary member : other.getMembers().values()) {
            ClassTable.Resolved implementation = this.table.resolve(type.getName(), member.getName(), member.getDescriptor());
            AccessMark mark = implementation == null ? null : implementation.getMember().findMark();

            if (member.isAbstract() && member.getDescriptor().endsWith(")V") && (mark == null || !mark.isOpen())) {
                return member;
            }
        }

        return null;
    }

    private void readCalls(@NotNull String className, @NotNull ClassModel model) {
        for (MethodModel source : model.methods()) {
            Method method = this.methods.get(className + "." + source.methodName().stringValue() + source.methodType().stringValue());

            source.code().ifPresent(code -> {
                for (CodeElement element : code) {
                    switch (element) {
                        case InvokeInstruction call -> this.addCall(method, call.owner().asInternalName(), call.name().stringValue(), call.type().stringValue());
                        case FieldInstruction use -> this.addCall(method, use.owner().asInternalName(), use.name().stringValue(), use.type().stringValue());
                        case InvokeDynamicInstruction dynamic -> {
                            for (var argument : dynamic.invokedynamic().bootstrap().arguments()) {
                                if (argument instanceof MethodHandleEntry handle) {
                                    this.addCall(method, handle.reference().owner().asInternalName(), handle.reference().name().stringValue(),
                                                 handle.reference().type().stringValue());
                                }
                            }
                        }
                        default -> {
                        }
                    }
                }
            });
        }
    }

    private void addCall(@NotNull Method caller, @NotNull String ownerName, @NotNull String name, @NotNull String descriptor) {
        ClassTable.Resolved target = ownerName.startsWith("[") ? null : this.table.resolve(ownerName, name, descriptor);

        if (target == null) {
            return;
        }

        ClassSummary owner = target.getOwner();

        if (owner.getOrigin() == ClassSummary.Origin.JDK) {
            if (!this.isHarmless(owner, target.getMember()) && (this.access.findRefusal(owner, this.table) != null
                                                                || this.access.findRefusal(owner, target.getMember(), this.table) != null)) {
                caller.direct.add(owner.getName().replace('/', '.') + "." + target.getMember().describe());
            }

            return;
        }

        if (!this.classes.containsKey(owner.getName())) {
            if (!owner.getPackageName().startsWith("org/jetbrains")) {
                caller.direct.add("library " + owner.getName().replace('/', '.') + "." + target.getMember().describe());
            }

            return;
        }

        Method called = this.methods.get(owner.getName() + "." + target.getMember().getKey());

        if (called != null) {
            called.callers.add(caller);
        }

        Method initializer = this.methods.get(owner.getName() + "." + CLASS_INITIALIZER + "()V");

        if (initializer != null && !owner.getName().equals(caller.owner.getName())) {
            initializer.callers.add(caller);
        }
    }

    /**
     * Lets each method hand its reach to the engine methods it overrides or implements.
     */
    private void linkOverrides() {
        for (Method method : this.methods.values()) {
            if (!method.member.isOverridable()) {
                continue;
            }

            for (ClassSummary supertype : this.table.findSupertypes(method.owner.getName())) {
                Method overridden = this.methods.get(supertype.getName() + "." + method.member.getKey());

                if (overridden != null && overridden.member.isOverridable()) {
                    method.callers.add(overridden);
                }
            }
        }
    }

    private boolean isHarmless(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
        if (this.harmless.contains(owner.getPackageName()) || this.harmless.contains(owner.getName())
            || this.harmless.contains(owner.getName() + "#" + member.getName()) || this.harmless.contains(owner.getName() + "#" + member.getKey())) {
            return true;
        }

        return owner.getOuterNames().stream().anyMatch(this.harmless::contains);
    }

    private boolean isVisible(@NotNull ClassSummary type) {
        return type.isVisible() && type.getOuterNames().stream().map(this.table::find).allMatch(outer -> outer != null && outer.isVisible());
    }

    /**
     * Checks whether a mod may call a method as it is marked now.
     */
    private boolean isCallable(@NotNull Method method) {
        if (method.member.getName().equals(CLASS_INITIALIZER) || !method.member.isVisible() || !this.isVisible(method.owner)) {
            return false;
        }

        return this.access.findRefusal(method.owner, this.table) == null && this.access.findRefusal(method.owner, method.member, this.table) == null;
    }

    private boolean isOpen(@NotNull Method method) {
        AccessMark mark = method.member.findMark() != null ? method.member.findMark() : this.access.findMark(method.owner, this.table);

        return mark != null && mark.isOpen();
    }

    /**
     * Finds the first refused class a generic signature names. Its own members decide nothing: it is a name an object can hide behind.
     */
    private @Nullable String findRefused(@NotNull String signature) {
        for (String part : signature.split("[^A-Za-z0-9_/$.]+")) {
            ClassSummary type = part.length() < 2 || part.indexOf('/') < 0 ? null : this.table.find(part.substring(1));

            if (type != null && this.access.findRefusal(type, this.table) != null) {
                return type.getName().replace('/', '.');
            }
        }

        return null;
    }

    private boolean isBridge(@NotNull ClassSummary type, @NotNull MemberSummary member) {
        return member.isOverridable() && this.findBridged(type, member) != null;
    }

    /**
     * Finds the refused member a bridge calls: one of the same name and number of parameters.
     */
    private @Nullable String findBridged(@NotNull ClassSummary type, @NotNull MemberSummary bridge) {
        if (this.access.findRefusal(type, bridge, this.table) != null) {
            return null;
        }

        for (MemberSummary member : type.getMembers().values()) {
            if (!member.isSynthetic() && member.getName().equals(bridge.getName())
                && member.describe().split(",").length == bridge.describe().split(",").length
                && this.access.findRefusal(type, member, this.table) != null) {
                return member.describe();
            }
        }

        return null;
    }
}
