package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests the engine HUD texts: every key has an English and a Korean text, and a refused verdict of the game's rules reads as the line of its
 * reason with the content's shown name filled in.
 */
final class HudTextTest {
    private static final @NotNull ContentNames NAMES = type -> type.getId().getName();
    private static final @NotNull ResourceKind GOLD = new ResourceKind(ContentId.of("test", "gold"));
    private static final @NotNull CapacityKind SUPPLY = new CapacityKind(ContentId.of("test", "supply"));
    private static final @NotNull UnitType BARRACKS = new UnitType(ContentId.of("test", "barracks"));

    @Test
    void every_text_has_an_english_and_a_korean_text() {
        for (HudText text : HudText.values()) {
            Assertions.assertFalse(text.get(Locale.ENGLISH).isBlank(), text.getTranslationKey());
            Assertions.assertFalse(text.get(Locale.KOREAN).isBlank(), text.getTranslationKey());
        }

        Assertions.assertEquals("hud.refusal_queue_full", HudText.REFUSAL_QUEUE_FULL.getTranslationKey());
        Assertions.assertEquals(HudText.REPLAY_PAUSE.get(Locale.ENGLISH), HudText.REPLAY_PAUSE.get(Locale.GERMAN), "English for other languages");
    }

    @Test
    void describe_should_name_the_reason_of_a_refused_verdict() {
        Assertions.assertEquals("Not enough gold", HudText.describe(ActionVerdict.ofMissingResource(GOLD), Locale.ENGLISH, NAMES));
        Assertions.assertEquals("Not enough supply", HudText.describe(ActionVerdict.ofMissingCapacity(SUPPLY), Locale.ENGLISH, NAMES));
        Assertions.assertEquals("Needs barracks", HudText.describe(ActionVerdict.ofRequirement(new MissingUnitResult(BARRACKS, 1)), Locale.ENGLISH, NAMES));
        Assertions.assertEquals("Not available yet",
                                HudText.describe(ActionVerdict.ofRequirement(StandardRequirementResult.MISSING_TECH), Locale.ENGLISH, NAMES));
        Assertions.assertEquals("Queue is full", HudText.describe(ActionVerdict.QUEUE_FULL, Locale.ENGLISH, NAMES));
        Assertions.assertEquals("Cannot build there", HudText.describe(ActionVerdict.ofSite(PlacementVerdict.BLOCKED), Locale.ENGLISH, NAMES));
        Assertions.assertEquals("gold 부족", HudText.describe(ActionVerdict.ofMissingResource(GOLD), Locale.KOREAN, NAMES));
        Assertions.assertEquals("Queue is full.", HudText.MESSAGE.format(Locale.ENGLISH, HudText.describe(ActionVerdict.QUEUE_FULL, Locale.ENGLISH, NAMES)));
    }
}
