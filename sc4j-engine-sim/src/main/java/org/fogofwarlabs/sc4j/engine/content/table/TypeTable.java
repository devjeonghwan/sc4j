package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Holds the per-game values of the types of one content kind: one column per stored property of the kind, one row per type at the type index.
 * A game creates the table from the content definition when it is created, so every game starts from the definitions and changes only its own
 * copy; the write, hash and snapshot rules of {@link PropertyTable} apply.
 * <p>
 * The typed accessors name the property and the type; an index form exists only through the column of a property ({@code getColumn}).
 *
 * @param <T> the identity type
 */
public final class TypeTable<T extends ContentType> extends PropertyTable<T> {
    /**
     * Creates a {@link TypeTable} instance from the definitions of the types of a kind.
     *
     * @param content the content definition
     * @param kind    the kind
     * @throws IllegalArgumentException if a definition refers to a type that is not registered in the content
     */
    TypeTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind) {
        super(content, kind, content.getProperties(kind), content.getTypes(kind).getCount());

        for (int index = 0; index < this.getTypeCount(); index++) {
            TypeDefinition<T> definition = content.getDefinition(kind, index);

            for (TypeProperty<?> property : this.getStoredProperties()) {
                this.copyValue(property, index, definition);
            }
        }
    }

    private <V> void copyValue(@NotNull TypeProperty<V> property, int index, @NotNull TypeDefinition<T> definition) {
        this.initialize(property, index, definition.get(property));
    }

    /**
     * Sets the value of a stored property of any family, written through the property itself, such as a value a schema-driven reader read
     * (map settings). Code that names an engine property uses the typed setters.
     *
     * @param <V>      the value type
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <V> void setValue(@NotNull TypeProperty<V> property, @NotNull T type, @Nullable V value) {
        this.initialize(property, this.requireIndex(type), value);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the value of the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public int get(@NotNull IntProperty property, @NotNull T type) {
        return this.getColumn(property).get(this.requireIndex(type));
    }

    /**
     * Sets the value of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull IntProperty property, @NotNull T type, int value) {
        this.getColumn(property).set(this.requireIndex(type), value);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the value of the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public boolean get(@NotNull BooleanProperty property, @NotNull T type) {
        return this.getColumn(property).get(this.requireIndex(type));
    }

    /**
     * Sets the value of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull BooleanProperty property, @NotNull T type, boolean value) {
        this.getColumn(property).set(this.requireIndex(type), value);
    }

    /**
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @return the referenced type, or {@code null} for none
     * @throws IllegalArgumentException  if the property is not a stored property of the table or the type is not registered in the content
     * @throws IndexOutOfBoundsException if the stored index names no registered type
     */
    public <R extends ContentType> @Nullable R get(@NotNull ReferenceProperty<R> property, @NotNull T type) {
        return this.getContent().getTypes(property.getReferencedKind()).resolve(this.getColumn(property).get(this.requireIndex(type)));
    }

    /**
     * Sets the referenced type of a type.
     *
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @param value    the referenced type registered in the same content, or {@code null} for none
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <R extends ContentType> void set(@NotNull ReferenceProperty<R> property, @NotNull T type, @Nullable R value) {
        this.getColumn(property).set(this.requireIndex(type), this.getContent().getTypes(property.getReferencedKind()).requireIndex(value));
    }

    /**
     * @param property the property
     * @param type     the type
     * @param kind     the resource kind
     * @return the amount of the resource kind
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public int get(@NotNull CostProperty property, @NotNull T type, @NotNull ResourceKind kind) {
        return this.getColumn(property).get(this.getCostIndex(type, kind));
    }

    /**
     * Sets the amount of one resource kind of a type.
     *
     * @param property the property
     * @param type     the type
     * @param kind     the resource kind
     * @param value    the amount
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public void set(@NotNull CostProperty property, @NotNull T type, @NotNull ResourceKind kind, int value) {
        this.getColumn(property).set(this.getCostIndex(type, kind), value);
    }

    private int getCostIndex(@NotNull T type, @NotNull ResourceKind kind) {
        TypeRegistry<ResourceKind> kinds = this.getContent().getTypes(ResourceKind.KIND);

        return this.requireIndex(type) * kinds.getCount() + kinds.requireIndex(kind);
    }

    /**
     * Checks whether the tag set of a type holds a tag.
     *
     * @param <G>      the tag enum
     * @param property the property
     * @param type     the type
     * @param tag      the tag
     * @return {@code true} if the set holds the tag, {@code false} otherwise
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public <G extends Enum<G>> boolean has(@NotNull TagSetProperty<G> property, @NotNull T type, @NotNull G tag) {
        return (this.getColumn(property).get(this.requireIndex(type)) & property.getMask(tag)) != 0;
    }

    /**
     * Sets the tag set of a type.
     *
     * @param <G>      the tag enum
     * @param property the property
     * @param type     the type
     * @param tags     the tags
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public <G extends Enum<G>> void set(@NotNull TagSetProperty<G> property, @NotNull T type, @NotNull Set<G> tags) {
        this.getColumn(property).set(this.requireIndex(type), property.getMask(tags));
    }

    /**
     * @param <K>      the key enum
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @param key      the key
     * @return the referenced type of the key, or {@code null} for none
     * @throws IllegalArgumentException  if the property is not a stored property of the table or the type is not registered in the content
     * @throws IndexOutOfBoundsException if the stored index names no registered type
     */
    public <K extends Enum<K>, R extends ContentType> @Nullable R get(@NotNull KeyedReferenceProperty<K, R> property, @NotNull T type, @NotNull K key) {
        int index = this.requireIndex(type) * property.getWidth(this.getContent()) + key.ordinal();

        return this.getContent().getTypes(property.getReferencedKind()).resolve(this.getColumn(property).get(index));
    }

    /**
     * Sets the referenced type of one key of a type.
     *
     * @param <K>      the key enum
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @param key      the key
     * @param value    the referenced type registered in the same content, or {@code null} for none
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <K extends Enum<K>, R extends ContentType> void set(@NotNull KeyedReferenceProperty<K, R> property, @NotNull T type, @NotNull K key,
                                                               @Nullable R value) {
        int index = this.requireIndex(type) * property.getWidth(this.getContent()) + key.ordinal();

        this.getColumn(property).set(index, this.getContent().getTypes(property.getReferencedKind()).requireIndex(value));
    }
}
