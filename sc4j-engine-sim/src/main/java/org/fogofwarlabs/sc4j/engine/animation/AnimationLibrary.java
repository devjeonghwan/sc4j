package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds every animation of a mod: the kinds, the programs and the animation sets, each in a registry that owns their indices (element
 * {@code n} of a list given to the constructor has index {@code n}). An image type names its set by content id; the content definition that
 * holds the library resolves it.
 * <p>
 * The library checks when it is created that every set refers only to its kinds and programs. It is immutable; the games of a session share
 * it.
 */
public final class AnimationLibrary {
    /**
     * The library without animations.
     */
    public static final @NotNull AnimationLibrary EMPTY = new AnimationLibrary(List.of(), List.of(), List.of());

    private final @NotNull TypeRegistry<AnimationKind> kinds;
    private final @NotNull TypeRegistry<AnimationProgram> programs;
    private final @NotNull TypeRegistry<AnimationSet> sets;

    /**
     * Creates an {@link AnimationLibrary} instance.
     *
     * @param kinds    the kinds in index order
     * @param programs the programs in index order
     * @param sets     the animation sets in index order
     * @throws IllegalArgumentException if an element or a content id is listed twice, or a set refers to a kind or program the library does not list
     */
    public AnimationLibrary(@NotNull List<@NotNull AnimationKind> kinds, @NotNull List<@NotNull AnimationProgram> programs,
                            @NotNull List<@NotNull AnimationSet> sets) {
        this.kinds    = new TypeRegistry<>("animation kind");
        this.programs = new TypeRegistry<>("animation program");
        this.sets     = new TypeRegistry<>("animation set");

        for (AnimationKind kind : kinds) {
            this.kinds.register(kind);
        }

        for (AnimationProgram program : programs) {
            this.programs.register(program);
        }

        for (AnimationSet set : sets) {
            for (int animation = 0; animation < set.getAnimationCount(); animation++) {
                AnimationKind kind = set.getKind(animation);
                AnimationProgram program = set.getProgram(kind);

                if (!this.kinds.contains(kind)) {
                    throw Exceptions.newIllegalArgumentException("The animation set {0} uses the kind {1} of another library.", set, kind);
                }

                if (program == null || !this.programs.contains(program)) {
                    throw Exceptions.newIllegalArgumentException("The animation set {0} uses the program {1} of another library.", set, program);
                }
            }

            this.sets.register(set);
        }

        this.kinds.freeze();
        this.programs.freeze();
        this.sets.freeze();
    }

    /**
     * @return the kinds in index order, frozen
     */
    public @NotNull TypeRegistry<AnimationKind> getKinds() {
        return this.kinds;
    }

    /**
     * @return the programs in index order, frozen
     */
    public @NotNull TypeRegistry<AnimationProgram> getPrograms() {
        return this.programs;
    }

    /**
     * @return the animation sets in index order, frozen
     */
    public @NotNull TypeRegistry<AnimationSet> getSets() {
        return this.sets;
    }
}
