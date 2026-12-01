package org.fogofwarlabs.sc4j.engine.map;

/**
 * Names an area of the world plane, in world units: where trigger conditions count units and trigger actions act, such as a location of a map.
 * The engine default is {@link RectangleRegion}; a game adds other shapes (a circle, a set of cells of the map's topology) by implementing it.
 * <p>
 * A region is immutable and allocates nothing in its queries, so a trigger may test it every tick.
 */
public interface WorldRegion {
    /**
     * Checks whether a point lies in the region.
     *
     * @param x the x coordinate
     * @param y the y coordinate
     * @return {@code true} if the point lies in the region, {@code false} otherwise
     */
    boolean contains(int x, int y);

    /**
     * @return the x coordinate of the point units are created at in the region, usually its centre
     */
    int getCenterX();

    /**
     * @return the y coordinate of the point units are created at in the region, usually its centre
     */
    int getCenterY();
}
