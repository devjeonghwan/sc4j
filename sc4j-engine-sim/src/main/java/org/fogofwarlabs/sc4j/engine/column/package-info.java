/**
 * Defines the typed columns that pools and content tables store per-slot values in: per-entity values a mod adds to an engine entity kind,
 * and per-type values a mod adds to a content table.
 * <p>
 * A mod declares a {@link org.fogofwarlabs.sc4j.engine.column.ColumnKey} as a constant and registers it for an entity kind or a content table.
 * When a game is created, each pool or table creates one primitive array per registered column, indexed by the entity or type index, in
 * registration order ({@link org.fogofwarlabs.sc4j.engine.column.ColumnTable}). A system resolves its columns once, when it is attached, and
 * keeps the typed column in a field; the hot path then reads and writes plain arrays without lookup, boxing or allocation. A reference to
 * another entity is stored in an {@link org.fogofwarlabs.sc4j.engine.column.IntColumn} as the encoded reference of its pool, {@code 0} for
 * none. The package depends on no entity or content class, so both build on it.
 */
package org.fogofwarlabs.sc4j.engine.column;
