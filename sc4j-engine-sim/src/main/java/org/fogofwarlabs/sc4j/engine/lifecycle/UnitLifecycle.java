package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Carries out the life of the units of a game: spawning ({@link #spawn}), construction ({@link #beginConstruction}), completion
 * ({@link #complete}), removal ({@link #remove}), owner changes ({@link #transfer}) and type changes ({@link #setType}). It is the only way a unit
 * enters or leaves the game or changes owner, type or lifecycle state ({@link Unit#setOwner}, {@link Unit#setType} and
 * {@link Unit#setLifecycleState} are internal), so every system that keeps per-unit state stays consistent. The game creates one and keeps it
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getUnitLifecycle()}); it is not replaceable.
 * <p>
 * Each place is announced to the listeners ({@link UnitLifecycleListener}): first the unit counts of the players (the player table of the unit
 * types), then every system of the game that implements the listener, in system registration order. A system therefore keeps its own per-unit
 * state: the economy the capacity a unit uses and provides, the spatial index its entries, the orders and the movement their state, production
 * its queue.
 * <p>
 * Determinism contract: the places run at the point of the tick their caller runs, call the listeners in the order above and allocate nothing;
 * the lifecycle draws no random value itself.
 */
public final class UnitLifecycle {
    private final @NotNull EntityPool<Unit> units;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull UnitLifecycleListener @NotNull [] listeners;

    private final @NotNull MutablePoint freePosition;

    /**
     * Creates a {@link UnitLifecycle} instance for a game. The game creates its unit lifecycle when it is created.
     *
     * @param units     the unit pool of the game
     * @param content   the content of the game, whose player table of the unit types holds the unit counts
     * @param listeners the systems of the game that implement {@link UnitLifecycleListener}, in system registration order
     */
    @ApiStatus.Internal
    public UnitLifecycle(@NotNull EntityPool<Unit> units, @NotNull GameContent content, @NotNull List<@NotNull UnitLifecycleListener> listeners) {
        List<UnitLifecycleListener> subscribed = new ArrayList<>(listeners.size() + 1);

        subscribed.add(new UnitProgressListener(content.getPlayerTable(UnitType.KIND)));
        subscribed.addAll(listeners);

        this.units     = units;
        this.unitTypes = content.getDefinition().getTypes(UnitType.KIND);
        this.listeners = subscribed.toArray(new UnitLifecycleListener[0]);

        this.freePosition = new MutablePoint();
    }

    /**
     * Spawns a unit of a type for a player exactly at a position ({@link #spawn(Player, UnitType, int, int, UnitPlacement)} without
     * placement).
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
     * Spawns a unit of a type for a player near a position: allocates a slot of the unit pool, gives the unit its owner, its type and the
     * position, puts it down where the placement finds a free position (the position itself without placement), sets it
     * {@link UnitLifecycleState#SPAWNED} and announces it ({@link UnitLifecycleListener#onSpawned}). A unit the placement finds no position for
     * leaves its slot free again before any listener hears of it. The spawned unit is not complete: the caller completes it ({@link #complete})
     * or begins its construction ({@link #beginConstruction}).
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

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onSpawned(unit);
        }

        return unit;
    }

    /**
     * Begins the construction of a spawned unit: it becomes {@link UnitLifecycleState#UNDER_CONSTRUCTION} until it is completed
     * ({@link #complete}). No listener is called.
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
     * ({@link UnitLifecycleListener#onCompleted}).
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

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onCompleted(unit);
        }
    }

    /**
     * Removes a unit from the game: announces the removal ({@link UnitLifecycleListener#onRemoved}) while the unit still has its owner, type and
     * lifecycle state, then sets it {@link UnitLifecycleState#REMOVED} without owner and frees its slot.
     *
     * @param unit  the unit, in the game
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.checkInGame(unit);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onRemoved(unit, cause);
        }

        unit.setOwner(null);
        unit.setLifecycleState(UnitLifecycleState.REMOVED);
        this.units.free(unit);
    }

    /**
     * Gives a unit to another player and announces the change ({@link UnitLifecycleListener#onOwnerChanged}). Giving a unit to its owner does
     * nothing.
     *
     * @param unit     the unit, in the game
     * @param newOwner the new owner
     * @throws IllegalStateException if the unit is not in the game
     */
    public void transfer(@NotNull Unit unit, @NotNull Player newOwner) {
        this.checkInGame(unit);

        Player previousOwner = unit.getOwner();

        if (previousOwner == newOwner) {
            return;
        }

        unit.setOwner(newOwner);

        if (previousOwner == null) {
            return;
        }

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onOwnerChanged(unit, previousOwner);
        }
    }

    /**
     * Changes the type of a unit in the game together with the type's index in the game's content ({@link Unit#getTypeIndex()}) and announces
     * the change ({@link UnitLifecycleListener#onTypeChanged}). Setting the unit's own type does nothing.
     *
     * @param unit the unit, in the game
     * @param type the new type, registered in the game's content
     * @throws IllegalArgumentException if the type is not registered in the game's content
     * @throws IllegalStateException    if the unit is not in the game
     */
    public void setType(@NotNull Unit unit, @NotNull UnitType type) {
        this.checkInGame(unit);

        int typeIndex = this.unitTypes.requireIndex(type);
        UnitType previousType = unit.getType();

        if (previousType == type) {
            return;
        }

        unit.setType(type, typeIndex);

        if (previousType == null) {
            return;
        }

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onTypeChanged(unit, previousType);
        }
    }

    private void checkInGame(@NotNull Unit unit) {
        if (unit.getLifecycleState() == UnitLifecycleState.REMOVED) {
            throw Exceptions.newIllegalStateException("The unit {0} is not in the game.", unit.getIndex());
        }
    }
}
