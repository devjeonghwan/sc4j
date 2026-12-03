package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays the sounds the animations of each tick asked for ({@link SoundEffects}) through the tick effect journal of a simulation: each sound is
 * an effect keyed by its tick, its source entity and its sound type, so a tick that a rollback runs again plays no sound twice and cancels the
 * sounds its new run no longer has. The player gets each sound with its source entity and its position. A client adds it to the simulation that
 * runs its game ({@code simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))}); the sounds play at the journal's
 * play step, which the client calls after its ticks ({@link TickEffects#play()}). The sounds of a setup tick are submitted with the tick
 * {@link TickEffects#SETUP_TICK} and play at the next play step, for a listener added before the setup ticks.
 * <p>
 * The play step may come after later ticks: the position is the one of the sound's tick, while the source entity may by then be freed and its
 * slot taken by another entity, whose state a player that reads the source sees ({@link SoundPlayer}).
 * <p>
 * A game without animation system or without sound effects plays nothing through it. The listener finds the sound effects of a game once and
 * keeps them while the game stays the same.
 */
public final class SoundEffectListener implements TickListener {
    private static @Nullable SoundEffects findSounds(@NotNull Game game) {
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);

        return animation != null ? animation.findService(SoundEffects.class) : null;
    }


    private final @NotNull TickEffects journal;
    private final @NotNull SoundPlayer player;

    private @Nullable Game game;
    private @Nullable SoundEffects sounds;

    /**
     * Creates a {@link SoundEffectListener} instance.
     *
     * @param journal the tick effect journal of the simulation
     * @param player  plays a sound on the client
     */
    public SoundEffectListener(@NotNull TickEffects journal, @NotNull SoundPlayer player) {
        this.journal = journal;
        this.player  = player;

        this.game   = null;
        this.sounds = null;
    }


    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Submits every sound of the setup tick to the journal and drops them.
     *
     * @param game the game in its state after the setup tick
     */
    @Override
    public void onSetupTick(@NotNull Game game) {
        this.submitSounds(game, TickEffects.SETUP_TICK);
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Submits every sound of the tick to the journal and drops them.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.submitSounds(game, tick);
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale.
     * <p>
     * Drops the sounds of the run the restore discarded.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     */
    @Override
    public void onRestore(@NotNull Game game, int tick) {
        SoundEffects gameSounds = this.findSoundsOf(game);

        if (gameSounds != null) {
            gameSounds.clear();
        }
    }

    /**
     * Submits every sound the game holds to the journal with a tick and drops them.
     *
     * @param game the game
     * @param tick the tick of the sounds, {@link TickEffects#SETUP_TICK} for the sounds of a setup tick
     */
    private void submitSounds(@NotNull Game game, int tick) {
        SoundEffects gameSounds = this.findSoundsOf(game);

        if (gameSounds == null) {
            return;
        }

        for (int index = 0; index < gameSounds.getCount(); index++) {
            Entity source = gameSounds.getSource(index);
            SoundType sound = gameSounds.getSound(index);
            int x = gameSounds.getX(index);
            int y = gameSounds.getY(index);

            this.journal.submit(tick, source, sound, () -> this.player.play(source, sound, x, y));
        }

        gameSounds.clear();
    }

    private @Nullable SoundEffects findSoundsOf(@NotNull Game game) {
        if (this.game != game) {
            this.game   = game;
            this.sounds = findSounds(game);
        }

        return this.sounds;
    }
}
