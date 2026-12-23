package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ScrollSpeedBinding;
import org.fogofwarlabs.sc4j.engine.app.form.ChoiceFieldView;
import org.fogofwarlabs.sc4j.engine.app.form.FieldView;
import org.fogofwarlabs.sc4j.engine.app.form.FieldViewRegistry;
import org.fogofwarlabs.sc4j.engine.app.form.SettingsFormPanel;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.ScrollPane;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the options of the run as a popup built in code: a {@link SettingsFormPanel} of the mod's in-game options ({@link ModRun#getOptions()})
 * in schema order, then one of the engine settings ({@link EngineSettings}) the mod's manifest names ({@link ModManifest#getShownEngineSettings()},
 * the ones the launcher's form shows) in listed order; a form without fields shows no panel. The sound volume, the music volume, the interface
 * size, the display mode, the vertical sync, the frame limit of games, the game speed a local game starts at and the camera's scroll speed show
 * as lists of choices; every other setting shows the view of its type ({@link FieldViewRegistry#createStandard()}). Each row shows its setting's
 * label, and the widget of each row is named by its setting's key. More than ten rows scroll ({@link ScrollPane}); the last row of each panel
 * shows the first problem of an entered value. The panels draw the theme's {@link #FORM_STYLE}.
 * <p>
 * OK applies the forms ({@link SettingsForm#applyTo}) and saves the run's settings and options, unless a value is not valid; Cancel leaves them
 * as they were. A value the lists do not offer shows no selection and stays.
 * <p>
 * The client takes the applied engine values at once: the volumes, the display mode and the vertical sync ({@link ClientDisplay}), the frame
 * limit and the interface size from the next frame, the scroll speed in an open game screen ({@link ScrollSpeedBinding}) and the game speed in
 * the next local game ({@link StandardGameScene}).
 */
public final class StandardOptionsPopup {
    /**
     * The volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The interface sizes in percent of the operating system's scale the options offer.
     */
    public static final @NotNull List<@NotNull Integer> INTERFACE_SIZES = List.of(100, 125, 150, 175, 200);
    /**
     * The frame limits of games in frames per second the options offer, {@code 0} for no limit beyond the vertical sync.
     */
    public static final @NotNull List<@NotNull Integer> FRAME_LIMITS = List.of(0, 30, 60, 120, 144, 240);
    /**
     * The scroll speeds in percent of the engine's default the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SCROLL_SPEEDS = List.of(50, 75, 100, 150, 200);

    /**
     * The box of the popup's forms, none by default.
     */
    public static final @NotNull StyleKey<BoxStyle> FORM_STYLE = StyleKey.of("options-form", (canvas, x, y, width, height) -> {
    });

    /**
     * The id of the OK button.
     */
    public static final int OK_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the Cancel button.
     */
    public static final int CANCEL_ID = OK_ID + 1;

    private static final @NotNull Logger LOGGER = Logger.of(StandardOptionsPopup.class);

    private static final @NotNull String NAME = "options";
    private static final int VISIBLE_ROW_COUNT = 10;

    private static final @NotNull Runnable NO_REACTION = () -> {
    };

    /**
     * Opens the options over the client's current scene.
     *
     * @param standard the shared services of the default scenes
     * @return the open popup's layer
     */
    public static @NotNull UiLayer open(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();
        Theme theme = standard.getLook().getTheme();
        ModRun run = standard.getClient().getRun();
        List<SettingKey<?>> shownSettings = new ArrayList<>();

        for (SettingDefinition<?> definition : run.getContext().getManifest().getShownEngineSettings().getDefinitions()) {
            shownSettings.add(definition.getKey());
        }

        FieldViewRegistry registry = createFieldViews(texts);
        String language = texts.getLocale().getLanguage();
        float rowHeight = theme.getSize(MenuLayerBuilder.ROW_HEIGHT);
        float rowGap = theme.getSize(MenuLayerBuilder.ROW_GAP);
        float labelWidth = theme.getSize(MenuLayerBuilder.LABEL_WIDTH);
        List<SettingValues> shownValues = List.of(run.getOptions(), run.getContext().getSettings());
        List<SettingsForm> forms = List.of(SettingsForm.create(run.getOptions()), SettingsForm.create(run.getContext().getSettings(), shownSettings));
        List<SettingsFormPanel> panels = new ArrayList<>();
        List<SettingValues> panelValues = new ArrayList<>();
        ScrollPane rows = new ScrollPane();
        int rowCount = 0;

        for (int index = 0; index < forms.size(); index++) {
            SettingsForm form = forms.get(index);

            if (form.getFields().isEmpty()) {
                continue;
            }

            SettingsFormPanel panel = new SettingsFormPanel(form, registry, language, rowHeight, labelWidth, NO_REACTION);

            for (FieldView view : panel.getViews()) {
                view.getWidget().setName(view.getField().getDefinition().getName());
            }

            panel.setStyleKey(FORM_STYLE);
            panels.add(panel);
            panelValues.add(shownValues.get(index));
            rows.getContent().add(panel);
            rowCount += panel.getRowCount();
        }

        MenuLayerBuilder builder = new MenuLayerBuilder(NAME, theme, true, texts.get(AppText.OPTIONS_TITLE));

        rows.getContent().setLayout(content -> arrangePanels(content, panels));
        // The last row leaves out the gap below it, as the dialog's other rows do.
        rows.setContentHeight(rowCount * rowHeight - rowGap);
        rows.setStep((int) rowHeight);

        if (rowCount > 0) {
            builder.addWidget(rows, Math.min(rowCount, VISIBLE_ROW_COUNT));
        }

        builder.addButton(texts.get(AppText.OK));
        builder.addButton(texts.get(AppText.CANCEL));

        UiLayer popup = builder.build();
        LayerController controller = popup.getController();

        controller.bind(OK_ID).onActivated(button -> {
            if (apply(panels, panelValues, run)) {
                standard.closePopup(popup);
            }
        });
        controller.bind(CANCEL_ID).onActivated(button -> standard.closePopup(popup));

        standard.openPopup(popup);

        return popup;
    }

    /**
     * Creates the views of the fields: the lists of choices of the engine settings the options name, the view of each setting type otherwise.
     */
    private static @NotNull FieldViewRegistry createFieldViews(@NotNull AppTexts texts) {
        FieldViewRegistry registry = FieldViewRegistry.createStandard();
        List<String> volumes = describePercents(VOLUMES, texts);
        List<String> displayModes = EngineSettings.WINDOW_MODE_OPTIONS.stream().map(option -> describeDisplayMode(option, texts)).toList();
        List<String> vsyncModes = EngineSettings.VSYNC_OPTIONS.stream().map(option -> describeVsync(option, texts)).toList();
        List<String> frameLimits = FRAME_LIMITS.stream().map(limit -> describeFrameLimit(limit, texts)).toList();
        List<String> gameSpeeds = SimulationPacer.DEFAULT_SPEED_STEPS.stream().map(speed -> texts.format(AppText.STATUS_SPEED, speed)).toList();

        registerChoices(registry, EngineSettings.SOUND_VOLUME, VOLUMES, volumes);
        registerChoices(registry, EngineSettings.MUSIC_VOLUME, VOLUMES, volumes);
        registerChoices(registry, EngineSettings.UI_SCALE, INTERFACE_SIZES, describePercents(INTERFACE_SIZES, texts));
        registerChoices(registry, EngineSettings.WINDOW_MODE, EngineSettings.WINDOW_MODE_OPTIONS, displayModes);
        registerChoices(registry, EngineSettings.VSYNC, EngineSettings.VSYNC_OPTIONS, vsyncModes);
        registerChoices(registry, EngineSettings.GAME_FRAME_LIMIT, FRAME_LIMITS, frameLimits);
        registerChoices(registry, EngineSettings.GAME_SPEED, SimulationPacer.DEFAULT_SPEED_STEPS, gameSpeeds);
        registerChoices(registry, EngineSettings.SCROLL_SPEED, SCROLL_SPEEDS, describePercents(SCROLL_SPEEDS, texts));

        return registry;
    }

    private static <T> void registerChoices(@NotNull FieldViewRegistry registry, @NotNull SettingKey<T> key, @NotNull List<? extends T> values,
                                            @NotNull List<@NotNull String> names) {
        registry.register(key, (field, onChange) -> ChoiceFieldView.ofValues(field, new ComboBox(), values, names, onChange));
    }

    private static @NotNull List<@NotNull String> describePercents(@NotNull List<@NotNull Integer> percents, @NotNull AppTexts texts) {
        return percents.stream()
                       .map(percent -> percent == 0 ? texts.get(AppText.OPTIONS_OFF) : texts.format(AppText.OPTIONS_PERCENT, percent))
                       .toList();
    }

    private static @NotNull String describeDisplayMode(@NotNull String option, @NotNull AppTexts texts) {
        return texts.get(switch (ClientDisplay.toDisplayMode(option)) {
            case WINDOWED -> AppText.OPTIONS_WINDOWED;
            case BORDERLESS -> AppText.OPTIONS_BORDERLESS;
            case FULLSCREEN -> AppText.OPTIONS_FULLSCREEN;
        });
    }

    private static @NotNull String describeVsync(@NotNull String option, @NotNull AppTexts texts) {
        return texts.get(switch (ClientDisplay.toVsyncMode(option)) {
            case OFF -> AppText.OPTIONS_OFF;
            case ON -> AppText.OPTIONS_ON;
            case ADAPTIVE -> AppText.OPTIONS_ADAPTIVE;
        });
    }

    private static @NotNull String describeFrameLimit(int limit, @NotNull AppTexts texts) {
        return limit == 0 ? texts.get(AppText.OPTIONS_NO_LIMIT) : Integer.toString(limit);
    }

    /**
     * Lays out the panels of the forms one under the other, each as wide as the content and as high as its rows.
     */
    private static void arrangePanels(@NotNull Container content, @NotNull List<@NotNull SettingsFormPanel> panels) {
        float top = 0;

        for (SettingsFormPanel panel : panels) {
            panel.setBounds(0, top, content.getWidth(), panel.getPreferredHeight());
            top += panel.getPreferredHeight();
        }
    }

    /**
     * Applies the shown values of the panels to the run's options and settings and saves them; a value that is not valid shows its problem
     * instead.
     *
     * @return {@code true} if the values were applied, {@code false} if a value is not valid
     */
    private static boolean apply(@NotNull List<@NotNull SettingsFormPanel> panels, @NotNull List<@NotNull SettingValues> panelValues,
                                 @NotNull ModRun run) {
        boolean valid = true;

        for (SettingsFormPanel panel : panels) {
            panel.readValues();

            if (!panel.getProblemText().isEmpty()) {
                valid = false;
            }
        }

        if (!valid) {
            return false;
        }

        for (int index = 0; index < panels.size(); index++) {
            panels.get(index).getForm().applyTo(panelValues.get(index));
        }

        try {
            run.saveSettings();
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS NOT STORED: {0}", exception.getMessage());
        }

        return true;
    }

    private StandardOptionsPopup() {
    }
}
