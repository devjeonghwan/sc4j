package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the hotkeys of the command card buttons that a {@link StandardCommandCardSource} creates: one key per content type (the train or build button
 * of a unit type, the research button of a tech or an upgrade) and the keys of the rally and cancel buttons. The game fills it from its key bindings,
 * so the keys follow the player's language and choice; a button without a key has no hotkey.
 */
public final class CommandHotkeys {
    private final @NotNull Map<@NotNull ContentType, @NotNull Key> typeKeys;

    private @Nullable Key rallyKey;
    private @Nullable Key cancelKey;

    /**
     * Creates a {@link CommandHotkeys} instance without keys.
     */
    public CommandHotkeys() {
        this.typeKeys = new HashMap<>();

        this.rallyKey  = null;
        this.cancelKey = null;
    }

    /**
     * Finds the hotkey of the button that makes a content type: trains or builds a unit type, researches a tech or an upgrade.
     *
     * @param type the content type
     * @return the key, or {@code null} for none
     */
    public @Nullable Key findKey(@NotNull ContentType type) {
        return this.typeKeys.get(type);
    }

    /**
     * Sets the hotkey of the button that makes a content type: trains or builds a unit type, researches a tech or an upgrade.
     *
     * @param type the content type
     * @param key  the key, or {@code null} for none
     */
    public void setKey(@NotNull ContentType type, @Nullable Key key) {
        if (key != null) {
            this.typeKeys.put(type, key);
        } else {
            this.typeKeys.remove(type);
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
