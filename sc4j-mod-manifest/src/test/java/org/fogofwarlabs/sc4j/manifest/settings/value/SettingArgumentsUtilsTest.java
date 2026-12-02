package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests the command line form of a schema's values: typed options, flags, repeated list options, the arguments written back, and the refused
 * arguments.
 */
final class SettingArgumentsUtilsTest {
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Option"));
    private static final @NotNull IntegerSetting FRAMES = new IntegerSetting("frames", LABEL, null, false, null, null, 1, null);
    private static final @NotNull DecimalSetting ZOOM = new DecimalSetting("zoom", LABEL, null, false, null, null, 0.5, 4.0);
    private static final @NotNull BooleanSetting HIDDEN = new BooleanSetting("hidden", LABEL, null, false, false, null);
    private static final @NotNull BooleanSetting SOUND = new BooleanSetting("sound", LABEL, null, false, true, null);
    private static final @NotNull ListSetting<Integer> SEEKS = new ListSetting<>("seek", LABEL, null, false, List.of(), null,
                                                                                 new IntegerSetting("frame", LABEL, null, false, null, null, 0, null),
                                                                                 0, 4);
    private static final @NotNull StringSetting MAP = new StringSetting("map", LABEL, null, false, null, null, null);
    private static final @NotNull KeyBindingSetting KEYS = new KeyBindingSetting("keys", LABEL, null, false, null, null, List.of("save"), false);
    private static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(FRAMES, ZOOM, HIDDEN, SOUND, SEEKS, MAP, KEYS));

    @Test
    void parse_should_read_typed_options_flags_and_repeated_list_options_and_to_arguments_should_write_them_back() throws SettingValuesException {
        List<String> arguments = List.of("--frames", "300", "--hidden", "--sound", "false", "--seek", "10", "--seek", "20", "--zoom", "1.5",
                                         "--map", "--Ford");
        SettingValues values = SettingValues.resolve(SCHEMA, SettingArgumentsUtils.parse(SCHEMA, arguments));

        Assertions.assertEquals(300, values.get(FRAMES.getKey()));
        Assertions.assertTrue(values.get(HIDDEN.getKey()));
        Assertions.assertFalse(values.get(SOUND.getKey()));
        Assertions.assertEquals(List.of(10, 20), values.get(SEEKS.getKey()));
        Assertions.assertEquals(1.5, values.get(ZOOM.getKey()));
        Assertions.assertEquals("--Ford", values.get(MAP.getKey()), "a value may start like an option");

        List<String> written = SettingArgumentsUtils.toArguments(SCHEMA, values.toSavedValues());

        Assertions.assertEquals(List.of("--frames", "300", "--zoom", "1.5", "--hidden", "--sound", "false", "--seek", "10", "--seek", "20", "--map",
                                        "--Ford"), written);
        Assertions.assertEquals(values.toSavedValues(), SettingValues.resolve(SCHEMA, SettingArgumentsUtils.parse(SCHEMA, written)).toSavedValues());
    }

    @Test
    void parse_should_refuse_unknown_options_missing_values_repeats_and_options_without_command_line_form() throws SettingValuesException {
        List<String> arguments = List.of("replay.rep", "--speed", "2", "--frames", "1", "--frames", "2", "--keys", "save=S", "--map");
        SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class, () -> SettingArgumentsUtils.parse(SCHEMA, arguments));
        Map<String, Object> notNumber = SettingArgumentsUtils.parse(SCHEMA, List.of("--frames", "many"));

        Assertions.assertEquals(List.of("arguments", "arguments", "arguments", "frames", "keys", "arguments", "map"),
                                exception.getResult().getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(exception.getResult().getProblems().stream().allMatch(problem -> problem.getCode() == ProblemCode.VALUES_SYNTAX));
        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(SCHEMA, notNumber), "the type check refuses the text");
        Assertions.assertThrows(IllegalArgumentException.class, () -> SettingArgumentsUtils.toArguments(SCHEMA, Map.of("keys", Map.of("save", "S"))));
    }
}
