/**
 * Holds dialog files as an optional data layer over the code-first toolkit. A
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormat} (the engine's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.JsonDialogFormat}, or a game's own format, chosen by a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormatRegistry}) reads a raw file into a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition}: a tree of
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition}s, each of an open
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind} (the engine's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKinds} and a game's own kinds, resolved by a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry}) with the values of the typed
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlProperty}s its kind declares. A
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder} creates each widget through its kind's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactory} and sets it up through the widget's code API; widgets know no
 * definition. Behaviour binds to the built widgets by id or name through the layer's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.DialogController}, as for widgets built in code.
 */
package org.fogofwarlabs.sc4j.engine.client.ui.definition;
