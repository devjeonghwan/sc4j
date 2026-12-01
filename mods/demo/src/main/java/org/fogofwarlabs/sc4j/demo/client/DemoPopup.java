package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Shows one dialog of the demo's pack as a popup over the current screen: a modal layer on the client's layer stack, centred over the screen, which
 * the theme dims ({@link DemoSkin#MODAL_BACKDROP_COLOR}) and which keeps updating under it; the popup takes every input while it is open and needs
 * its dialog's size with a margin, so the client draws a smaller window at a lower scale instead of cutting the dialog. Its owner fills its widgets
 * after it opened and acts on its activated widgets ({@link Listener}); the popup closes itself on {@link #close()}. The {@value #PROMPT} dialog asks
 * one question: a title ({@link #TITLE_ID}), a line of text ({@link #TEXT_ID}), an input ({@link #INPUT_ID}, hidden when the question needs none) and
 * OK ({@link #OK_ID}) and Cancel ({@link #CANCEL_ID}); the {@value #QUESTION} dialog asks one question without input in the same controls, a row
 * lower.
 */
public final class DemoPopup extends UiLayer {
    /**
     * The pack id of the dialog of one question.
     */
    public static final @NotNull String PROMPT = "prompt";
    /**
     * The pack id of the dialog of one question without input.
     */
    public static final @NotNull String QUESTION = "question";
    /**
     * The id of the prompt's title.
     */
    public static final int TITLE_ID = 2;
    /**
     * The id of the prompt's line of text.
     */
    public static final int TEXT_ID = 3;
    /**
     * The id of the prompt's input; the question has none.
     */
    public static final int INPUT_ID = 10;
    /**
     * The id of the OK button of every popup dialog (prompt, question, options), the dialog's default control.
     */
    public static final int OK_ID = 20;
    /**
     * The id of the Cancel button of every popup dialog (prompt, question, options), which Escape activates.
     */
    public static final int CANCEL_ID = 21;

    /**
     * The logical margin the client keeps around the popup's dialog on each side.
     */
    private static final int DIALOG_MARGIN = 16;

    /**
     * Receives the activated controls of a popup.
     */
    public interface Listener {
        /**
         * Called when a control of the popup is activated.
         *
         * @param popup the popup
         * @param id    the id of the activated control
         */
        void onActivated(@NotNull DemoPopup popup, int id);
    }

    /**
     * Opens a popup over the client's current scene and plays the open sound.
     *
     * @param demo     the demo's shared services
     * @param dialogId the pack id of the popup's dialog
     * @param listener the receiver of its activated controls
     * @return the open popup
     * @throws IOException if the dialog cannot be read
     */
    public static @NotNull DemoPopup open(@NotNull DemoClient demo, @NotNull String dialogId, @NotNull Listener listener) throws IOException {
        DemoPopup popup = new DemoPopup(demo, dialogId, listener);

        demo.fillDialog(popup, dialogId, (layer, widget) -> listener.onActivated(popup, widget.getId()));
        demo.getClient().getLayers().push(popup);
        demo.getSounds().play(DemoSounds.OPEN);

        return popup;
    }

    /**
     * Opens the prompt over the client's current scene: one question with its title and line, with an input, or the question dialog
     * without one.
     *
     * @param demo     the demo's shared services
     * @param title    the title
     * @param text     the line of text
     * @param input    {@code true} to ask for a text, which the input starts empty and focused for, {@code false} for OK and Cancel alone
     * @param listener the receiver of OK and Cancel
     * @return the open prompt
     * @throws IOException if the dialog cannot be read
     */
    public static @NotNull DemoPopup openPrompt(@NotNull DemoClient demo, @NotNull String title, @NotNull String text, boolean input,
                                                @NotNull Listener listener) throws IOException {
        DemoPopup popup = open(demo, input ? PROMPT : QUESTION, listener);

        popup.requireWidget(TITLE_ID).setText(title);
        popup.requireWidget(TEXT_ID).setText(text);

        if (input) {
            popup.setFocused(popup.requireWidget(INPUT_ID));
        }

        return popup;
    }


    private final @NotNull DemoClient demo;
    private final @NotNull String dialogId;

    private boolean closed;

    private DemoPopup(@NotNull DemoClient demo, @NotNull String dialogId, @NotNull Listener listener) {
        super(dialogId, demo.getTheme(), (layer, widget) -> listener.onActivated((DemoPopup) layer, widget.getId()), true);

        this.demo     = demo;
        this.dialogId = dialogId;

        this.closed = false;

        this.setPlacement(Placement.CENTERED);
        this.setMargin(DIALOG_MARGIN);
    }

    /**
     * @return the pack id of the popup's dialog
     */
    public @NotNull String getDialogId() {
        return this.dialogId;
    }

    /**
     * @return the popup's layer: the popup itself
     */
    public @NotNull UiLayer requireLayer() {
        return this;
    }

    /**
     * Returns a widget of the popup.
     *
     * @param id the widget id
     * @return the widget
     * @throws IllegalStateException if the popup's dialog has no such widget
     */
    public @NotNull Widget requireWidget(int id) {
        Widget widget = this.findWidget(id);

        if (widget == null) {
            throw Exceptions.newIllegalStateException("The {0} dialog has no widget {1}.", this.dialogId, id);
        }

        return widget;
    }

    /**
     * @return {@code true} if the popup is open, {@code false} once it closed
     */
    public boolean isOpen() {
        return !this.closed;
    }


    /**
     * Closes the popup: takes its layer off the client's layer stack the first time; later calls do nothing.
     */
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.demo.getClient().getLayers().remove(this);
    }
}
