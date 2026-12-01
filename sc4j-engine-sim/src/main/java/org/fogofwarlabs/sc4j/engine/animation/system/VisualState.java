package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the visual component of the entities of one pool: the visual type each entity shows and its frame, and the running animation that
 * shows the frames (the animation set and kind that were started, the running program, the position of the next instruction, the wait timer,
 * the call stack and the running flag). The values are columns of the pool that the animation system declares for each animated kind
 * ({@link #declareColumns}); the pool resets them when a slot is allocated and hashes and snapshots them with the pool, so a reused slot shows
 * nothing until the animation system gives it its visual.
 * <p>
 * The client draws an entity from {@link #getVisualType} and {@link #getFrame}; the running animation is read for tools and diagnostics and
 * changed by the {@link AnimationRunner}. Positions are program positions; a game whose own scripts address code by byte offset converts with
 * its own map between offsets and positions. Reads and writes are array accesses that allocate nothing.
 */
public final class VisualState {
    private static final int NO_INDEX = TypeRegistry.NO_INDEX;

    private static final @NotNull ColumnKey<IntColumn> VISUAL_TYPE = ColumnKey.ofInt("visual.type", NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> FRAME = ColumnKey.ofInt("visual.frame", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ANIMATION_SET = ColumnKey.ofInt("visual.animation-set", NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ANIMATION_KIND = ColumnKey.ofInt("visual.animation-kind", NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> PROGRAM = ColumnKey.ofInt("visual.program", NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> POSITION = ColumnKey.ofInt("visual.position", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> WAIT = ColumnKey.ofInt("visual.wait", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> CALL_DEPTH = ColumnKey.ofInt("visual.call-depth", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<BooleanColumn> RUNNING = ColumnKey.ofBoolean("visual.running", false, ColumnReset.ON_ALLOCATE);

    /**
     * The visual columns in declaration order, before the call stack column.
     */
    private static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(VISUAL_TYPE, FRAME, ANIMATION_SET, ANIMATION_KIND, PROGRAM, POSITION,
                                                                                WAIT, CALL_DEPTH, RUNNING);

    /**
     * Creates the key of the call stack column: one value per return position. An animation system creates one key for the call stack capacity
     * of its programs and uses it for every kind it animates.
     *
     * @param capacity the number of return positions each call stack holds, at least {@code 1}
     * @return the created key
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public static @NotNull ColumnKey<IntColumn> createCallStackKey(int capacity) {
        return ColumnKey.ofInts("visual.call-stack", capacity, 0, ColumnReset.ON_ALLOCATE);
    }

    /**
     * Declares the visual columns for an entity kind. The animation system that animates the entities of the kind calls this from its own column
     * declaration.
     *
     * @param registrar receives the columns
     * @param kind      the entity kind whose entities show a visual
     * @param callStack the key of the call stack column ({@link #createCallStackKey})
     */
    public static void declareColumns(@NotNull ColumnRegistrar registrar, @NotNull EntityKind<?> kind, @NotNull ColumnKey<IntColumn> callStack) {
        for (ColumnKey<?> key : COLUMNS) {
            registrar.addColumn(kind, key);
        }

        registrar.addColumn(kind, callStack);
    }

    private final @NotNull EntityPool<?> pool;
    private final @NotNull TypeRegistry<VisualType> visualTypes;
    private final @NotNull AnimationLibrary library;

    private final @NotNull IntColumn visualType;
    private final @NotNull IntColumn frame;

    private final @NotNull IntColumn animationSet;
    private final @NotNull IntColumn animationKind;
    private final @NotNull IntColumn program;
    private final @NotNull IntColumn position;
    private final @NotNull IntColumn wait;
    private final @NotNull IntColumn callDepth;
    private final @NotNull IntColumn callStack;
    private final @NotNull BooleanColumn running;

    /**
     * Creates a {@link VisualState} instance over the visual columns of a pool ({@link #declareColumns}).
     *
     * @param pool        the pool whose kind declares the visual columns
     * @param visualTypes the visual type registry of the game's content
     * @param library     the animation library of the game's content, whose sets, kinds and programs the entities run
     * @param callStack   the key of the call stack column the kind declares
     * @throws IllegalArgumentException if the pool has no visual columns
     */
    public VisualState(@NotNull EntityPool<?> pool, @NotNull TypeRegistry<VisualType> visualTypes, @NotNull AnimationLibrary library,
                       @NotNull ColumnKey<IntColumn> callStack) {
        this.pool        = pool;
        this.visualTypes = visualTypes;
        this.library     = library;

        this.visualType = pool.getColumn(VISUAL_TYPE);
        this.frame      = pool.getColumn(FRAME);

        this.animationSet  = pool.getColumn(ANIMATION_SET);
        this.animationKind = pool.getColumn(ANIMATION_KIND);
        this.program       = pool.getColumn(PROGRAM);
        this.position      = pool.getColumn(POSITION);
        this.wait          = pool.getColumn(WAIT);
        this.callDepth     = pool.getColumn(CALL_DEPTH);
        this.callStack     = pool.getColumn(callStack);
        this.running       = pool.getColumn(RUNNING);
    }

    /**
     * @return the pool whose entities the state holds
     */
    public @NotNull EntityPool<?> getPool() {
        return this.pool;
    }

    /**
     * @return the animation library whose sets, kinds and programs the entities run
     */
    public @NotNull AnimationLibrary getLibrary() {
        return this.library;
    }

    /**
     * @return the number of return positions each call stack holds
     */
    public int getCallStackCapacity() {
        return this.callStack.getWidth();
    }

    /**
     * Returns the visual type an entity shows.
     *
     * @param entity the entity of the pool
     * @return the visual type, or {@code null} for none
     */
    public @Nullable VisualType getVisualType(@NotNull Entity entity) {
        return this.visualTypes.resolve(this.visualType.get(entity.getIndex()));
    }

    /**
     * Sets the visual type an entity shows; the entity starts at frame {@code 0} without running animation.
     *
     * @param entity the entity of the pool
     * @param type   the visual type, registered in the game content, or {@code null} for none
     * @throws IllegalArgumentException if the visual type is not registered
     */
    public void setVisualType(@NotNull Entity entity, @Nullable VisualType type) {
        int index = entity.getIndex();

        this.visualType.set(index, this.visualTypes.requireIndex(type));
        this.frame.set(index, 0);

        this.animationSet.set(index, NO_INDEX);
        this.animationKind.set(index, NO_INDEX);
        this.program.set(index, NO_INDEX);
        this.position.set(index, 0);
        this.wait.set(index, 0);
        this.callDepth.set(index, 0);
        this.running.set(index, false);
    }

    /**
     * Returns the frame an entity's visual shows.
     *
     * @param entity the entity of the pool
     * @return the frame number
     */
    public int getFrame(@NotNull Entity entity) {
        return this.frame.get(entity.getIndex());
    }

    /**
     * Sets the frame an entity's visual shows.
     *
     * @param entity the entity of the pool
     * @param frame  the frame number
     */
    public void setFrame(@NotNull Entity entity, int frame) {
        this.frame.set(entity.getIndex(), frame);
    }

    /**
     * Returns the animation set an entity was started with.
     *
     * @param entity the entity of the pool
     * @return the set, or {@code null} if no animation was started since the entity got its visual
     */
    public @Nullable AnimationSet getAnimationSet(@NotNull Entity entity) {
        return this.library.getSets().resolve(this.animationSet.get(entity.getIndex()));
    }

    /**
     * Returns the kind of the animation an entity was started with.
     *
     * @param entity the entity of the pool
     * @return the kind, or {@code null} if no animation was started since the entity got its visual
     */
    public @Nullable AnimationKind getAnimationKind(@NotNull Entity entity) {
        return this.library.getKinds().resolve(this.animationKind.get(entity.getIndex()));
    }

    /**
     * Returns the running program of an entity.
     *
     * @param entity the entity of the pool
     * @return the program, or {@code null} if no animation was started since the entity got its visual
     */
    public @Nullable AnimationProgram getProgram(@NotNull Entity entity) {
        return this.getProgram(entity.getIndex());
    }

    /**
     * Returns the position of the next instruction of an entity.
     *
     * @param entity the entity of the pool
     * @return the position, which may be the program length after the last instruction paused or ended the program
     */
    public int getPosition(@NotNull Entity entity) {
        return this.position.get(entity.getIndex());
    }

    /**
     * Returns the wait timer of an entity.
     *
     * @param entity the entity of the pool
     * @return the number of later updates that only count down before the program goes on
     */
    public int getWait(@NotNull Entity entity) {
        return this.wait.get(entity.getIndex());
    }

    /**
     * Returns the call depth of an entity.
     *
     * @param entity the entity of the pool
     * @return the number of return positions on its call stack
     */
    public int getCallDepth(@NotNull Entity entity) {
        return this.callDepth.get(entity.getIndex());
    }

    /**
     * Returns one return position on the call stack of an entity.
     *
     * @param entity the entity of the pool
     * @param level  the level, {@code 0} (the oldest) up to {@link #getCallStackCapacity()} minus one
     * @return the return position, in use or not
     * @throws IndexOutOfBoundsException if the level is out of range
     */
    public int getCallEntry(@NotNull Entity entity, int level) {
        return this.getCallEntry(entity.getIndex(), level);
    }

    /**
     * Checks whether an entity runs its program.
     *
     * @param entity the entity of the pool
     * @return {@code true} if the program runs, {@code false} if it ended, was stopped or never started
     */
    public boolean isRunning(@NotNull Entity entity) {
        return this.running.get(entity.getIndex());
    }


    /**
     * Checks whether an entity is an entity of the pool of this state.
     *
     * @param entity the entity
     * @return {@code true} if the entity is the pool's entity of its slot, {@code false} otherwise
     */
    public boolean contains(@NotNull Entity entity) {
        int index = entity.getIndex();

        return index >= 1 && index <= this.pool.getCapacity() && this.pool.get(index) == entity;
    }

    /**
     * Starts an animation on an entity: sets its set, kind, program and position, clears its wait timer and call stack and marks it running. No
     * instruction runs.
     *
     * @param entity        the entity of the pool
     * @param set           the animation set, registered in the library
     * @param kind          the kind, registered in the library
     * @param program       the program, registered in the library
     * @param startPosition the start position in the program
     * @throws IllegalArgumentException if the position lies outside the program or the set, kind or program is not registered in the library
     */
    public void start(@NotNull Entity entity, @NotNull AnimationSet set, @NotNull AnimationKind kind, @NotNull AnimationProgram program,
                      int startPosition) {
        if (!program.contains(startPosition)) {
            throw Exceptions.newIllegalArgumentException("The position {0} lies outside the program {1}.", startPosition, program);
        }

        int index = entity.getIndex();

        this.animationSet.set(index, this.library.getSets().requireIndex(set));
        this.animationKind.set(index, this.library.getKinds().requireIndex(kind));
        this.program.set(index, this.library.getPrograms().requireIndex(program));
        this.position.set(index, startPosition);
        this.wait.set(index, 0);
        this.callDepth.set(index, 0);
        this.running.set(index, true);
    }

    /**
     * Stops the animation of an entity; it keeps the frame it shows.
     *
     * @param entity the entity of the pool
     */
    public void stop(@NotNull Entity entity) {
        this.running.set(entity.getIndex(), false);
    }

    int getFrame(int index) {
        return this.frame.get(index);
    }

    void setFrame(int index, int frame) {
        this.frame.set(index, frame);
    }

    @Nullable VisualType getVisualType(int index) {
        return this.visualTypes.resolve(this.visualType.get(index));
    }

    @Nullable AnimationProgram getProgram(int index) {
        return this.library.getPrograms().resolve(this.program.get(index));
    }

    int getPosition(int index) {
        return this.position.get(index);
    }

    void storePosition(int index, int position) {
        this.position.set(index, position);
    }

    void storeEnd(int index, int position) {
        this.position.set(index, position);
        this.running.set(index, false);
    }

    int getWait(int index) {
        return this.wait.get(index);
    }

    void setWait(int index, int wait) {
        this.wait.set(index, wait);
    }

    boolean isRunning(int index) {
        return this.running.get(index);
    }

    int getCallDepth(int index) {
        return this.callDepth.get(index);
    }

    void setCallDepth(int index, int depth) {
        this.callDepth.set(index, depth);
    }

    int getCallEntry(int index, int level) {
        if (level < 0 || level >= this.callStack.getWidth()) {
            throw Exceptions.newIndexOutOfBoundsException("The call stack level must be 0..{0}: {1}", this.callStack.getWidth() - 1, level);
        }

        return this.callStack.get(index, level);
    }

    void setCallEntry(int index, int level, int returnPosition) {
        this.callStack.set(index, level, returnPosition);
    }
}
