package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Names one setting together with the Java type of its value, so that a value is read and written typed
 * ({@link org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues#get}). Each {@link SettingDefinition} has one key; a mod that reads a
 * setting of its manifest makes the same key with {@link #of}, a list setting's key with {@link #ofList}. Two keys are equal when their name,
 * value type and element type are.
 *
 * @param <T> the Java type of the setting's value
 */
public final class SettingKey<T> {
    /**
     * Creates a {@link SettingKey} instance.
     *
     * @param <T>       the Java type of the value
     * @param name      the name of the setting, its {@code key} in the manifest and in the settings value file
     * @param valueType the Java type of the value: {@link java.nio.file.Path} for {@code directory} and {@code file}, {@link String} for
     *                  {@code choice} and {@code string}, {@link Boolean} for {@code boolean}, {@link Integer} for {@code integer},
     *                  {@link Double} for {@code decimal}, the enumeration for {@code enum}, {@link KeyBindings} for {@code keyBindings},
     *                  {@link IntegerPair} for {@code pair} and {@link DecimalPair} for {@code decimalPair}
     * @return the created {@link SettingKey} instance
     */
    public static <T> @NotNull SettingKey<T> of(@NotNull String name, @NotNull Class<T> valueType) {
        return new SettingKey<>(name, valueType, null);
    }

    /**
     * Creates a {@link SettingKey} instance of a {@code list} setting.
     *
     * @param <E>         the Java type of the list's elements
     * @param name        the name of the setting, its key in the settings value file
     * @param elementType the Java type of the list's elements
     * @return the created {@link SettingKey} instance, whose value type is {@link List}
     */
    @SuppressWarnings("unchecked")
    public static <E> @NotNull SettingKey<List<E>> ofList(@NotNull String name, @NotNull Class<E> elementType) {
        Class<List<E>> listType = (Class<List<E>>) (Class<?>) List.class;

        return new SettingKey<>(name, listType, elementType);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> valueType;
    private final @Nullable Class<?> elementType;

    private SettingKey(@NotNull String name, @NotNull Class<T> valueType, @Nullable Class<?> elementType) {
        this.name        = name;
        this.valueType   = valueType;
        this.elementType = elementType;
    }

    /**
     * @return the name of the setting, its {@code key} in the manifest and in the settings value file
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the Java type of the setting's value
     */
    public @NotNull Class<T> getValueType() {
        return this.valueType;
    }

    /**
     * @return the Java type of the elements of a list setting's value, or {@code null} for a setting of another type
     */
    public @Nullable Class<?> getElementType() {
        return this.elementType;
    }


    /**
     * Compares this key with another object.
     *
     * @param other the object
     * @return {@code true} if the other object is a key of the same name, value type and element type, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SettingKey<?> key && key.name.equals(this.name) && key.valueType == this.valueType && key.elementType == this.elementType;
    }

    /**
     * @return the hash code of the name, value type and element type
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.name, this.valueType, this.elementType);
    }

    /**
     * @return the name of the setting
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
