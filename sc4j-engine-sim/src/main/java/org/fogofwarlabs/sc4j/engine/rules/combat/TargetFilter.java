package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Selects the units a weapon may hit by their type: the movement layers a target may move on (any layer when none is listed), the tags a target
 * must have and the tags it must not have. A filter is immutable; a system resolves it against a content once ({@link #resolve}) and tests
 * targets through the resolved form without allocation. A data file writes {@code {"layers": ["ground"], "tags": [...], "excludedTags": [...]}};
 * every field is optional.
 */
public final class TargetFilter {
    /**
     * The filter that selects every unit.
     */
    public static final @NotNull TargetFilter ANY = new TargetFilter(Set.of(), Set.of(), Set.of());

    private static final @NotNull String LAYERS_FIELD = "layers";
    private static final @NotNull String TAGS_FIELD = "tags";
    private static final @NotNull String EXCLUDED_TAGS_FIELD = "excludedTags";
    private static final @NotNull Set<@NotNull String> FIELDS = Set.of(LAYERS_FIELD, TAGS_FIELD, EXCLUDED_TAGS_FIELD);

    /**
     * Builds {@link TargetFilter} instances; a new builder selects every unit.
     */
    public static final class Builder {
        private final @NotNull Set<@NotNull MovementLayer> layers;
        private final @NotNull Set<@NotNull UnitTag> requiredTags;
        private final @NotNull Set<@NotNull UnitTag> excludedTags;

        /**
         * Creates a {@link Builder} instance that selects every unit.
         */
        public Builder() {
            this.layers       = new LinkedHashSet<>();
            this.requiredTags = new LinkedHashSet<>();
            this.excludedTags = new LinkedHashSet<>();
        }

        /**
         * Adds a movement layer a target may move on; once a layer is added, a target on another layer is not selected.
         *
         * @param layer the movement layer
         * @return this instance for chaining
         */
        public @NotNull Builder addLayer(@NotNull MovementLayer layer) {
            this.layers.add(layer);

            return this;
        }

        /**
         * Adds a tag a target must have.
         *
         * @param tag the tag
         * @return this instance for chaining
         */
        public @NotNull Builder requireTag(@NotNull UnitTag tag) {
            this.requiredTags.add(tag);

            return this;
        }

        /**
         * Adds a tag a target must not have.
         *
         * @param tag the tag
         * @return this instance for chaining
         */
        public @NotNull Builder excludeTag(@NotNull UnitTag tag) {
            this.excludedTags.add(tag);

            return this;
        }

        /**
         * Builds a {@link TargetFilter} instance from the current selection.
         *
         * @return the built {@link TargetFilter} instance
         */
        public @NotNull TargetFilter build() {
            return new TargetFilter(copy(this.layers), copy(this.requiredTags), copy(this.excludedTags));
        }
    }

    /**
     * Holds a filter resolved against one content: the selected layers by layer index and the tag bits by word, tested without allocation.
     */
    public static final class Resolved {
        private final boolean @NotNull [] layers;
        private final boolean anyLayer;
        private final int @NotNull [] requiredWords;
        private final int @NotNull [] excludedWords;

        private Resolved(boolean @NotNull [] layers, boolean anyLayer, int @NotNull [] requiredWords, int @NotNull [] excludedWords) {
            this.layers        = layers;
            this.anyLayer      = anyLayer;
            this.requiredWords = requiredWords;
            this.excludedWords = excludedWords;
        }

        /**
         * Tests a target type.
         *
         * @param layerIndex the movement layer index of the target type in the content, or {@link TypeRegistry#NO_INDEX} for none
         * @param tags       the column of the tag sets of the unit types ({@link TypeSetProperty})
         * @param row        the row of the target type, its type index
         * @return {@code true} if the filter selects the target type, {@code false} otherwise
         */
        public boolean matches(int layerIndex, @NotNull IntColumn tags, int row) {
            if (!this.anyLayer && (layerIndex < 0 || layerIndex >= this.layers.length || !this.layers[layerIndex])) {
                return false;
            }

            int offset = row * this.requiredWords.length;

            for (int word = 0; word < this.requiredWords.length; word++) {
                int bits = tags.get(offset + word);

                if ((bits & this.requiredWords[word]) != this.requiredWords[word] || (bits & this.excludedWords[word]) != 0) {
                    return false;
                }
            }

            return true;
        }
    }

    /**
     * Reads a filter from a data file: an object of the optional fields {@code layers}, {@code tags} and {@code excludedTags}, each an array of
     * content ids.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the filter
     * @throws IOException if the value is not such an object or names a missing type
     */
    public static @NotNull TargetFilter readJson(@NotNull Object value, @NotNull String location,
                                                 @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);

        for (Object name : object.getNames()) {
            if (!FIELDS.contains(String.valueOf(name))) {
                throw Exceptions.newIOException("{0}: unknown field.", object.getLocation(String.valueOf(name)));
            }
        }

        return new TargetFilter(readSet(object, LAYERS_FIELD, MovementLayer.KIND, context), readSet(object, TAGS_FIELD, UnitTag.KIND, context),
                                readSet(object, EXCLUDED_TAGS_FIELD, UnitTag.KIND, context));
    }

    private static <T extends ContentType> @NotNull Set<@NotNull T> readSet(@NotNull JsonObjectReader object, @NotNull String field,
                                                                            @NotNull ContentKind<T> kind,
                                                                            @NotNull PropertyReadContext context) throws IOException {
        if (!object.has(field)) {
            return Set.of();
        }

        List<?> ids = object.getArray(field);
        List<T> types = new ArrayList<>(ids.size());

        for (int index = 0; index < ids.size(); index++) {
            String location = JsonObjectReader.getElementLocation(object.getLocation(field), index);

            types.add(context.resolve(kind, JsonObjectReader.toText(ids.get(index), location), location));
        }

        return copy(types);
    }

    private static <T> @NotNull Set<@NotNull T> copy(@NotNull Iterable<@NotNull T> values) {
        Set<T> copy = new LinkedHashSet<>();

        for (T value : values) {
            copy.add(value);
        }

        return Collections.unmodifiableSet(copy);
    }

    private static int @NotNull [] toWords(@NotNull Set<@NotNull UnitTag> tags, @NotNull TypeRegistry<UnitTag> registry, int wordCount) {
        int[] words = new int[wordCount];

        for (UnitTag tag : tags) {
            int index = registry.requireIndex(tag);

            words[index / TypeSetProperty.WORD_BITS] |= 1 << (index % TypeSetProperty.WORD_BITS);
        }

        return words;
    }


    private final @NotNull Set<@NotNull MovementLayer> layers;
    private final @NotNull Set<@NotNull UnitTag> requiredTags;
    private final @NotNull Set<@NotNull UnitTag> excludedTags;

    private TargetFilter(@NotNull Set<@NotNull MovementLayer> layers, @NotNull Set<@NotNull UnitTag> requiredTags,
                         @NotNull Set<@NotNull UnitTag> excludedTags) {
        this.layers       = layers;
        this.requiredTags = requiredTags;
        this.excludedTags = excludedTags;
    }

    /**
     * @return the movement layers a target may move on, empty for any layer; the set cannot be changed
     */
    public @NotNull Set<@NotNull MovementLayer> getLayers() {
        return this.layers;
    }

    /**
     * @return the tags a target must have; the set cannot be changed
     */
    public @NotNull Set<@NotNull UnitTag> getRequiredTags() {
        return this.requiredTags;
    }

    /**
     * @return the tags a target must not have; the set cannot be changed
     */
    public @NotNull Set<@NotNull UnitTag> getExcludedTags() {
        return this.excludedTags;
    }


    /**
     * Resolves the filter against a content, whose registries own the layer and tag indices.
     *
     * @param content the content
     * @return the resolved filter
     * @throws IllegalArgumentException if the filter names a layer or a tag that is not registered in the content
     */
    public @NotNull Resolved resolve(@NotNull TypeResolver content) {
        TypeRegistry<MovementLayer> layerRegistry = content.getTypes(MovementLayer.KIND);
        TypeRegistry<UnitTag> tagRegistry = content.getTypes(UnitTag.KIND);
        int wordCount = TypeSetProperty.getWordCount(tagRegistry.getCount());
        boolean[] selectedLayers = new boolean[layerRegistry.getCount()];

        for (MovementLayer layer : this.layers) {
            selectedLayers[layerRegistry.requireIndex(layer)] = true;
        }

        return new Resolved(selectedLayers, this.layers.isEmpty(), toWords(this.requiredTags, tagRegistry, wordCount),
                            toWords(this.excludedTags, tagRegistry, wordCount));
    }

    /**
     * @return the selection, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "layers " + this.layers + ", tags " + this.requiredTags + ", excluded tags " + this.excludedTags;
    }
}
