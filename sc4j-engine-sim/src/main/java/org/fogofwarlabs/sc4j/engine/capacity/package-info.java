/**
 * Defines the capacities of a game: open keys ({@link org.fogofwarlabs.sc4j.engine.capacity.CapacityKey}) that pools and systems declare for
 * their fixed-size storage, and their values ({@link org.fogofwarlabs.sc4j.engine.capacity.Capacities}), which the game definition sets and a
 * game setup may replace. Every entity kind has one; a system that keeps storage of its own, such as the queued orders or the paths, declares
 * its key as a constant.
 */
package org.fogofwarlabs.sc4j.engine.capacity;
