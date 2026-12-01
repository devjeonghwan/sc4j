package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests whether a verdict leaves its action attainable: allowed or refused only for now, as a client offers it.
 */
final class ActionVerdictTest {
    @Test
    void is_attainable_should_hold_for_refusals_only_for_now() {
        Assertions.assertTrue(ActionVerdict.ALLOWED.isAttainable());
        Assertions.assertTrue(ActionVerdict.QUEUE_FULL.isAttainable());
        Assertions.assertTrue(ActionVerdict.BUSY.isAttainable());
        Assertions.assertTrue(ActionVerdict.NOT_COMPLETE.isAttainable());
        Assertions.assertTrue(ActionVerdict.ofMissingResource(new ResourceKind(ContentId.of("test", "gold"))).isAttainable());
        Assertions.assertTrue(ActionVerdict.ofSite(PlacementVerdict.BLOCKED).isAttainable());
        Assertions.assertTrue(ActionVerdict.ofRequirement(new MissingUnitResult(new UnitType(ContentId.of("test", "hall")), 1)).isAttainable());
        Assertions.assertTrue(ActionVerdict.ofRequirement(StandardRequirementResult.MISSING_TECH).isAttainable());

        Assertions.assertFalse(ActionVerdict.NOT_OWNED.isAttainable());
        Assertions.assertFalse(ActionVerdict.UNSUPPORTED.isAttainable());
        Assertions.assertFalse(ActionVerdict.INVALID_TARGET.isAttainable());
        Assertions.assertFalse(ActionVerdict.ofRequirement(StandardRequirementResult.WRONG_ACTOR).isAttainable());
        Assertions.assertFalse(ActionVerdict.ofRequirement(StandardRequirementResult.UNAVAILABLE).isAttainable());
        Assertions.assertFalse(ActionVerdict.ofRequirement(StandardRequirementResult.ALREADY_RESEARCHED).isAttainable());
        Assertions.assertFalse(ActionVerdict.ofRequirement(StandardRequirementResult.MAXIMUM_LEVEL_REACHED).isAttainable());
    }
}
