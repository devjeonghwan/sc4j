package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Names one setting together with the Java type of its value, so that a value is read and written typed
 * ({@link org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues#get}). Each {@link SettingDefinition} has one key; a mod that reads a
 * setting of its manifest makes the same key with {@link #of}. Two keys are equal when their name and value type are.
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
     *                  {@code choice} and {@code string}, {@link Boolean} for {@code boolean} and {@link Integer} for {@code integer}
     * @return the created {@link SettingKey} instance
     */
    public static <T> @NotNull SettingKey<T> of(@NotNull String name, @NotNull Class<T> valueType) {
        return new SettingKey<>(name, valueType);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> valueType;

    private SettingKey(@NotNull String name, @NotNull Class<T> valueType) {
        this.name      = name;
        this.valueType = valueType;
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
     * Compares this key with another object.
     *
     * @param other the object
     * @return {@code true} if the other object is a key of the same name and value type, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SettingKey<?> key && key.name.equals(this.name) && key.valueType == this.valueType;
    }

    /**
     * @return the hash code of the name and value type
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.name, this.valueType);
    }

    /**
     * @return the name of the setting
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
