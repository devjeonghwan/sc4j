package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the setting types of a settings schema, as the manifest's {@code type} field writes them, with what a value of each type is. The
 * conversion and the checks of a type's values belong to its {@link SettingDefinition} subclass.
 */
public enum SettingType {
    /**
     * A directory ({@link DirectorySetting}); the JSON value is its path.
     */
    DIRECTORY("directory", "a directory path"),
    /**
     * A file ({@link FileSetting}); the JSON value is its path.
     */
    FILE("file", "a file path"),
    /**
     * One of a list of options ({@link ChoiceSetting}).
     */
    CHOICE("choice", "one of the options"),
    /**
     * {@code true} or {@code false} ({@link BooleanSetting}).
     */
    BOOLEAN("boolean", "true or false"),
    /**
     * A 32-bit integer ({@link IntegerSetting}).
     */
    INTEGER("integer", "an integer"),
    /**
     * A text ({@link StringSetting}).
     */
    STRING("string", "a text");

    /**
     * Returns the type of a manifest type name.
     *
     * @param name the manifest name, such as {@code directory}
     * @return the type, or {@code null} for an unknown name
     */
    public static @Nullable SettingType fromName(@NotNull String name) {
        for (SettingType type : values()) {
            if (type.name.equals(name)) {
                return type;
            }
        }

        return null;
    }


    private final @NotNull String name;
    private final @NotNull String expectation;

    /**
     * Creates a {@link SettingType} instance.
     *
     * @param name        the manifest name
     * @param expectation what a value of the type is, for messages
     */
    SettingType(@NotNull String name, @NotNull String expectation) {
        this.name        = name;
        this.expectation = expectation;
    }

    /**
     * @return the manifest name, such as {@code directory}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return what a value of the type is, such as {@code a directory path}, for messages
     */
    public @NotNull String getExpectation() {
        return this.expectation;
    }
}
