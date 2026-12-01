/**
 * Holds the dialog resource model of the toolkit: a {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition} (read from a JSON
 * definition file, {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition#read}) is a tree of {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition}s (kind, bounds, text, picture and the game's own attributes) that a {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder} turns into the widgets of a {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.UiLayer}, each created by a {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactory} (the
 * engine's {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DefaultWidgetFactory}).
 */
package org.fogofwarlabs.sc4j.engine.client.ui.definition;
