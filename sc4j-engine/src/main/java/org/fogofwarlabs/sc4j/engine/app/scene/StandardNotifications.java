package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tells a player of a game screen what happens to its units, from the screen's view after each tick of the screen's session:
 * <ul>
 *     <li>a complete unit that appears, also in the pool slot of a removed one, or changes its type is ready ({@link AppText#NOTICE_READY},
 *     {@link ClientSound#UNIT_READY});</li>
 *     <li>a building whose construction completes is built ({@link AppText#NOTICE_BUILT}, {@link ClientSound#CONSTRUCTION_DONE});</li>
 *     <li>a complete unit that loses points of its hit points and damage layers ({@link CombatView}) is under attack
 *     ({@link AppText#NOTICE_UNDER_ATTACK}, {@link ClientSound#UNDER_ATTACK}), at most once per {@value #ATTACK_INTERVAL_MILLISECONDS}
 *     milliseconds of game time, which also pings the minimap where the unit stands ({@link MinimapPingKind#ALERT}).</li>
 * </ul>
 * Each notification plays the look's sound ({@link ClientLook#play}) and shows its message, with the unit type's shown name, in a console. The
 * units of the first tick the notifications hear are taken in without notifying. Add the notifications to the session's simulation
 * ({@link Simulation#addTickListener}).
 * <p>
 * The notifications are effects of their tick ({@link TickEffects}), keyed by the tick, the unit and the sound: a tick that runs again after a
 * restore notifies nothing twice. After a restore the notifications take in the restored units without notifying and forget the attacks of the
 * ticks that run again. A notification that the run again of its tick lacks stops its sound if at least
 * {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} of it is left; its message and its ping stay.
 */
public final class StandardNotifications implements TickListener {
    /**
     * The game time between two under-attack notifications in milliseconds.
     */
    public static final int ATTACK_INTERVAL_MILLISECONDS = 10_000;

    private static final long MICROSECONDS_PER_MILLISECOND = 1000;

    /**
     * Holds what the last update saw of one unit of the player.
     */
    private static final class UnitState {
        private long reference;
        private @NotNull UnitType type;
        private int health;
        private boolean constructing;

        private int updateCount;

        private UnitState(long reference, @NotNull UnitType type) {
            this.reference    = reference;
            this.type         = type;
            this.health       = 0;
            this.constructing = false;

            this.updateCount = 0;
        }
    }

    /**
     * Shows one notification at the journal's play step: pings the minimap for an attack, plays the look's sound and shows the message.
     */
    private final class Notification implements TickEffect {
        private final @NotNull ClientSound sound;
        private final @NotNull String message;

        private final @Nullable MinimapPingKind ping;
        private final int pingX;
        private final int pingY;

        private @Nullable SoundPlayback playback;

        private Notification(@NotNull ClientSound sound, @NotNull String message, @Nullable MinimapPingKind ping, int pingX, int pingY) {
            this.sound   = sound;
            this.message = message;

            this.ping  = ping;
            this.pingX = pingX;
            this.pingY = pingY;

            this.playback = null;
        }

        /**
         * Plays the effect.
         * <p>
         * Pings the minimap if the notification has a ping and the screen a minimap, plays the sound and shows the message.
         */
        @Override
        public void play() {
            StandardNotifications notifications = StandardNotifications.this;
            MinimapDisplay minimap = notifications.screen.getHud().getMinimapDisplay();

            if (this.ping != null && minimap != null) {
                minimap.addPing(this.pingX, this.pingY, this.ping);
            }

            this.playback = notifications.standard.getLook().play(this.sound);
            notifications.console.addLine(this.message);
        }

        /**
         * Cancels the effect after a rollback removed it from its tick, such as a sound that still plays.
         * <p>
         * Stops the sound if at least {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} of it is left; the message and the ping
         * stay.
         */
        @Override
        public void cancel() {
            SoundPlayback started = this.playback;

            if (started != null && started.getRemainingNanos() >= SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS) {
                started.stop();
            }
        }
    }

    /**
     * Returns the health of a unit: the whole points of its hit points and its damage layers, {@code 0} without combat facet.
     */
    private static int getHealth(@Nullable CombatView combat) {
        if (combat == null) {
            return 0;
        }

        int health = combat.getHitPoints();

        for (int layer = 0; layer < combat.getDamageLayerCount(); layer++) {
            health += combat.getDamageLayerPoints(layer);
        }

        return health;
    }


    private final @NotNull StandardClient standard;
    private final @NotNull GameScreen screen;
    private final @NotNull Console console;

    private final @NotNull Player player;
    private final @NotNull GameView view;
    private final @NotNull EntityPool<Unit> pool;
    private final @NotNull TickEffects journal;
    private final int attackIntervalTicks;

    private final @NotNull Map<@NotNull Unit, @NotNull UnitState> units;
    private final @NotNull List<@NotNull Integer> attackTicks;

    private int updateCount;
    private boolean started;

    /**
     * Creates a {@link StandardNotifications} instance of a player of a screen's game; the first tick it hears only takes in the player's units.
     *
     * @param standard the shared services of the default scenes, with the look that plays the sounds and the names of the content
     * @param screen   the screen whose view the notifications read and whose minimap they ping
     * @param console  the console that shows the messages
     * @param player   the player whose units the notifications tell of
     */
    public StandardNotifications(@NotNull StandardClient standard, @NotNull GameScreen screen, @NotNull Console console, @NotNull Player player) {
        Game game = screen.getSession().getGame();

        this.standard = standard;
        this.screen   = screen;
        this.console  = console;

        this.player              = player;
        this.view                = screen.getView();
        this.pool                = game.getPool(Unit.KIND);
        this.journal             = screen.getSession().getSimulation().getEffects();
        this.attackIntervalTicks = (int) game.getDefinition().getTickRate().toTicks(ATTACK_INTERVAL_MILLISECONDS * MICROSECONDS_PER_MILLISECOND);

        this.units       = new IdentityHashMap<>();
        this.attackTicks = new ArrayList<>();

        this.updateCount = 0;
        this.started     = false;
    }


    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Compares the player's units with the previous tick and notifies what changed.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.update(tick, true);
    }

    /**
     * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
     * <p>
     * Forgets the attacks notified from the tick on and takes in the units of the restored game without notifying.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     */
    @Override
    public void onRestore(@NotNull Game game, int tick) {
        List<Integer> attacks = this.attackTicks;

        while (!attacks.isEmpty() && attacks.getLast() >= tick) {
            attacks.removeLast();
        }

        this.update(tick, false);
    }

    private void update(int tick, boolean notifying) {
        GameView shown = this.view;
        AppTexts texts = this.standard.getTexts();
        int update = ++this.updateCount;
        UnitView attacked = null;

        for (Unit unit : shown.getUnits()) {
            UnitView unitView = shown.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() != this.player || type == null) {
                continue;
            }

            long reference = this.pool.encodeRef(unit);
            int health = getHealth(unitView.find(UnitFacets.COMBAT));
            boolean complete = unitView.find(UnitFacets.CONSTRUCTION) == null;
            UnitState state = this.units.get(unit);
            boolean appeared = state == null || state.reference != reference || state.type != type;
            boolean built = !appeared && complete && state.constructing;
            boolean damaged = !appeared && complete && health < state.health;

            if (state == null) {
                state = new UnitState(reference, type);

                this.units.put(unit, state);
            }

            state.reference    = reference;
            state.type         = type;
            state.health       = health;
            state.constructing = !complete;
            state.updateCount  = update;

            if (!notifying) {
                continue;
            }

            if (appeared && complete && this.started) {
                this.submit(tick, unit, ClientSound.UNIT_READY, texts.format(AppText.NOTICE_READY, this.getName(type)), null);
            } else if (built) {
                this.submit(tick, unit, ClientSound.CONSTRUCTION_DONE, texts.format(AppText.NOTICE_BUILT, this.getName(type)), null);
            }

            if (attacked == null && damaged) {
                attacked = unitView;
            }
        }

        this.units.values().removeIf(state -> state.updateCount != update);

        this.started = true;

        if (attacked == null || !this.isAttackDue(tick)) {
            return;
        }

        this.submit(tick, attacked.getUnit(), ClientSound.UNDER_ATTACK, texts.get(AppText.NOTICE_UNDER_ATTACK), attacked);
        this.addAttack(tick);
    }

    private @NotNull String getName(@NotNull UnitType type) {
        return this.standard.getLook().getNames().getName(type);
    }

    private boolean isAttackDue(int tick) {
        List<Integer> attacks = this.attackTicks;

        return attacks.isEmpty() || tick - attacks.getLast() >= this.attackIntervalTicks;
    }

    /**
     * Keeps the tick of a notified attack, and of the earlier attacks only the last one before the first unconfirmed tick, which a restore may
     * still need.
     */
    private void addAttack(int tick) {
        List<Integer> attacks = this.attackTicks;
        int confirmedTicks = this.journal.getConfirmedTicks();
        int kept = 0;

        attacks.add(tick);

        for (int index = 0; index < attacks.size(); index++) {
            if (attacks.get(index) < confirmedTicks) {
                kept = index;
            }
        }

        attacks.subList(0, kept).clear();
    }

    private void submit(int tick, @NotNull Unit unit, @NotNull ClientSound sound, @NotNull String message, @Nullable UnitView pinged) {
        Notification notification = pinged != null ? new Notification(sound, message, MinimapPingKind.ALERT, pinged.getX(), pinged.getY())
                                                   : new Notification(sound, message, null, 0, 0);

        this.journal.submit(tick, unit, sound, notification);
    }
}
