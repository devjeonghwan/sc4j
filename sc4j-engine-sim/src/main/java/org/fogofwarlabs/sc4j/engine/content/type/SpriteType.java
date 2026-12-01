package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one sprite type: a drawn object made of images. Its values are in the per-game sprite type table.
 */
public final class SpriteType extends ContentType {
    /**
     * The kind of the sprite types.
     */
    public static final @NotNull ContentKind<SpriteType> KIND = new ContentKind<>("sprites", SpriteType::new);

    /**
     * Creates a {@link SpriteType} instance.
     *
     * @param id the content id
     */
    public SpriteType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the sprite types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<SpriteType> getKind() {
        return KIND;
    }
}
