package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.manifest.settings.ListSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingType;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Holds the settings the user typed for one run ({@link ModHostOptions#getTypedSettings()}): their values, which take the place of the saved
 * ones, the settings that are left to the settings files, and the folders and files the typed values name, which the mod may read.
 */
final class TypedSettings {
    private static final char VALUE_SEPARATOR = '=';
    private static final @NotNull String OPTION_PREFIX = "--";

    private static final @NotNull String SETTINGS_SUBJECT = "settings";

    /**
     * Parses typed settings and checks each value with its setting.
     *
     * @param schema        the settings of the run
     * @param texts         the settings, each {@code key=value}
     * @param workingFolder the absolute folder that relative paths start at
     * @return the created {@link TypedSettings} instance
     * @throws SettingValuesException if a text names no setting of the schema, a value fails the checks of its setting, or a setting that is no list
     *                                repeats
     */
    static @NotNull TypedSettings parse(@NotNull SettingsSchema schema, @NotNull List<@NotNull String> texts,
                                        @NotNull Path workingFolder) throws SettingValuesException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        List<String> arguments = new ArrayList<>();
        List<Permission> places = new ArrayList<>();

        for (String text : texts) {
            int separator = text.indexOf(VALUE_SEPARATOR);
            String key = separator < 0 ? text : text.substring(0, separator);
            String value = separator < 0 ? "" : text.substring(separator + 1);
            SettingDefinition<?> definition = schema.findDefinition(key);

            if (separator < 0) {
                problems.add(ProblemCode.VALUES_SYNTAX, SETTINGS_SUBJECT, "Expected <key>=<value>, not {0}.", text);

                continue;
            }

            if (definition == null) {
                problems.add(ProblemCode.VALUES_SYNTAX, SETTINGS_SUBJECT, "{0} is not one of the settings {1}.",
                             key, schema.getDefinitions().stream().map(SettingDefinition::getName).toList());

                continue;
            }

            SettingType type = definition instanceof ListSetting<?> list ? list.getElement().getType() : definition.getType();

            // A flag without one of these values would take the next argument for its own.
            if (type == SettingType.BOOLEAN && !value.equals(Boolean.toString(true)) && !value.equals(Boolean.toString(false))) {
                problems.add(ProblemCode.VALUE_TYPE, key, "Expected {0}.", type.getExpectation());

                continue;
            }

            if ((type == SettingType.DIRECTORY || type == SettingType.FILE) && !value.isBlank()) {
                try {
                    value = LocalPathUtils.parse(workingFolder.resolve(value).toAbsolutePath().toString()).toString();
                    places.add(type == SettingType.DIRECTORY ? Permission.ofReadFolder(value) : Permission.ofReadFile(value));
                } catch (IllegalArgumentException exception) {
                    problems.add(ProblemCode.VALUE_TYPE, key, "Expected {0}: {1}", type.getExpectation(), exception.getMessage());

                    continue;
                }
            }

            arguments.add(OPTION_PREFIX + key);
            arguments.add(value);
        }

        if (!problems.isValid()) {
            throw new SettingValuesException(problems.build());
        }

        Map<String, Object> values = SettingArgumentsUtils.parse(schema, arguments);
        List<SettingDefinition<?>> savedSettings = new ArrayList<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            Object value = values.get(definition.getName());

            if (value == null) {
                savedSettings.add(definition);
            } else {
                definition.validate(value, problems);
            }
        }

        if (!problems.isValid()) {
            throw new SettingValuesException(problems.build());
        }

        return new TypedSettings(values, SettingsSchema.of(savedSettings), places);
    }


    private final @NotNull Map<@NotNull String, @NotNull Object> values;
    private final @NotNull SettingsSchema savedSettings;
    private final @NotNull List<@NotNull Permission> places;

    private TypedSettings(@NotNull Map<@NotNull String, @NotNull Object> values, @NotNull SettingsSchema savedSettings,
                          @NotNull List<@NotNull Permission> places) {
        this.values        = values;
        this.savedSettings = savedSettings;
        this.places        = places;
    }

    /**
     * @return the checked values by setting key, in the form of the settings value file
     */
    @NotNull Map<@NotNull String, @NotNull Object> getValues() {
        return this.values;
    }

    /**
     * @return the settings without a typed value, which the run reads from its settings files and saves to them
     */
    @NotNull SettingsSchema getSavedSettings() {
        return this.savedSettings;
    }

    /**
     * @return the permissions to read the folders and files the typed values name
     */
    @NotNull List<@NotNull Permission> getPlaces() {
        return this.places;
    }
}
