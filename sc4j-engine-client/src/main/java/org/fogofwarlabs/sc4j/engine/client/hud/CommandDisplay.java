package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fills the command card role of a HUD: shows the command buttons of the selection in a grid of cells and runs them. The game screen sets the
 * buttons (its own or those its {@link CommandCardSource} creates for the cell count) and the layout sets the grid. The engine default is the
 * {@link CommandCard}.
 */
public interface CommandDisplay extends HudPart {
    /**
     * @return a copy of the shown buttons in grid order
     */
    @NotNull List<@NotNull CommandButton> getButtons();

    /**
     * Sets the shown buttons, at most the grid's cells.
     *
     * @param buttons the buttons in grid order
     * @throws IllegalArgumentException if there are more buttons than cells
     */
    void setButtons(@NotNull List<@NotNull CommandButton> buttons);

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    int getCellCount();

    /**
     * Sets the grid of the buttons, for example from the HUD layout; the buttons of a smaller grid are dropped.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    void setGrid(int columns, int rows);
}
