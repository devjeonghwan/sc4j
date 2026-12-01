package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one named animation of the animation sets, such as idle, walk or death. An animation library registers its kinds and owns
 * their indices; a mod declares its kinds once, as constants, or takes them from the library it loaded.
 */
public final class AnimationKind extends ContentType {
    /**
     * The kind of the animation kinds of the animation library.
     */
    public static final @NotNull ContentKind<AnimationKind> KIND = new ContentKind<>("animationKinds");

    /**
     * Creates an {@link AnimationKind} instance.
     *
     * @param id the content id
     */
    public AnimationKind(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the animation kinds of the animation library, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<AnimationKind> getKind() {
        return KIND;
    }
}
