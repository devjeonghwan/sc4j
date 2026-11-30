package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.FrameEffects;
import org.fogofwarlabs.sc4j.engine.rollback.FrameListener;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Tells the person what happens to their units, from the game view after each game loop: a unit that appears complete is ready, a building
 * whose construction completes is done, and a unit that loses hit points is under attack (at most once per {@value #ATTACK_INTERVAL} game
 * loops), which also pings the minimap where the unit stands. Each notification plays its pack sound and shows a message.
 * <p>
 * The notifications are effects of their game loop ({@link FrameEffects}), keyed by the loop, the unit and the kind: a loop that a rollback
 * session runs again notifies nothing twice. After a restore the notifications take in the restored units without notifying.
 */
public final class DemoNotifications implements FrameListener {
    /**
     * The game loops between two under-attack notifications.
     */
    public static final int ATTACK_INTERVAL = 240;
    /**
     * The colour of the minimap ping of an attack, packed {@code 0xRRGGBBAA}.
     */
    public static final int ATTACK_PING_COLOR = 0xFF3020FF;

    private static final int NO_ATTACK = -ATTACK_INTERVAL;

    private final @NotNull DemoClient demo;
    private final @NotNull DemoGameScreen screen;
    private final @NotNull Player player;
    private final @NotNull GameView view;
    private final @NotNull FrameEffects effects;

    private final @NotNull Map<@NotNull Unit, @NotNull UnitType> types;
    private final @NotNull Map<@NotNull Unit, @NotNull Integer> hitPoints;
    private final @NotNull Set<@NotNull Unit> constructing;
    private final @NotNull Set<@NotNull Unit> seen;
    private boolean started;
    private int lastAttackFrame;
    private int previousAttackFrame;

    /**
     * Creates a {@link DemoNotifications} instance; the first loop only takes in the units of the start.
     *
     * @param demo    the demo's shared services
     * @param screen  the screen that shows the messages
     * @param player  the person's player
     * @param view    the view of the game
     * @param effects the journal the notifications play through
     */
    public DemoNotifications(@NotNull DemoClient demo, @NotNull DemoGameScreen screen, @NotNull Player player, @NotNull GameView view,
                             @NotNull FrameEffects effects) {
        this.demo    = demo;
        this.screen  = screen;
        this.player  = player;
        this.view    = view;
        this.effects = effects;

        this.types               = new IdentityHashMap<>();
        this.hitPoints           = new IdentityHashMap<>();
        this.constructing        = new HashSet<>();
        this.seen                = new HashSet<>();
        this.started             = false;
        this.lastAttackFrame     = NO_ATTACK;
        this.previousAttackFrame = NO_ATTACK;
    }


    /**
     * Compares the person's units with the previous game loop and notifies what changed.
     *
     * @param game the game in its state after the loop
     * @param loop the game loop, {@code 0} for the first
     */
    @Override
    public void onFrame(@NotNull Game game, int loop) {
        this.update(loop, true);
    }

    /**
     * Takes in the units of the restored game without notifying, and forgets an attack notified after the restored frame.
     *
     * @param game the game in its restored state
     * @param loop the game loop that runs next
     */
    @Override
    public void onRestore(@NotNull Game game, int loop) {
        if (this.lastAttackFrame >= this.view.getFrame()) {
            this.lastAttackFrame     = this.previousAttackFrame;
            this.previousAttackFrame = NO_ATTACK;
        }

        this.update(loop, false);
    }

    private void update(int loop, boolean notifying) {
        GameView gameView = this.view;
        UnitView attacked = null;

        this.seen.clear();

        for (Unit unit : gameView.getUnits()) {
            UnitView unitView = gameView.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() != this.player || type == null) {
                continue;
            }

            this.seen.add(unit);

            boolean complete = unitView.getConstructionProgress() >= UnitView.COMPLETE;
            UnitType known = this.types.put(unit, type);
            Integer previousHitPoints = this.hitPoints.put(unit, unitView.getHitPoints());

            if (known != type) {
                if (!complete) {
                    this.constructing.add(unit);
                } else if (this.started && notifying) {
                    this.notify(loop, unit, DemoSounds.UNIT_READY, DemoClient.getName(type) + " ready.");
                }

                continue;
            }

            if (complete && this.constructing.remove(unit) && notifying) {
                this.notify(loop, unit, DemoSounds.CONSTRUCTION_DONE, DemoClient.getName(type) + " built.");
            }

            if (attacked == null && previousHitPoints != null && unitView.getHitPoints() < previousHitPoints && complete) {
                attacked = unitView;
            }
        }

        this.types.keySet().retainAll(this.seen);
        this.hitPoints.keySet().retainAll(this.seen);
        this.constructing.retainAll(this.seen);
        this.started = true;

        if (notifying && attacked != null && gameView.getFrame() - this.lastAttackFrame >= ATTACK_INTERVAL) {
            int pingX = attacked.getX();
            int pingY = attacked.getY();

            this.previousAttackFrame = this.lastAttackFrame;
            this.lastAttackFrame     = gameView.getFrame();
            this.effects.submit(loop, attacked.getUnit(), DemoSounds.UNDER_ATTACK, () -> {
                this.screen.getScreen().getMinimap().addPing(pingX, pingY, ATTACK_PING_COLOR);
                this.play(DemoSounds.UNDER_ATTACK, "Under attack!");
            });
        }
    }

    private void notify(int loop, @NotNull Unit unit, @NotNull String sound, @NotNull String message) {
        this.effects.submit(loop, unit, sound, () -> this.play(sound, message));
    }

    private void play(@NotNull String sound, @NotNull String message) {
        this.demo.getSounds().play(sound);
        this.screen.addMessage(message);
    }
}
