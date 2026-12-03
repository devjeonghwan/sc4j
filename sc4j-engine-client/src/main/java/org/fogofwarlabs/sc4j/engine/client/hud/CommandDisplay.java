package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fills the command card role of a HUD: shows the command buttons of the selection in a grid of cells and runs the enabled ones. A button that
 * names its cell ({@link CommandButton#hasCell}) shows there, the others take the free cells row by row, and the cells left stay empty, so a
 * game keeps its buttons in fixed places with gaps between them. The game screen sets the buttons (its own or those its
 * {@link CommandCardSource} creates for the cell count) and the layout sets the grid. The engine default is the {@link CommandCard}.
 */
public interface CommandDisplay extends HudPart {
    /**
     * @return a copy of the shown buttons in the order they were set
     */
    @NotNull List<@NotNull CommandButton> getButtons();

    /**
     * Sets the shown buttons: a button that names its cell shows there, the others take the free cells row by row.
     *
     * @param buttons the buttons; the ones without a cell in the order they take the free cells
     * @throws IllegalArgumentException if the buttons do not fit the grid: more buttons than cells, a cell outside the grid or two buttons in one
     *                                  cell
     */
    void setButtons(@NotNull List<@NotNull CommandButton> buttons);

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    int getCellCount();

    /**
     * Sets the grid of the buttons, for example from the HUD layout: the buttons keep their cells in the new grid, or are all dropped if they do
     * not all fit it.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    void setGrid(int columns, int rows);
}
