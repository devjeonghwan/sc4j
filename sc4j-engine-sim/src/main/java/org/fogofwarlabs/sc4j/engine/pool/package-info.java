/**
 * Defines the pool capacities of a game: open keys ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey}) that pools and systems declare
 * for their fixed-size storage, and their values ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacities}), which the game definition sets and
 * a game setup may replace. Every entity kind has one; a system that keeps a pool of its own, such as the queued orders of the standard order
 * system, declares its key as a constant. A pool capacity is a storage size, not a capacity kind of the content
 * ({@link org.fogofwarlabs.sc4j.engine.content.type.CapacityKind}) that units provide and use.
 */
package org.fogofwarlabs.sc4j.engine.pool;
