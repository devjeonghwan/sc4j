package org.fogofwarlabs.sc4j.engine.production;

/**
 * Says whether a site takes a building ({@link PlacementRules#checkSite}): the one answer that construction, the computer players and the
 * client's placement footprint share.
 */
public enum PlacementVerdict {
    /**
     * The building can be placed on the site.
     */
    PLACEABLE,
    /**
     * The terrain under the site does not take buildings.
     */
    NOT_BUILDABLE,
    /**
     * A unit that cannot be pushed aside stands on the site.
     */
    BLOCKED;

    /**
     * @return {@code true} if the building can be placed on the site, {@code false} otherwise
     */
    public boolean isPlaceable() {
        return this == PLACEABLE;
    }
}
