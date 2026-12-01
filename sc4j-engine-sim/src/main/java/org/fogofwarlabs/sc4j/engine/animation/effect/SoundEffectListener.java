package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays the sounds the animations of each tick asked for ({@link StandardSoundEffects}) through the tick effect journal of a simulation: each
 * sound is an effect keyed by its tick, its source entity and its sound type, so a tick that a rollback runs again plays no sound twice and
 * cancels the sounds its new run no longer has. A client adds it to the simulation that runs its game
 * ({@code simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))}).
 * <p>
 * A game whose animation system has no {@link StandardSoundEffects} plays nothing through it.
 */
public final class SoundEffectListener implements TickListener {
    private static @Nullable StandardSoundEffects findSounds(@NotNull Game game) {
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);
        SoundEffects sounds = animation != null ? animation.findService(SoundEffects.class) : null;

        return sounds instanceof StandardSoundEffects standard ? standard : null;
    }


    private final @NotNull TickEffects journal;
    private final @NotNull SoundPlayer player;

    /**
     * Creates a {@link SoundEffectListener} instance.
     *
     * @param journal the tick effect journal of the simulation
     * @param player  plays a sound on the client
     */
    public SoundEffectListener(@NotNull TickEffects journal, @NotNull SoundPlayer player) {
        this.journal = journal;
        this.player  = player;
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
        StandardSoundEffects sounds = findSounds(game);

        if (sounds == null) {
            return;
        }

        for (int index = 0; index < sounds.getCount(); index++) {
            Entity source = sounds.getSource(index);
            SoundType sound = sounds.getSound(index);
            int x = sounds.getX(index);
            int y = sounds.getY(index);

            this.journal.submit(tick, source, sound, () -> this.player.play(sound, x, y));
        }

        sounds.clear();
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
        StandardSoundEffects sounds = findSounds(game);

        if (sounds != null) {
            sounds.clear();
        }
    }
}
