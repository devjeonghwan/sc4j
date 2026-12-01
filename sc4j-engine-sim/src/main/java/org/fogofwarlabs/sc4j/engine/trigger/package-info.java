/**
 * Defines the trigger framework: the trigger system that evaluates a game's map or mission logic in a tick phase, the {@link
 * org.fogofwarlabs.sc4j.engine.trigger.Trigger} with its lists of condition and action objects, the context they read with its optional timers
 * and messages services, the unit filter the unit conditions and actions share, and the standard trigger system. The engine conditions and
 * actions are in the {@code condition} and {@code action} subpackages; a game adds its own by implementing
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition} and {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerAction}.
 */
package org.fogofwarlabs.sc4j.engine.trigger;
