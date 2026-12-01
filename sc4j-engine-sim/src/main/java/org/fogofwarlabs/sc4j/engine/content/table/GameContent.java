package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.content.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the content of one game: the type table and the player table of every kind, the stat modifiers, created from the content definition
 * when the game is created, and the damage layers of each unit type, which the game's systems add.
 * <p>
 * Determinism contract: the tables are created in the kind order of the definition ({@link ContentDefinition#getKinds()}), the type tables of
 * every kind and then the player tables of every kind; {@link #contributeStateHash} mixes them and the snapshot holds them in the same order.
 * An empty content mixes nothing. {@link #applyModifiers} applies the modifiers of a stat in registration order and allocates nothing: first the
 * modifiers of the definition, then the modifiers of this game ({@link #addModifier}), which its systems add while the game is created. The
 * damage layers of a unit type ({@link #getDamageLayers}) keep the order they were added in.
 */
public final class GameContent implements StateHashContributor, SnapshotContributor {
    /**
     * Creates a {@link GameContent} instance: every table from the definitions, in the order of the class description.
     *
     * @param definition  the content definition
     * @param playerCount the number of players of the player tables
     * @return the created {@link GameContent} instance
     * @throws IllegalArgumentException if the player count is negative or a definition refers to a type that is not registered in the content
     */
    public static @NotNull GameContent create(@NotNull ContentDefinition definition, int playerCount) {
        if (playerCount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid player count: {0}", playerCount);
        }

        return new GameContent(definition, playerCount);
    }

    private static <T extends ContentType> @NotNull TypeTable<T> createTypeTable(@NotNull ContentDefinition definition, @NotNull ContentKind<T> kind) {
        return new TypeTable<>(definition, kind);
    }

    private static <T extends ContentType> @NotNull PlayerTable<T> createPlayerTable(@NotNull ContentDefinition definition,
                                                                                     @NotNull ContentKind<T> kind, int playerCount) {
        return new PlayerTable<>(definition, kind, playerCount);
    }


    private final @NotNull ContentDefinition definition;

    private final @NotNull TypeTable<?> @NotNull [] tables;
    private final @NotNull PlayerTable<?> @NotNull [] playerTables;

    private final @NotNull StatModifier @NotNull [] @NotNull [] modifiers;
    private final @NotNull List<@NotNull List<@NotNull DamageLayer>> damageLayers;
    private boolean sealed;

    private GameContent(@NotNull ContentDefinition definition, int playerCount) {
        List<ContentKind<?>> kinds = definition.getKinds();
        TypeRegistry<Stat> stats = definition.getTypes(Stat.KIND);

        this.definition = definition;

        this.tables       = new TypeTable<?>[kinds.size()];
        this.playerTables = new PlayerTable<?>[kinds.size()];

        for (int index = 0; index < kinds.size(); index++) {
            this.tables[index] = createTypeTable(definition, kinds.get(index));
        }

        for (int index = 0; index < kinds.size(); index++) {
            this.playerTables[index] = createPlayerTable(definition, kinds.get(index), playerCount);
        }

        this.modifiers = new StatModifier[stats.getCount()][];

        for (int statIndex = 0; statIndex < stats.getCount(); statIndex++) {
            this.modifiers[statIndex] = definition.getModifiers(stats.get(statIndex));
        }

        this.damageLayers = new ArrayList<>(Collections.nCopies(definition.getTypes(UnitType.KIND).getCount(), List.of()));

        this.sealed = false;
    }

    /**
     * @return the content definition the tables were created from
     */
    public @NotNull ContentDefinition getDefinition() {
        return this.definition;
    }

    /**
     * Returns the type table of a kind. A system resolves the tables and columns it reads once, when it is attached.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the type table
     * @throws IllegalArgumentException if the kind is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull TypeTable<T> getTable(@NotNull ContentKind<T> kind) {
        for (TypeTable<?> table : this.tables) {
            if (table.getKind() == kind) {
                // The table of a kind holds the types of the kind.
                return (TypeTable<T>) table;
            }
        }

        throw Exceptions.newIllegalArgumentException("The content has no kind {0}.", kind);
    }

    /**
     * Returns the player table of a kind. A system resolves the tables and columns it reads once, when it is attached.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the player table
     * @throws IllegalArgumentException if the kind is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull PlayerTable<T> getPlayerTable(@NotNull ContentKind<T> kind) {
        for (PlayerTable<?> table : this.playerTables) {
            if (table.getKind() == kind) {
                // The table of a kind holds the types of the kind.
                return (PlayerTable<T>) table;
            }
        }

        throw Exceptions.newIllegalArgumentException("The content has no kind {0}.", kind);
    }


    /**
     * Adds a modifier of this game only, applied after the modifiers of the definition and the game modifiers added before it.
     * A system adds the modifiers of its game while the game is created ({@code GameSystem.attach}), for an effect that reads
     * game state outside the content, such as the mod's own storage of the game; the game seals the content before it runs ({@link #seal}).
     * <p>
     * Determinism contract: every game of a definition adds the same modifiers in the same order.
     *
     * @param stat     the stat
     * @param modifier the modifier
     * @throws IllegalArgumentException if the stat is not registered in the content
     * @throws IllegalStateException    if the content is sealed
     */
    public void addModifier(@NotNull Stat stat, @NotNull StatModifier modifier) {
        if (this.sealed) {
            throw Exceptions.newIllegalStateException("The content of the game is sealed; {0} cannot get another modifier.", stat);
        }

        int statIndex = this.definition.getTypes(Stat.KIND).requireIndex(stat);
        StatModifier[] statModifiers = this.modifiers[statIndex];
        StatModifier[] added = new StatModifier[statModifiers.length + 1];

        System.arraycopy(statModifiers, 0, added, 0, statModifiers.length);
        added[statModifiers.length] = modifier;

        this.modifiers[statIndex] = added;
    }

    /**
     * Returns the damage layers of a unit type in chain order: the layers that take a hit's damage before the hit points, first to last.
     *
     * @param type the unit type
     * @return the damage layers, empty for a type without any; the list cannot be changed
     * @throws IllegalArgumentException if the unit type is not registered in the content
     */
    public @NotNull List<@NotNull DamageLayer> getDamageLayers(@NotNull UnitType type) {
        return this.damageLayers.get(this.requireUnitTypeIndex(type));
    }

    /**
     * Adds a damage layer at the end of the chain of a unit type. A system adds the layers of its game while the game is created
     * ({@code GameSystem.attach}); the game seals the content before it runs ({@link #seal}).
     * <p>
     * Determinism contract: every game of a definition adds the same layers in the same order.
     *
     * @param type  the unit type
     * @param layer the damage layer
     * @throws IllegalArgumentException if the unit type is not registered in the content
     * @throws IllegalStateException    if the content is sealed
     */
    public void addDamageLayer(@NotNull UnitType type, @NotNull DamageLayer layer) {
        if (this.sealed) {
            throw Exceptions.newIllegalStateException("The content of the game is sealed; {0} cannot get another damage layer.", type);
        }

        int typeIndex = this.requireUnitTypeIndex(type);
        List<DamageLayer> layers = new ArrayList<>(this.damageLayers.get(typeIndex));

        layers.add(layer);

        this.damageLayers.set(typeIndex, List.copyOf(layers));
    }

    /**
     * Seals the stat modifiers and the damage layers: {@link #addModifier} and {@link #addDamageLayer} fail afterwards. The game calls it once
     * its systems are attached.
     */
    public void seal() {
        this.sealed = true;
    }

    /**
     * Applies the modifiers of a stat to a value, in registration order, each to the result of the previous one.
     *
     * @param stat       the stat
     * @param player     the owner
     * @param unitType   the unit type, or {@code null} for a weapon stat without a unit
     * @param weaponType the weapon type for a weapon stat, otherwise {@code null}
     * @param baseValue  the table value
     * @return the modified value
     */
    public int applyModifiers(@NotNull Stat stat,
                              @NotNull Player player, @Nullable UnitType unitType, @Nullable WeaponType weaponType,
                              int baseValue) {
        int value = baseValue;

        for (StatModifier modifier : this.modifiers[this.definition.getTypes(Stat.KIND).indexOf(stat)]) {
            value = modifier.apply(this, player, unitType, weaponType, value);
        }

        return value;
    }

    private int requireUnitTypeIndex(@NotNull UnitType type) {
        return this.definition.getTypes(UnitType.KIND).requireIndex(type);
    }

    /**
     * Mixes the tables into the hash in the order of the class description.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        for (TypeTable<?> table : this.tables) {
            table.contributeStateHash(hash);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.contributeStateHash(hash);
        }
    }

    /**
     * Writes the tables in the order of the class description.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (TypeTable<?> table : this.tables) {
            table.writeSnapshot(writer);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.writeSnapshot(writer);
        }
    }

    /**
     * Reads the tables back in the order of the class description, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or a table holds other rows or columns
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (TypeTable<?> table : this.tables) {
            table.readSnapshot(reader);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.readSnapshot(reader);
        }
    }
}
