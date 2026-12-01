package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;

/**
 * Names content for the player: the shown name of a unit type, a resource or capacity kind, a tech or an upgrade, in the player's language. The
 * HUD shows these names in its texts and fills them into the engine texts that name content (for example a refusal's missing resource).
 */
@FunctionalInterface
public interface ContentNames {
    /**
     * Returns the shown name of a content type.
     *
     * @param type the content type
     * @return the name
     */
    @NotNull String getName(@NotNull ContentType type);
}
