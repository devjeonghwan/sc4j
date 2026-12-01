/**
 * Holds the one UI toolkit of the engine. {@link org.fogofwarlabs.sc4j.engine.client.ui.Widget} is the single widget base and {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.Container} holds children laid out by a {@link org.fogofwarlabs.sc4j.engine.client.ui.Layout} ({@link
 * org.fogofwarlabs.sc4j.engine.client.ui.GridLayout}, {@link org.fogofwarlabs.sc4j.engine.client.ui.LinearLayout}, or their own bounds). The controls
 * are {@link org.fogofwarlabs.sc4j.engine.client.ui.Panel}, {@link org.fogofwarlabs.sc4j.engine.client.ui.Label}, {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.Button}, {@link org.fogofwarlabs.sc4j.engine.client.ui.CheckBox} (also option buttons), {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.ListBox}, {@link org.fogofwarlabs.sc4j.engine.client.ui.ComboBox}, {@link
 * org.fogofwarlabs.sc4j.engine.client.ui.TextInput} and {@link org.fogofwarlabs.sc4j.engine.client.ui.ScrollBar}, each over a model of {@code
 * ui.model}. A {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer} is the root of a widget tree (a dialog, a popup, the HUD) with its pointer,
 * focus, Enter, Escape and hotkeys; the {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack} is the one place of layering and modality, with
 * the pointer capture of the running drag.
 * <p>
 * The look is a theme ({@code ui.theme}): every widget class draws through the skin and the styles its theme gives under the widget's style
 * keys, so a game restyles everything without subclassing widgets. Dialog definitions ({@code ui.definition}) are one data source of the
 * toolkit beside widgets built in code.
 */
package org.fogofwarlabs.sc4j.engine.client.ui;
