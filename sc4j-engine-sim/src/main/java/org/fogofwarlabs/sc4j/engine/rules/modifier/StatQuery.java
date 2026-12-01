package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names what a stat value is computed for: the game content, the player, the subject of the stat (a unit type for a unit stat, a weapon type for
 * a weapon stat), the unit type the value is for and the unit, if there is one. A system keeps one query per subject kind and sets it before
 * every computation ({@link #set}), so a computation allocates nothing.
 *
 * @param <S> the subject identity type
 */
public final class StatQuery<S extends ContentType> {
    private final @NotNull GameContent content;

    private @Nullable Player player;
    private @Nullable S subject;
    private @Nullable UnitType unitType;
    private @Nullable Unit unit;

    /**
     * Creates a {@link StatQuery} instance over the content of a game; it is set before use ({@link #set}).
     *
     * @param content the content of the game
     */
    public StatQuery(@NotNull GameContent content) {
        this.content = content;

        this.player   = null;
        this.subject  = null;
        this.unitType = null;
        this.unit     = null;
    }

    /**
     * @return the content of the game
     */
    public @NotNull GameContent getContent() {
        return this.content;
    }

    /**
     * @return the player the value is for
     * @throws IllegalStateException if the query is not set
     */
    public @NotNull Player getPlayer() {
        Player value = this.player;

        if (value == null) {
            throw Exceptions.newIllegalStateException("The stat query is not set.");
        }

        return value;
    }

    /**
     * @return the subject of the stat
     * @throws IllegalStateException if the query is not set
     */
    public @NotNull S getSubject() {
        S value = this.subject;

        if (value == null) {
            throw Exceptions.newIllegalStateException("The stat query is not set.");
        }

        return value;
    }

    /**
     * @return the unit type the value is for: the subject of a unit stat, the type of the unit that holds the weapon of a weapon stat, or
     *         {@code null} without one
     */
    public @Nullable UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the unit the value is for, or {@code null} for a value of a type without a unit
     */
    public @Nullable Unit getUnit() {
        return this.unit;
    }


    /**
     * Sets the query.
     *
     * @param player   the player the value is for
     * @param subject  the subject of the stat
     * @param unitType the unit type the value is for, or {@code null} without one
     * @param unit     the unit the value is for, or {@code null} without one
     * @return this instance for chaining
     */
    public @NotNull StatQuery<S> set(@NotNull Player player, @NotNull S subject, @Nullable UnitType unitType, @Nullable Unit unit) {
        this.player   = player;
        this.subject  = subject;
        this.unitType = unitType;
        this.unit     = unit;

        return this;
    }
}
