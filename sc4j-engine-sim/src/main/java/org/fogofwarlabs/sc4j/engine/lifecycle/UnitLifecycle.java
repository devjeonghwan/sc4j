package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries out the life of the units of a game: spawn ({@link #spawn}), construction ({@link #beginConstruction}), completion ({@link #complete}),
 * return to construction ({@link #restartConstruction}), removal ({@link #remove}) with an optional dying time, owner change ({@link #transfer})
 * and type change ({@link #setType}). It is the only way a unit's owner, type or lifecycle state changes; the {@link Unit} setters are internal.
 * The game creates one ({@link org.fogofwarlabs.sc4j.engine.game.Game#getUnitLifecycle()}); it is not replaceable.
 * <p>
 * A dying unit stays for the {@link UnitProperties#DYING_TIME} of its type or the dying time of the removal. It leaves the game at once
 * ({@link UnitRemovedEvent}), becomes {@link UnitLifecycleState#DYING} with owner, type and position kept, and its slot is retired
 * ({@link EntityAllocator#retire}; {@link EntityPool#getFirstRetired()} still finds it). The slot is freed at the end of the tick that reaches
 * the release time ({@link #releaseDyingUnits}) or by {@link #release}. A unit removed until released ({@link #removeUntilReleased}) stays dying
 * until {@link #release}.
 * <p>
 * A unit allocated by the game itself ({@link EntityAllocator#commit}) is announced with {@link #announceSpawn} and is then in the game like a
 * spawned unit. A unit may have no owner ({@link #transfer} with {@code null}); it then counts towards no player.
 * <p>
 * Events, published on every path of the operations: {@link UnitSpawnedEvent}, {@link UnitCompletedEvent},
 * {@link UnitConstructionRestartedEvent}, {@link UnitOwnerChangedEvent}, {@link UnitTypeChangedEvent}, {@link UnitRemovingEvent} before a removal
 * (a cancelled one keeps the unit in the game), {@link UnitRemovedEvent} and {@link UnitReleasedEvent} before a slot is freed. Each change first
 * updates the players' unit counts, unless turned off ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setCountingUnits}), then
 * publishes its event.
 * <p>
 * Determinism contract: each operation runs at its caller's point of the tick, publishes its events in the order above and allocates nothing;
 * the lifecycle draws no random value.
 */
public final class UnitLifecycle {
    /**
     * The release time of a unit removed until released ({@link #removeUntilReleased}): no game time reaches it.
     */
    public static final int NO_RELEASE_TIME = Integer.MAX_VALUE;

    private final @NotNull EntityAllocator<Unit> units;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeTable<UnitType> unitTable;
    private final @NotNull GameClock clock;

    private final @Nullable UnitProgressListener progress;

    private final @NotNull EventChannel<UnitSpawnedEvent> spawned;
    private final @NotNull EventChannel<UnitCompletedEvent> completed;
    private final @NotNull EventChannel<UnitConstructionRestartedEvent> constructionRestarted;
    private final @NotNull EventChannel<UnitOwnerChangedEvent> ownerChanged;
    private final @NotNull EventChannel<UnitTypeChangedEvent> typeChanged;
    private final @NotNull EventChannel<UnitRemovingEvent> removing;
    private final @NotNull EventChannel<UnitRemovedEvent> removed;
    private final @NotNull EventChannel<UnitReleasedEvent> released;

    private final @NotNull MutablePoint freePosition;

    /**
     * Creates a {@link UnitLifecycle} instance for a game.
     *
     * @param units         the allocator of the unit pool of the game
     * @param content       the content of the game, whose player table of the unit types holds the unit counts
     * @param clock         the clock of the game, whose game time the release times count in
     * @param countingUnits whether the lifecycle keeps the unit counts of the players
     * @param events        the event bus of the game, which the lifecycle publishes on
     */
    @ApiStatus.Internal
    public UnitLifecycle(@NotNull EntityAllocator<Unit> units, @NotNull GameContent content, @NotNull GameClock clock, boolean countingUnits,
                         @NotNull EventBus events) {
        this.units     = units;
        this.unitTypes = content.getDefinition().getTypes(UnitType.KIND);
        this.unitTable = content.getTable(UnitType.KIND);
        this.clock     = clock;

        this.progress = countingUnits ? new UnitProgressListener(content.getPlayerTable(UnitType.KIND)) : null;

        this.spawned               = events.getChannel(UnitSpawnedEvent.TYPE);
        this.completed             = events.getChannel(UnitCompletedEvent.TYPE);
        this.constructionRestarted = events.getChannel(UnitConstructionRestartedEvent.TYPE);
        this.ownerChanged          = events.getChannel(UnitOwnerChangedEvent.TYPE);
        this.typeChanged           = events.getChannel(UnitTypeChangedEvent.TYPE);
        this.removing              = events.getChannel(UnitRemovingEvent.TYPE);
        this.removed               = events.getChannel(UnitRemovedEvent.TYPE);
        this.released              = events.getChannel(UnitReleasedEvent.TYPE);

        this.freePosition = new MutablePoint();
    }

    /**
     * Spawns a unit of a type for a player exactly at a position ({@link #spawn(Player, UnitType, int, int, UnitPlacement)} without placement).
     *
     * @param owner the owner
     * @param type  the unit type, registered in the game's content
     * @param x     the x coordinate of the position
     * @param y     the y coordinate of the position
     * @return the spawned unit, or {@code null} if the unit pool is full
     * @throws IllegalArgumentException if the type is not registered in the game's content
     */
    public @Nullable Unit spawn(@NotNull Player owner, @NotNull UnitType type, int x, int y) {
        return this.spawn(owner, type, x, y, null);
    }

    /**
     * Spawns a unit of a type for a player near a position: allocates a slot of the unit pool, sets owner and type, puts the unit at the free
     * position the placement finds (the position itself without placement), sets it {@link UnitLifecycleState#SPAWNED} and announces it
     * ({@link UnitSpawnedEvent}). If the placement finds no position, the slot is freed and nothing is announced. The caller then completes the
     * unit ({@link #complete}) or begins its construction ({@link #beginConstruction}).
     *
     * @param owner     the owner
     * @param type      the unit type, registered in the game's content
     * @param x         the x coordinate of the position
     * @param y         the y coordinate of the position
     * @param placement finds the free position near the position, or {@code null} to put the unit down at the position
     * @return the spawned unit, or {@code null} if the unit pool is full or the placement found no position
     * @throws IllegalArgumentException if the type is not registered in the game's content
     */
    public @Nullable Unit spawn(@NotNull Player owner, @NotNull UnitType type, int x, int y, @Nullable UnitPlacement placement) {
        int typeIndex = this.unitTypes.requireIndex(type);
        Unit unit = this.units.allocate();

        if (unit == null) {
            return null;
        }

        unit.setOwner(owner);
        unit.setType(type, typeIndex);
        unit.setPosition(x, y);
        unit.setLifecycleState(UnitLifecycleState.SPAWNED);

        if (placement != null) {
            if (!placement.findFreePosition(unit, x, y, this.freePosition)) {
                unit.setOwner(null);
                unit.setLifecycleState(UnitLifecycleState.REMOVED);
                this.units.free(unit);

                return null;
            }

            unit.setPosition(this.freePosition.getX(), this.freePosition.getY());
        }

        this.announceSpawned(unit);

        return unit;
    }

    /**
     * Announces a unit the game allocated itself ({@link EntityAllocator#commit}): sets owner and type, keeps the position, sets it
     * {@link UnitLifecycleState#SPAWNED} and announces it ({@link UnitSpawnedEvent}). The caller then completes the unit ({@link #complete}) or
     * begins its construction ({@link #beginConstruction}).
     *
     * @param unit  the allocated, not yet announced unit of the game's unit pool
     * @param owner the owner, or {@code null} for none
     * @param type  the unit type, registered in the game's content
     * @throws IllegalArgumentException if the type is not registered in the game's content or the unit is not of the game's unit pool
     * @throws IllegalStateException    if the unit is not allocated or already announced
     */
    public void announceSpawn(@NotNull Unit unit, @Nullable Player owner, @NotNull UnitType type) {
        int typeIndex = this.unitTypes.requireIndex(type);
        EntityPool<Unit> pool = this.units.getPool();

        if (!pool.contains(unit)) {
            throw Exceptions.newIllegalArgumentException("The unit {0} is not of the game's unit pool.", unit.getIndex());
        }

        if (!pool.isAllocated(unit.getIndex()) || unit.getLifecycleState() != UnitLifecycleState.REMOVED) {
            throw Exceptions.newIllegalStateException("The unit {0} is not allocated or already announced.", unit.getIndex());
        }

        unit.setOwner(owner);
        unit.setType(type, typeIndex);
        unit.setLifecycleState(UnitLifecycleState.SPAWNED);

        this.announceSpawned(unit);
    }

    /**
     * Begins the construction of a spawned unit: it becomes {@link UnitLifecycleState#UNDER_CONSTRUCTION} until it is completed ({@link #complete}).
     * Nothing is announced.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#SPAWNED}
     */
    public void beginConstruction(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.SPAWNED) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not spawned.", unit.getIndex(), unit.getLifecycleState());
        }

        unit.setLifecycleState(UnitLifecycleState.UNDER_CONSTRUCTION);
    }

    /**
     * Completes a spawned unit or a unit under construction: it becomes {@link UnitLifecycleState#COMPLETE} and is announced
     * ({@link UnitCompletedEvent}).
     *
     * @param unit the unit
     * @throws IllegalStateException if the unit is neither spawned nor under construction
     */
    public void complete(@NotNull Unit unit) {
        UnitLifecycleState state = unit.getLifecycleState();

        if (state != UnitLifecycleState.SPAWNED && state != UnitLifecycleState.UNDER_CONSTRUCTION) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}; only a spawned unit or one under construction is completed.",
                                                      unit.getIndex(), state);
        }

        unit.setLifecycleState(UnitLifecycleState.COMPLETE);

        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onCompleted(unit);
        }

        EventChannel<UnitCompletedEvent> channel = this.completed;

        if (channel.isListened()) {
            UnitCompletedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Returns a complete unit to construction: it becomes {@link UnitLifecycleState#UNDER_CONSTRUCTION} and is announced
     * ({@link UnitConstructionRestartedEvent}). It does not count as completed until it is completed again ({@link #complete}).
     *
     * @param unit the complete unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#COMPLETE}
     */
    public void restartConstruction(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.COMPLETE) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not complete.", unit.getIndex(), unit.getLifecycleState());
        }

        unit.setLifecycleState(UnitLifecycleState.UNDER_CONSTRUCTION);

        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onConstructionRestarted(unit);
        }

        EventChannel<UnitConstructionRestartedEvent> channel = this.constructionRestarted;

        if (channel.isListened()) {
            UnitConstructionRestartedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Removes a unit from the game without credit ({@link #remove(Unit, RemovalCause, DamageCredit)}).
     *
     * @param unit  the unit, in the game
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.remove(unit, cause, null);
    }

    /**
     * Removes a unit from the game with the credit of the removal. For a death ({@link RemovalCause#isDeath()}) the unit stays dying for the
     * {@link UnitProperties#DYING_TIME} of its type; otherwise its slot is freed at once ({@link #remove(Unit, RemovalCause, int)}).
     *
     * @param unit   the unit, in the game
     * @param cause  why the unit leaves the game
     * @param credit who is credited with the removal, or {@code null} for nobody; the events copy its values
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause, @Nullable DamageCredit credit) {
        UnitType type = unit.getType();
        int dyingTime = cause.isDeath() && type != null ? this.unitTable.get(UnitProperties.DYING_TIME, type) : 0;

        this.removeUnit(unit, cause, credit, dyingTime);
    }

    /**
     * Removes a unit from the game without credit. It first asks the listeners ({@link UnitRemovingEvent}); a cancelled removal keeps the unit
     * in the game as the listeners left it. Otherwise it announces the removal ({@link UnitRemovedEvent}) while the unit has its owner, type and
     * lifecycle state. With a dying time above {@code 0} the unit becomes {@link UnitLifecycleState#DYING} with owner, type and position kept and
     * the release time of the current game time plus the dying time, and its slot is retired ({@link EntityAllocator#retire}). Otherwise it is
     * released at once ({@link UnitReleasedEvent}): it becomes {@link UnitLifecycleState#REMOVED} without owner and its slot is freed.
     *
     * @param unit      the unit, in the game
     * @param cause     why the unit leaves the game
     * @param dyingTime the ticks the unit stays dying, {@code 0} or less to free its slot at once
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause, int dyingTime) {
        this.removeUnit(unit, cause, null, dyingTime);
    }

    /**
     * Removes a unit from the game until {@link #release}, without credit. It first asks the listeners ({@link UnitRemovingEvent}); a cancelled
     * removal keeps the unit in the game as the listeners left it. Otherwise it announces the removal ({@link UnitRemovedEvent}), makes the unit
     * {@link UnitLifecycleState#DYING} with owner, type and position kept and the release time {@link #NO_RELEASE_TIME}, and retires its slot
     * ({@link EntityAllocator#retire}).
     *
     * @param unit  the unit, in the game
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the unit is not in the game
     */
    public void removeUntilReleased(@NotNull Unit unit, @NotNull RemovalCause cause) {
        if (!this.announceRemoval(unit, cause, null)) {
            return;
        }

        this.retire(unit, NO_RELEASE_TIME);
    }

    /**
     * Ends the dying of a unit: announces the release ({@link UnitReleasedEvent}) while the unit has its owner, type and position, then the unit
     * becomes {@link UnitLifecycleState#REMOVED} without owner and its slot is freed ({@link EntityAllocator#release}).
     *
     * @param unit the dying unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#DYING}
     */
    public void release(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.DYING) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not dying.", unit.getIndex(), unit.getLifecycleState());
        }

        this.announceRelease(unit);

        unit.setOwner(null);
        unit.setLifecycleState(UnitLifecycleState.REMOVED);
        this.units.release(unit);
    }

    /**
     * Frees the slots of the dying units whose release time the game time reached, in the order they died ({@link #release}); units removed until
     * released stay. When a listener of a release changed the next dying unit, the walk starts again at the first dying unit. Called at the end of
     * every running tick, after the tick phases.
     */
    @ApiStatus.Internal
    public void releaseDyingUnits() {
        int gameTime = this.clock.getGameTime();
        EntityPool<Unit> pool = this.units.getPool();
        Unit unit = pool.getFirstRetired();

        while (unit != null) {
            Unit next = pool.getNextRetired(unit);
            int nextGeneration = next != null ? pool.getGeneration(next.getIndex()) : 0;
            int releaseTime = unit.getReleaseTime();

            if (releaseTime != NO_RELEASE_TIME && releaseTime <= gameTime) {
                this.release(unit);

                if (next != null && (!pool.isRetired(next.getIndex()) || pool.getGeneration(next.getIndex()) != nextGeneration)) {
                    next = pool.getFirstRetired();
                }
            }

            unit = next;
        }
    }

    /**
     * Gives a unit to another owner, a player of the game or none, and announces the change ({@link UnitOwnerChangedEvent}). A unit without owner
     * counts towards no player. Giving a unit to its owner does nothing.
     *
     * @param unit     the unit, in the game
     * @param newOwner the new owner, or {@code null} for no player
     * @throws IllegalStateException if the unit is not in the game
     */
    public void transfer(@NotNull Unit unit, @Nullable Player newOwner) {
        this.checkInGame(unit);

        Player previousOwner = unit.getOwner();

        if (previousOwner == newOwner) {
            return;
        }

        unit.setOwner(newOwner);

        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onOwnerChanged(unit, previousOwner);
        }

        EventChannel<UnitOwnerChangedEvent> channel = this.ownerChanged;

        if (channel.isListened()) {
            UnitOwnerChangedEvent event = channel.prepare();

            event.set(unit, previousOwner);
            channel.publish(event);
        }
    }

    /**
     * Changes the type of a unit in the game together with the type's index in the game's content ({@link Unit#getTypeIndex()}) and announces
     * the change ({@link UnitTypeChangedEvent}). Setting the unit's own type does nothing.
     * <p>
     * A unit may be moved to no type ({@code null}, the index {@link TypeRegistry#NO_INDEX}) and back; both changes are announced.
     *
     * @param unit the unit, in the game
     * @param type the new type, registered in the game's content, or {@code null} for no type
     * @throws IllegalArgumentException if the type is not registered in the game's content
     * @throws IllegalStateException    if the unit is not in the game
     */
    public void setType(@NotNull Unit unit, @Nullable UnitType type) {
        this.checkInGame(unit);

        int typeIndex = this.unitTypes.requireIndex(type);
        UnitType previousType = unit.getType();

        if (previousType == type) {
            return;
        }

        unit.setType(type, typeIndex);

        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onTypeChanged(unit, previousType);
        }

        EventChannel<UnitTypeChangedEvent> channel = this.typeChanged;

        if (channel.isListened()) {
            UnitTypeChangedEvent event = channel.prepare();

            event.set(unit, previousType);
            channel.publish(event);
        }
    }

    /**
     * Counts a spawned unit and announces it.
     */
    private void announceSpawned(@NotNull Unit unit) {
        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onSpawned(unit);
        }

        EventChannel<UnitSpawnedEvent> channel = this.spawned;

        if (channel.isListened()) {
            UnitSpawnedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Removes a unit in the game: asks the listeners, then makes it dying until the release time of the dying time, or releases it at once.
     */
    private void removeUnit(@NotNull Unit unit, @NotNull RemovalCause cause, @Nullable DamageCredit credit, int dyingTime) {
        if (!this.announceRemoval(unit, cause, credit)) {
            return;
        }

        if (dyingTime > 0) {
            this.retire(unit, this.clock.getGameTime() + dyingTime);

            return;
        }

        this.announceRelease(unit);

        unit.setOwner(null);
        unit.setLifecycleState(UnitLifecycleState.REMOVED);
        this.units.free(unit);
    }

    /**
     * Asks the listeners whether a unit in the game leaves it and, unless one cancelled the removal, takes the unit out of the counts and
     * announces the removal with the credit the removal had when it was asked, also if a listener reused the caller's credit holder. A unit a
     * listener already removed is not removed again, also when its slot already holds another unit (the slot's generation changed).
     *
     * @return {@code true} if the unit leaves the game, {@code false} if the removal is cancelled or a listener removed the unit
     */
    private boolean announceRemoval(@NotNull Unit unit, @NotNull RemovalCause cause, @Nullable DamageCredit credit) {
        this.checkInGame(unit);

        EventChannel<UnitRemovingEvent> asking = this.removing;
        DamageCredit removalCredit = credit;

        if (asking.isListened()) {
            EntityPool<Unit> pool = this.units.getPool();
            int generation = pool.getGeneration(unit.getIndex());
            UnitRemovingEvent event = asking.prepare();

            event.reset(unit, cause, credit);
            asking.publish(event);

            if (event.isCancelled() || !unit.isInGame() || pool.getGeneration(unit.getIndex()) != generation) {
                return false;
            }

            removalCredit = event.getCredit();
        }

        UnitProgressListener counts = this.progress;

        if (counts != null) {
            counts.onRemoved(unit);
        }

        EventChannel<UnitRemovedEvent> channel = this.removed;

        if (channel.isListened()) {
            UnitRemovedEvent event = channel.prepare();

            event.set(unit, cause, removalCredit);
            channel.publish(event);
        }

        return true;
    }

    /**
     * Announces a removed unit whose slot is about to be freed.
     */
    private void announceRelease(@NotNull Unit unit) {
        EventChannel<UnitReleasedEvent> channel = this.released;

        if (channel.isListened()) {
            UnitReleasedEvent event = channel.prepare();

            event.set(unit);
            channel.publish(event);
        }
    }

    /**
     * Makes a removed unit dying until a release time and retires its slot.
     */
    private void retire(@NotNull Unit unit, int releaseTime) {
        unit.setLifecycleState(UnitLifecycleState.DYING);
        unit.setReleaseTime(releaseTime);
        this.units.retire(unit);
    }

    private void checkInGame(@NotNull Unit unit) {
        if (!unit.isInGame()) {
            throw Exceptions.newIllegalStateException("The unit {0} is not in the game.", unit.getIndex());
        }
    }
}
