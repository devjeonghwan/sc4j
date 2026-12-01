package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionBox;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the cursor context of a game screen's pointer, the engine default {@link CursorResolver}: the scroll direction of the camera scroll's
 * edge (not during a selection drag); over the minimap, the target cursor while an action waits, else the normal one; over the other HUD widgets
 * the normal one; while a building waits for its site, whether the game's placement rules take the pointed site; while another action waits,
 * the target cursor; else the hovered unit the local player sees, as friend (the player or an ally by the game's relations), enemy or neutral
 * (a neutral controller), or the normal cursor. A screen without pointer position or without local player (a replay) hovers nothing.
 */
public final class StandardCursorResolver implements CursorResolver {
    private final @NotNull GameView view;
    private final @NotNull ScreenInput input;
    private final @NotNull CameraScroll scroll;
    private final @NotNull SelectionBox box;
    private final @NotNull WorldPicker picker;
    private final @NotNull HudLayer hud;
    private final @NotNull PlacementLayer placement;
    private final @NotNull CommandIssuer issuer;

    /**
     * Creates a {@link StandardCursorResolver} instance.
     *
     * @param view       the game view
     * @param input      the screen's input route, which keeps the pointer position
     * @param scroll     the camera scroll, whose edge gives the scroll cursors
     * @param box        the selection box, whose drag hides the scroll cursors
     * @param picker     the picker of the unit under the pointer
     * @param hud        the HUD layer
     * @param placement  the placement layer
     * @param issuer the issuer, whose pending action asks for the target cursor
     */
    public StandardCursorResolver(@NotNull GameView view, @NotNull ScreenInput input, @NotNull CameraScroll scroll, @NotNull SelectionBox box,
                                  @NotNull WorldPicker picker, @NotNull HudLayer hud, @NotNull PlacementLayer placement,
                                  @NotNull CommandIssuer issuer) {
        this.view       = view;
        this.input      = input;
        this.scroll     = scroll;
        this.box        = box;
        this.picker     = picker;
        this.hud        = hud;
        this.placement  = placement;
        this.issuer = issuer;
    }


    /**
     * Finds the cursor context of the pointer.
     *
     * @return the cursor context
     */
    @Override
    public @NotNull CursorContext findContext() {
        float x = this.input.getPointerX();
        float y = this.input.getPointerY();
        CommandAction pending = this.issuer.getPendingAction();

        if (!this.input.hasPointer()) {
            return CursorContext.NORMAL;
        }

        if (!this.box.isDragging()) {
            CursorContext scrolling = CursorContext.ofScroll(this.scroll.getEdgeX(), this.scroll.getEdgeY());

            if (scrolling != null) {
                return scrolling;
            }
        }

        if (this.hud.getMinimap().isAt(x, y)) {
            return pending != null ? CursorContext.TARGET : CursorContext.NORMAL;
        }

        if (this.isOverHud(x, y)) {
            return CursorContext.NORMAL;
        }

        if (this.placement.isShown()) {
            this.placement.moveTo(x, y);

            return this.placement.isBuildable() ? CursorContext.PLACE : CursorContext.PLACE_INVALID;
        }

        if (pending != null) {
            return CursorContext.TARGET;
        }

        return this.findHoverContext(this.picker.pickUnit(x, y));
    }

    /**
     * Checks whether a position of the screen shows a HUD widget.
     *
     * @param x the logical column
     * @param y the logical row
     * @return {@code true} if a HUD widget is at the position, {@code false} otherwise
     */
    public boolean isOverHud(float x, float y) {
        return this.hud.findSolidAt(x, y) != null || this.hud.findWidgetAt(x, y) != null;
    }

    private @NotNull CursorContext findHoverContext(@Nullable Unit unit) {
        Player player = this.view.getLocalPlayer();
        Player owner = unit != null ? this.view.getUnitView(unit).getOwner() : null;

        if (player == null || owner == null) {
            return CursorContext.NORMAL;
        }

        if (this.view.getPlayerView(owner).getControllerKind() == ControllerKind.NEUTRAL) {
            return CursorContext.HOVER_NEUTRAL;
        }

        boolean friend = owner == player || this.view.getRelations().isAlly(player, owner);

        return friend ? CursorContext.HOVER_FRIEND : CursorContext.HOVER_ENEMY;
    }
}
