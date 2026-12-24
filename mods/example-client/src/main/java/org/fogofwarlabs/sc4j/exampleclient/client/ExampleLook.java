package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.scene.ClientLook;
import org.fogofwarlabs.sc4j.engine.app.scene.GameWorld;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardLook;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Locale;

/**
 * Holds how the example's scenes and the engine scenes it shows look: the font of the engine default look ({@link StandardLook}), which also
 * holds the characters of the example's own texts, and the world of a game screen drawn as shapes ({@link ExampleWorld}).
 */
public final class ExampleLook implements ClientLook {
    private final @NotNull StandardLook standard;

    /**
     * Creates an {@link ExampleLook} instance: rasterizes its font for the engine texts and the given texts of a locale and uploads it to the
     * device.
     *
     * @param device the device of the canvas the scenes draw on
     * @param locale the run's locale
     * @param texts  the example's texts whose characters the font holds too
     */
    public ExampleLook(@NotNull GraphicsDevice device, @NotNull Locale locale, @NotNull Collection<@NotNull String> texts) {
        this.standard = new StandardLook.Builder(device, locale).setTexts(texts).build();
    }

    /**
     * @return the font of the menus and the HUD texts
     */
    @Override
    public @NotNull Font getFont() {
        return this.standard.getFont();
    }

    /**
     * Creates how a game screen shows a game's world.
     *
     * @param canvas the canvas the world draws on
     * @param view   the view of the shown game
     * @return the created {@link ExampleWorld} instance, closed by the screen
     */
    @Override
    public @NotNull GameWorld createWorld(@NotNull Canvas canvas, @NotNull GameView view) {
        return new ExampleWorld(canvas, view);
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    public void close() {
        this.standard.close();
    }
}
