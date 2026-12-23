package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tells a game screen's {@link HudListener}s of HUD presses, refused actions, selections and production waits, the engine default
 * {@link ScreenNotices}.
 * <p>
 * The listeners are called in the order they were added; a listener added or removed while they are called takes part from the next notice on.
 * Each update tells at most one producer of the local player that started waiting. Message lines come from {@link HudTexts}.
 */
public class StandardScreenNotices implements ScreenNotices {
    private final @NotNull GameView view;
    private final @NotNull HudTexts texts;
    private final @NotNull ContentNames names;

    private final @NotNull List<@NotNull HudListener> listeners;

    private boolean pressedInEvent;
    private boolean refusedInEvent;

    private @Nullable Unit waitingProducer;
    private @NotNull ActionVerdict waitingVerdict;

    /**
     * Creates a {@link StandardScreenNotices} instance without listeners.
     *
     * @param view  the game view
     * @param texts the engine texts of the messages
     * @param names the shown names of the content
     */
    public StandardScreenNotices(@NotNull GameView view, @NotNull HudTexts texts, @NotNull ContentNames names) {
        this.view  = view;
        this.texts = texts;
        this.names = names;

        this.listeners = new CopyOnWriteArrayList<>();

        this.pressedInEvent = false;
        this.refusedInEvent = false;

        this.waitingProducer = null;
        this.waitingVerdict  = ActionVerdict.ALLOWED;
    }

    /**
     * Adds a listener of the HUD's button presses, selections, refused actions and waiting producers, called after the listeners added before it.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull HudListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the HUD's button presses, selections, refused actions and waiting producers.
     *
     * @param listener the listener
     * @return {@code true} if the notices held the listener, {@code false} otherwise
     */
    @Override
    public boolean removeListener(@NotNull HudListener listener) {
        return this.listeners.remove(listener);
    }


    /**
     * Begins an input event.
     */
    @Override
    public void beginEvent() {
        this.pressedInEvent = false;
        this.refusedInEvent = false;
    }

    /**
     * Notes that the current input event pressed a HUD button.
     */
    @Override
    public void notePress() {
        this.pressedInEvent = true;
    }

    /**
     * Ends an input event and tells the listeners of its HUD button press unless an action was refused in the event.
     */
    @Override
    public void endEvent() {
        if (this.pressedInEvent) {
            this.reportPress();
        }

        this.pressedInEvent = false;
    }

    /**
     * Tells the listeners of a HUD button press at once unless an action was refused in the current event.
     */
    @Override
    public void reportPress() {
        if (this.refusedInEvent) {
            return;
        }

        for (HudListener listener : this.listeners) {
            listener.onButtonPressed();
        }
    }

    /**
     * Tells the listeners of a refused action with the refusal as a message line.
     *
     * @param refusal the refused verdict
     */
    @Override
    public void reportRefusal(@NotNull ActionVerdict refusal) {
        this.refusedInEvent = true;

        if (this.listeners.isEmpty()) {
            return;
        }

        String message = this.describe(refusal);

        for (HudListener listener : this.listeners) {
            listener.onCommandRefused(refusal, message);
        }
    }

    /**
     * Tells the listeners that the player's input selected units.
     *
     * @param units the selected units in selection order
     */
    @Override
    public void reportSelection(@NotNull List<@NotNull Unit> units) {
        for (HudListener listener : this.listeners) {
            listener.onUnitsSelected(units);
        }
    }

    /**
     * Called once for each producer whose front entry started to wait, at the journal's play step, while the producer still holds its
     * pool slot.
     * <p>
     * Keeps the first producer of the local player that started waiting since the last update and ignores the others.
     *
     * @param producer the producer
     * @param verdict  the verdict the entry waits on, such as the capacity its owner lacks
     */
    @Override
    public void onWaitStarted(@NotNull Unit producer, @NotNull ActionVerdict verdict) {
        Player player = this.view.getLocalPlayer();

        if (player == null || this.waitingProducer != null || this.view.getUnitView(producer).getOwner() != player) {
            return;
        }

        this.waitingProducer = producer;
        this.waitingVerdict  = verdict;
    }

    /**
     * Tells the listeners of the production waits since the last update.
     * <p>
     * Tells the first producer of the local player that started waiting since the last update.
     */
    @Override
    public void update() {
        Unit started = this.waitingProducer;
        ActionVerdict startedVerdict = this.waitingVerdict;

        this.waitingProducer = null;
        this.waitingVerdict  = ActionVerdict.ALLOWED;

        if (started == null || this.listeners.isEmpty()) {
            return;
        }

        String message = this.describe(startedVerdict);

        for (HudListener listener : this.listeners) {
            listener.onProductionWaiting(started, startedVerdict, message);
        }
    }

    private @NotNull String describe(@NotNull ActionVerdict verdict) {
        return this.texts.format(HudText.MESSAGE, this.texts.describe(verdict, this.names));
    }
}
