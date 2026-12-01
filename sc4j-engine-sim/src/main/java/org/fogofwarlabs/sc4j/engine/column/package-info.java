/**
 * Defines the typed columns that pools and content tables store their values in: per-entity values a mod adds to an engine entity kind, and
 * the values of each property of a content table.
 * <p>
 * A mod declares a {@link org.fogofwarlabs.sc4j.engine.column.ColumnKey} as a constant and registers it for an entity kind; when a game is
 * created, each pool creates one primitive array per registered column, indexed by the entity index, in registration order
 * ({@link org.fogofwarlabs.sc4j.engine.column.ColumnTable}). A content property creates its own column through its key, one value or a fixed
 * number of values per row. A system resolves its columns once, when it is attached, and keeps the typed column in a field; the hot path then
 * reads and writes plain arrays without lookup, boxing or allocation. A reference to another entity is stored in an
 * {@link org.fogofwarlabs.sc4j.engine.column.IntColumn} as the encoded reference of its pool, {@code 0} for none. The package depends on no
 * entity or content class, so both build on it.
 */
package org.fogofwarlabs.sc4j.engine.column;
