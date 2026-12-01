package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds a projectile's motion profile to the frames of its sprite sheet and to the effect its impact shows: the sheet is a grid of facing rows
 * (row {@code r} of {@code n} shows the screen direction {@code r * 256 / n}, row {@code 0} up and clockwise) whose columns the flight steps
 * through every {@link #getStepTicks()} ticks; the impact sheet's frames play once, one every {@link #getImpactStepTicks()} ticks,
 * where the flight ended. The sheet's anchor is the projectile's ground position. Either sheet may have detail sheets ({@link DetailSet}),
 * drawn like those of a {@link UnitSprite}.
 */
public final class ProjectileSprite {
    private static final int HALF = 2;

    private final @NotNull DetailSet<SpriteSheet> sheets;
    private final int rowCount;
    private final int columnCount;
    private final int stepTicks;

    private final @Nullable DetailSet<SpriteSheet> impactSheets;
    private final int impactStepTicks;

    /**
     * Creates a {@link ProjectileSprite} instance.
     *
     * @param sheets          the sheet of the flight with its detail sheets
     * @param rows            the facing rows of the sheet
     * @param stepTicks       the ticks each column of the flight shows, at least {@code 1}
     * @param impactSheets    the sheet of the impact effect with its detail sheets, or {@code null} for none
     * @param impactStepTicks the ticks each frame of the impact shows, at least {@code 1}
     * @throws IllegalArgumentException if the rows do not divide the sheet's frames or a step is below {@code 1}
     */
    public ProjectileSprite(@NotNull DetailSet<SpriteSheet> sheets, int rows, int stepTicks,
                            @Nullable DetailSet<SpriteSheet> impactSheets, int impactStepTicks) {
        SpriteSheet sheet = sheets.getResource();

        if (rows < 1 || sheet.getFrameCount() % rows != 0 || sheet.getFrameCount() == 0 || stepTicks < 1 || impactStepTicks < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid projectile sprite: {0} frames in {1} rows, steps {2} and {3}",
                                                         sheet.getFrameCount(), rows, stepTicks, impactStepTicks);
        }

        this.sheets      = sheets;
        this.rowCount    = rows;
        this.columnCount = sheet.getFrameCount() / rows;
        this.stepTicks   = stepTicks;

        this.impactSheets    = impactSheets;
        this.impactStepTicks = impactStepTicks;
    }

    /**
     * @return the sheet of the flight, at its own size
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheets.getResource();
    }

    /**
     * @return the sheet of the flight with its detail sheets
     */
    public @NotNull DetailSet<SpriteSheet> getSheets() {
        return this.sheets;
    }

    /**
     * @return the ticks each column of the flight shows
     */
    public int getStepTicks() {
        return this.stepTicks;
    }

    /**
     * @return the sheet of the impact effect at its own size, or {@code null} for none
     */
    public @Nullable SpriteSheet getImpactSheet() {
        DetailSet<SpriteSheet> impact = this.impactSheets;

        return impact != null ? impact.getResource() : null;
    }

    /**
     * @return the sheet of the impact effect with its detail sheets, or {@code null} for none
     */
    public @Nullable DetailSet<SpriteSheet> getImpactSheets() {
        return this.impactSheets;
    }

    /**
     * @return the ticks each frame of the impact shows
     */
    public int getImpactStepTicks() {
        return this.impactStepTicks;
    }


    /**
     * Selects the frame of the flight's sheet.
     *
     * @param screenDirection the projectile's heading on the screen, in {@value WorldProjection#DIRECTION_COUNT} directions, {@code 0} up and clockwise
     * @param gameTime        the game time in ticks, the clock of the columns
     * @return the frame index in the sheet
     */
    public int selectFrame(int screenDirection, int gameTime) {
        int sector = WorldProjection.DIRECTION_COUNT / this.rowCount;
        int row = Math.floorMod(screenDirection + sector / HALF, WorldProjection.DIRECTION_COUNT) / sector;
        int column = Math.floorMod(gameTime / this.stepTicks, this.columnCount);

        return Math.min(row, this.rowCount - 1) * this.columnCount + column;
    }

    /**
     * Selects the frame of the impact effect.
     *
     * @param elapsedTicks the ticks since the flight ended
     * @return the frame index in the impact sheet, or {@code -1} once the effect played or without impact sheet
     */
    public int selectImpactFrame(int elapsedTicks) {
        SpriteSheet impact = this.getImpactSheet();
        int frameIndex = elapsedTicks / this.impactStepTicks;

        return impact == null || elapsedTicks < 0 || frameIndex >= impact.getFrameCount() ? -1 : frameIndex;
    }
}
