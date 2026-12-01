package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Describes one dialog: its name, its bounds on the screen and its top-level controls in drawing order. A {@link DialogBuilder} turns it into
 * a {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer} of widgets; {@link #read} reads one from a JSON definition file.
 */
public final class DialogDefinition {
    /**
     * Reads a dialog definition from a JSON definition file, a raw file of a provider ({@link ResourceTypes#FILE}): the dialog's bounds
     * ({@code x}, {@code y}, {@code width}, {@code height}) and its {@code controls}. A control has an {@code id} (unique in the dialog), a
     * {@code kind} (the {@link ControlKind} name in lower case with hyphens, for example {@code "list-box"}), its bounds relative to its parent,
     * and optionally a {@code text}, its {@code align}ment ({@code "left"}, {@code "center"} or {@code "right"}, by default left), an
     * {@code image} resource id, the mod's {@code attributes} (an object of strings, such as {@code "hotkey"}, {@code "default"} or
     * {@code "cancel"}) and its {@code children}.
     *
     * @param file the dialog definition file
     * @param name the dialog's id, its name for diagnostics
     * @return the dialog definition
     * @throws IOException if the contents are not JSON, a field, kind or alignment is unknown, or an id is used twice
     */
    public static @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name) throws IOException {
        return DialogDefinitionReader.read(file, name);
    }

    private static @Nullable ControlDefinition findControl(@NotNull List<@NotNull ControlDefinition> controls, int id) {
        for (ControlDefinition control : controls) {
            if (control.getId() == id) {
                return control;
            }

            ControlDefinition child = findControl(control.getChildren(), id);

            if (child != null) {
                return child;
            }
        }

        return null;
    }


    private final @NotNull String name;

    private final int x;
    private final int y;
    private final int width;
    private final int height;

    private final @NotNull List<@NotNull ControlDefinition> controls;

    /**
     * Creates a {@link DialogDefinition} instance.
     *
     * @param name     the dialog name, for diagnostics
     * @param x        the left edge on the screen, in pixels
     * @param y        the top edge on the screen, in pixels
     * @param width    the width in pixels, at least {@code 0}
     * @param height   the height in pixels, at least {@code 0}
     * @param controls the top-level controls in drawing order, copied
     * @throws IllegalArgumentException if a size is negative
     */
    public DialogDefinition(@NotNull String name, int x, int y, int width, int height, @NotNull List<@NotNull ControlDefinition> controls) {
        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("A dialog has no negative size: {0}x{1}", width, height);
        }

        this.name = name;

        this.x      = x;
        this.y      = y;
        this.width  = width;
        this.height = height;

        this.controls = List.copyOf(controls);
    }

    /**
     * @return the dialog name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the left edge on the screen, in pixels
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the top edge on the screen, in pixels
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the width in pixels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height in pixels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the top-level controls in drawing order, unmodifiable
     */
    public @NotNull List<@NotNull ControlDefinition> getControls() {
        return this.controls;
    }

    /**
     * Finds a control by its id, depth first in drawing order.
     *
     * @param id the control id
     * @return the first control with the id, or {@code null} if the dialog has none
     */
    public @Nullable ControlDefinition findControl(int id) {
        return findControl(this.controls, id);
    }
}
