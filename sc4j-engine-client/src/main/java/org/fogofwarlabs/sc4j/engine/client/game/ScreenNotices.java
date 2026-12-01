package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.HudStyles;
import org.fogofwarlabs.sc4j.engine.client.hud.HudText;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ProductionView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tells a game screen's {@link HudListener} what the player does and what holds the player back: a press that runs a HUD button (unless its
 * action was refused in the same input event), units the player's input selected, a refused action with its message line, and each producer of
 * the local player whose front entry starts waiting ({@link ProductionView#getWaitingVerdict}), once per wait. Message lines are the engine texts
 * of the HUD theme's locale ({@link HudText#describe}, {@link HudText#MESSAGE}).
 */
public final class ScreenNotices {
    private final @NotNull GameView view;
    private final @NotNull HudLayer hud;
    private final @NotNull ContentNames names;

    private @Nullable HudListener listener;
    private boolean pressedInEvent;
    private boolean refusedInEvent;

    private @NotNull List<@NotNull Unit> waitingProducers;
    private @NotNull List<@NotNull Unit> nextWaitingProducers;

    /**
     * Creates a {@link ScreenNotices} instance without listener.
     *
     * @param view  the game view
     * @param hud   the HUD layer, whose theme gives the locale of the messages
     * @param names the shown names of the content
     */
    public ScreenNotices(@NotNull GameView view, @NotNull HudLayer hud, @NotNull ContentNames names) {
        this.view  = view;
        this.hud   = hud;
        this.names = names;

        this.listener       = null;
        this.pressedInEvent = false;
        this.refusedInEvent = false;

        this.waitingProducers     = new ArrayList<>();
        this.nextWaitingProducers = new ArrayList<>();
    }

    /**
     * @return the listener of the HUD's button presses and refused actions, or {@code null} for none
     */
    public @Nullable HudListener getListener() {
        return this.listener;
    }

    /**
     * Sets the listener of the HUD's button presses and refused actions, for example the game's sounds and messages.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setListener(@Nullable HudListener listener) {
        this.listener = listener;
    }


    /**
     * Begins an input event: the event's HUD button press ({@link #notePress}) is told at its end ({@link #endEvent}) unless a refusal is reported
     * meanwhile.
     */
    public void beginEvent() {
        this.pressedInEvent = false;
        this.refusedInEvent = false;
    }

    /**
     * Notes that the current input event pressed a HUD button, told at the event's end.
     */
    public void notePress() {
        this.pressedInEvent = true;
    }

    /**
     * Ends an input event: tells the listener of the event's HUD button press, unless the button's action was refused.
     */
    public void endEvent() {
        if (this.pressedInEvent) {
            this.reportPress();
        }

        this.pressedInEvent = false;
    }

    /**
     * Tells the listener that a press on a HUD button ran it, unless an action was refused in the current event; a press outside the screen's
     * input route (for example on the waiting dialog) is told at once.
     */
    public void reportPress() {
        HudListener current = this.listener;

        if (current != null && !this.refusedInEvent) {
            current.onButtonPressed();
        }
    }

    /**
     * Tells the listener of an action the game's rules refused, with the refusal as a message line.
     *
     * @param refusal the refused verdict
     */
    public void reportRefusal(@NotNull ActionVerdict refusal) {
        HudListener current = this.listener;

        this.refusedInEvent = true;

        if (current != null) {
            current.onCommandRefused(refusal, this.describe(refusal));
        }
    }

    /**
     * Tells the listener that the player's input selected units.
     *
     * @param units the selected units in selection order
     */
    public void reportSelection(@NotNull List<@NotNull Unit> units) {
        HudListener current = this.listener;

        if (current != null) {
            current.onUnitsSelected(units);
        }
    }

    /**
     * Finds the local player's producers whose front entry waits and tells the listener of the first one that started waiting since the last
     * update; the others that started meanwhile count as told.
     */
    public void update() {
        Player player = this.view.getLocalPlayer();
        List<Unit> waiting = this.nextWaitingProducers;
        Unit started = null;
        ActionVerdict startedVerdict = ActionVerdict.ALLOWED;

        waiting.clear();

        if (player != null) {
            List<Unit> units = this.view.getUnits();

            for (int index = 0; index < units.size(); index++) {
                Unit unit = units.get(index);
                UnitView unitView = this.view.getUnitView(unit);
                ProductionView production = unitView.getOwner() == player ? unitView.find(UnitFacets.PRODUCTION) : null;
                ActionVerdict verdict = production != null ? production.getWaitingVerdict() : ActionVerdict.ALLOWED;

                if (verdict.isAllowed()) {
                    continue;
                }

                waiting.add(unit);

                if (started == null && !this.waitingProducers.contains(unit)) {
                    started        = unit;
                    startedVerdict = verdict;
                }
            }
        }

        this.nextWaitingProducers = this.waitingProducers;
        this.waitingProducers     = waiting;

        HudListener current = this.listener;

        if (started != null && current != null) {
            current.onProductionWaiting(started, startedVerdict, this.describe(startedVerdict));
        }
    }

    private @NotNull String describe(@NotNull ActionVerdict refusal) {
        Locale locale = this.hud.getTheme().get(HudStyles.LOCALE);

        return HudText.MESSAGE.format(locale, HudText.describe(refusal, locale, this.names));
    }
}
