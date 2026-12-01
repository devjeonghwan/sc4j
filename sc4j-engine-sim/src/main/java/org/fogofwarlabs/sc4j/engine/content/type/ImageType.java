package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one image type: a graphic with its animation set. Its values are in the per-game image type table.
 */
public final class ImageType extends ContentType {
    /**
     * The kind of the image types.
     */
    public static final @NotNull ContentKind<ImageType> KIND = new ContentKind<>("images", ImageType::new);

    /**
     * Creates an {@link ImageType} instance.
     *
     * @param id the content id
     */
    public ImageType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the image types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<ImageType> getKind() {
        return KIND;
    }
}
