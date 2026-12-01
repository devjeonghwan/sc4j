package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the hotkeys of the command card buttons that a {@link StandardCommandCardSource} creates: one key per unit type (its train or build
 * button) and the keys of the rally and cancel buttons. The game fills it from its key bindings, so the keys follow the player's language and
 * choice; a button without a key has no hotkey.
 */
public final class CommandHotkeys {
    private final @NotNull Map<@NotNull UnitType, @NotNull Key> unitKeys;
    private @Nullable Key rallyKey;
    private @Nullable Key cancelKey;

    /**
     * Creates a {@link CommandHotkeys} instance without keys.
     */
    public CommandHotkeys() {
        this.unitKeys  = new HashMap<>();
        this.rallyKey  = null;
        this.cancelKey = null;
    }

    /**
     * Finds the hotkey of the button that trains or builds a unit type.
     *
     * @param type the unit type
     * @return the key, or {@code null} for none
     */
    public @Nullable Key findUnitKey(@NotNull UnitType type) {
        return this.unitKeys.get(type);
    }

    /**
     * Sets the hotkey of the button that trains or builds a unit type.
     *
     * @param type the unit type
     * @param key  the key, or {@code null} for none
     */
    public void setUnitKey(@NotNull UnitType type, @Nullable Key key) {
        if (key != null) {
            this.unitKeys.put(type, key);
        } else {
            this.unitKeys.remove(type);
        }
    }

    /**
     * @return the hotkey of the rally button, or {@code null} for none
     */
    public @Nullable Key getRallyKey() {
        return this.rallyKey;
    }

    /**
     * Sets the hotkey of the rally button.
     *
     * @param rallyKey the key, or {@code null} for none
     */
    public void setRallyKey(@Nullable Key rallyKey) {
        this.rallyKey = rallyKey;
    }

    /**
     * @return the hotkey of the cancel button, or {@code null} for none
     */
    public @Nullable Key getCancelKey() {
        return this.cancelKey;
    }

    /**
     * Sets the hotkey of the cancel button.
     *
     * @param cancelKey the key, or {@code null} for none
     */
    public void setCancelKey(@Nullable Key cancelKey) {
        this.cancelKey = cancelKey;
    }
}
