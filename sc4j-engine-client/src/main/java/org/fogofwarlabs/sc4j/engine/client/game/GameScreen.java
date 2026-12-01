package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTranslator;
import org.fogofwarlabs.sc4j.engine.client.command.ConstructAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorController;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandCard;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandCardSource;
import org.fogofwarlabs.sc4j.engine.client.hud.ConsolePlate;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudListener;
import org.fogofwarlabs.sc4j.engine.client.hud.Minimap;
import org.fogofwarlabs.sc4j.engine.client.hud.ResourceBar;
import org.fogofwarlabs.sc4j.engine.client.hud.SelectionPanel;
import org.fogofwarlabs.sc4j.engine.client.hud.StandardHudLayout;
import org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ThemeTable;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FogLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.RallyLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.SelectionLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.UnitLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows a headless {@link GameSession} through its read-only {@link GameView} as the engine default in-game screen of an RTS client: a composition
 * root over small parts, each replaceable or reachable without subclassing the screen.
 * <ul>
 *     <li>Camera: the {@link Camera} of the mod's {@link WorldProjection} over the whole framebuffer, moved by the arrow keys and the screen edges
 *     ({@link CameraDriver}); camera extras are slash commands ({@link #registerCommands}).</li>
 *     <li>Selection: the local player's selection, picker and selection box ({@link ScreenSelection}).</li>
 *     <li>Command translation: the {@link CommandTranslator} of the local player (none issues in a replay) with the screen's target picker (the
 *     minimap's map position, nothing on the HUD, the snapped site of a building that waits for its site, else the world view's target).</li>
 *     <li>World layers: the {@link WorldView} of the mod's terrain and unit layers (by default the colour {@link TerrainLayer} and the footprint
 *     {@link UnitLayer}), the selection, the rally points of the selection ({@link RallyLayer}), the placement footprint ({@link PlacementLayer})
 *     and the fog, over the screen's backdrop where no map lies ({@link #setBackdrop}, by default black).</li>
 *     <li>HUD layer: one {@link HudLayer} of toolkit widgets drawn over the world, placed by its {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayout}
 *     ({@link StandardHudLayout} by default, {@link HudLayer#setHudLayout}) and drawn in one {@link Theme} ({@link #setTheme}) or the theme a
 *     {@link ThemeTable} chooses by the local (or viewed) player's faction ({@link #setThemes}), whose skins draw each widget's content. The command
 *     card shows the buttons the mod sets or its {@link CommandCardSource} creates for the selection.</li>
 *     <li>Minimap: the HUD's {@link Minimap}, which also picks targets and moves the camera.</li>
 *     <li>Notifications: the {@link HudListener} hears presses, selections, refusals and waiting producers ({@link ScreenNotices}).</li>
 *     <li>Input routing: {@link ScreenInput} hands an event, in this order, to the running drag of the client's {@link UiLayerStack} pointer
 *     capture, the arrow keys, the command translator (hotkeys, and pointer presses while an action waits for its target or the right button), the
 *     HUD layer and the selection box; a game adds its own handlers to the route.</li>
 *     <li>Cursor: with a {@link CursorController} ({@link #setCursor}) the screen shows the cursor its {@link CursorResolver} finds.</li>
 * </ul>
 * A network session ({@link GameSession#getNetworkSession()}) puts the {@link WaitingDialog} on the client's layer stack, a modal layer over the
 * centre of the world the HUD leaves free, while the session waits for overdue participants ({@link #getWaitingDialog}). A replay session has no
 * local player: its screen shows everything, issues nothing and gives the command card no room; the resource bar and the overview show the viewed
 * player ({@link #setViewedPlayer}).
 * <p>
 * Sizes, positions and pointer events are in the logical units of the canvas ({@link UiSurface}): {@link #draw} begins the canvas on the
 * frame's surface, and the caller hands {@link #handleInput} pointer positions in the same units ({@link UiSurface#toLogicalX},
 * {@link UiSurface#toLogicalY}), as the engine's scene client does for its scenes.
 */
public final class GameScreen implements AutoCloseable {
    private static final int CLEAR_COLOR = 0x000000FF;
    private static final float HALF = 2;

    private final @NotNull GameView view;
    private final @NotNull Canvas canvas;
    private final @NotNull UiLayerStack layers;
    private final @NotNull Font font;

    private final @NotNull CameraDriver cameraDriver;
    private final @NotNull ScreenSelection selection;
    private final @NotNull CommandTranslator translator;
    private final @NotNull PlacementLayer placement;
    private final @NotNull WorldView worldView;
    private final @NotNull HudLayer hud;
    private final @Nullable WaitingDialog waitingDialog;
    private final @NotNull ScreenNotices notices;
    private final @NotNull ScreenInput input;
    private final @NotNull CursorResolver cursorResolver;

    private @Nullable BoxStyle backdrop;
    private @Nullable ThemeTable themes;
    private @Nullable Theme appliedTheme;
    private @Nullable Player viewedPlayer;
    private @Nullable CursorController cursor;

    private @Nullable CommandCardSource commandCardSource;
    private final @NotNull List<@NotNull Unit> commandCardSelection;
    private final @NotNull List<@NotNull String> commandCardLabels;

    /**
     * Creates a {@link GameScreen} instance with the colour terrain layer and the footprint unit layer; it uploads nothing until it draws.
     *
     * @param session    the session it shows
     * @param view       the read-only view of the session's game
     * @param canvas     the canvas it draws on
     * @param layers     the client's layer stack, whose pointer capture holds the drags of the minimap and the selection box and which shows the
     *                   waiting dialog
     * @param font       the font of the HUD texts
     * @param projection the projection of the world view and the minimap
     * @param colors     the terrain colours of the world view and the minimap
     * @param names      the shown names of the content
     */
    public GameScreen(@NotNull GameSession session,
                      @NotNull GameView view,
                      @NotNull Canvas canvas,
                      @NotNull UiLayerStack layers,
                      @NotNull Font font,
                      @NotNull WorldProjection projection,
                      @NotNull TerrainColors colors,
                      @NotNull ContentNames names) {
        this(session, view, canvas, layers, font, projection, colors, new TerrainLayer(canvas, view, colors), new UnitLayer(canvas, view), names);
    }

    /**
     * Creates a {@link GameScreen} instance with the mod's terrain and unit layers; it uploads nothing until it draws. The caller closes layers
     * that hold resources.
     *
     * @param session      the session it shows
     * @param view         the read-only view of the session's game
     * @param canvas       the canvas it draws on
     * @param layers       the client's layer stack, whose pointer capture holds the drags of the minimap and the selection box and which shows
     *                     the waiting dialog
     * @param font         the font of the HUD texts
     * @param projection   the projection of the world view and the minimap
     * @param colors       the terrain colours of the minimap
     * @param terrainLayer the terrain layer of the world view, drawn first
     * @param unitLayer    the unit layer of the world view, drawn over the terrain
     * @param names        the shown names of the content
     */
    public GameScreen(@NotNull GameSession session,
                      @NotNull GameView view,
                      @NotNull Canvas canvas,
                      @NotNull UiLayerStack layers,
                      @NotNull Font font,
                      @NotNull WorldProjection projection,
                      @NotNull TerrainColors colors,
                      @NotNull WorldLayer terrainLayer,
                      @NotNull WorldLayer unitLayer,
                      @NotNull ContentNames names) {
        Player player = session.getLocalPlayer();
        NetworkSession network = session.getNetworkSession();
        PointerCapture capture = layers.getPointerCapture();
        Theme theme = Theme.builder().set(Widget.FONT, font).build();
        Camera camera = new Camera(projection, view.getMapWidth(), view.getMapHeight());

        this.view   = view;
        this.canvas = canvas;
        this.layers = layers;
        this.font   = font;

        this.cameraDriver   = new CameraDriver(camera);
        this.selection      = new ScreenSelection(view, camera, capture);
        this.translator     = new CommandTranslator(player, session.getCommandSink(), this.selection.getSelection(), new KeyBindingTable<>(),
                                                    this::pickTarget);
        this.placement      = new PlacementLayer(canvas, view, this.selection.getPicker());
        this.worldView      = new WorldView(List.of(terrainLayer,
                                                    unitLayer,
                                                    new SelectionLayer(canvas, view, this.selection.getSelection(), this.selection.getBox()),
                                                    new RallyLayer(canvas, view, this.selection.getSelection()),
                                                    this.placement,
                                                    new FogLayer(canvas, view)));
        this.hud            = new HudLayer(theme,
                                           new ConsolePlate(),
                                           new ResourceBar(view, font, names),
                                           new Minimap(view, camera, colors, capture),
                                           new SelectionPanel(view, this.selection.getSelection(), font, names),
                                           new CommandCard(this.translator, font, names, StandardHudLayout.COMMAND_COLUMNS, StandardHudLayout.COMMAND_ROWS));
        this.waitingDialog  = network != null ? new WaitingDialog(network, font, theme) : null;
        this.notices        = new ScreenNotices(view, this.hud, names);
        this.input          = new ScreenInput();
        this.cursorResolver = new CursorResolver(view, this.input, this.cameraDriver.getScroll(), this.selection.getBox(), this.selection.getPicker(),
                                                 this.hud, this.placement, this.translator);

        this.backdrop     = null;
        this.themes       = null;
        this.appliedTheme = null;
        this.viewedPlayer = null;
        this.cursor       = null;

        this.commandCardSource    = null;
        this.commandCardSelection = new ArrayList<>(ScreenSelection.DEFAULT_CAPACITY);
        this.commandCardLabels    = new ArrayList<>();

        this.translator.setRefusalListener(this.notices::reportRefusal);
        this.hud.setCommanding(player != null);
        this.hud.getController().bindAll().onActivated(widget -> this.notices.notePress());

        if (this.waitingDialog != null) {
            this.waitingDialog.getController().bindAll().onActivated(widget -> this.notices.reportPress());
        }

        this.input.addHandler(capture::handleInput);
        this.input.addHandler(event -> event.isKeyEvent() && this.cameraDriver.handleKey(event));
        this.input.addHandler(this::routeToTranslator);
        this.input.addHandler(this::routeToHud);
        this.input.addHandler(this.selection.getBox()::handleInput);
    }

    /**
     * @return the read-only view of the shown game
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the camera of the world view
     */
    public @NotNull Camera getCamera() {
        return this.cameraDriver.getCamera();
    }

    /**
     * @return the driver of the camera by the arrow keys and the screen edges, with its scroll and rate (for example for the game's scroll speed
     *         option)
     */
    public @NotNull CameraDriver getCameraDriver() {
        return this.cameraDriver;
    }

    /**
     * @return the local player's selection
     */
    public @NotNull OrderedSelection getSelection() {
        return this.selection.getSelection();
    }

    /**
     * @return the selection part: the selection, its picker and its selection box
     */
    public @NotNull ScreenSelection getScreenSelection() {
        return this.selection;
    }

    /**
     * @return the translator of the local player's input into commands
     */
    public @NotNull CommandTranslator getTranslator() {
        return this.translator;
    }

    /**
     * @return the world view: the ordered world layers the screen draws through the camera
     */
    public @NotNull WorldView getWorldView() {
        return this.worldView;
    }

    /**
     * @return the placement footprint of the world view, which follows the pointer while it is shown
     */
    public @NotNull PlacementLayer getPlacement() {
        return this.placement;
    }

    /**
     * @return the HUD layer, which the screen draws over the world: its widgets, layout and theme
     */
    public @NotNull HudLayer getHud() {
        return this.hud;
    }

    /**
     * @return the network waiting dialog of a session over a lockstep session, or {@code null} for a local game or a replay
     */
    public @Nullable WaitingDialog getWaitingDialog() {
        return this.waitingDialog;
    }

    /**
     * @return the notifications of the HUD's listener
     */
    public @NotNull ScreenNotices getNotices() {
        return this.notices;
    }

    /**
     * @return the input route of the screen, to which a game adds its own handlers
     */
    public @NotNull ScreenInput getInput() {
        return this.input;
    }

    /**
     * @return the finder of the pointer's cursor context
     */
    public @NotNull CursorResolver getCursorResolver() {
        return this.cursorResolver;
    }

    /**
     * @return the box drawn over the whole screen under the world view, or {@code null} for black
     */
    public @Nullable BoxStyle getBackdrop() {
        return this.backdrop;
    }

    /**
     * Sets the box drawn over the whole screen under the world view: what shows beyond the map's edge, for example a dark seamless texture.
     *
     * @param backdrop the box, or {@code null} for black
     */
    public void setBackdrop(@Nullable BoxStyle backdrop) {
        this.backdrop = backdrop;
    }

    /**
     * Sets the player whose resources and capacities the resource bar and whose forces the selection panel show while the session has no local
     * player (a replay or an observer); with a theme table ({@link #setThemes}) the HUD wears the theme of the viewed player's faction.
     *
     * @param player the player, or {@code null} for an empty resource bar
     * @param name   the player's shown name, drawn at the bar's left edge
     */
    public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
        ThemeTable table = this.themes;

        this.viewedPlayer = player;
        this.hud.getResourceBar().setViewedPlayer(player, name);
        this.hud.getSelectionPanel().setOverviewPlayer(player);

        if (table != null) {
            this.applyTheme(this.findTheme(table));
        }
    }

    /**
     * Sets the command card's buttons and the action of a right press on the map, for example move.
     *
     * @param buttons       the buttons in grid order
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommands(@NotNull List<@NotNull CommandButton> buttons, @Nullable CommandAction defaultAction) {
        this.hud.getCommandCard().setButtons(buttons);
        this.translator.setDefaultAction(defaultAction);
    }

    /**
     * Sets the source of the command card's buttons and the action of a right press on the map: from then on the screen asks the source for
     * the buttons of the local player's selection at every update and shows them when they changed.
     *
     * @param source        the source, or {@code null} to keep the buttons set with {@link #setCommands}
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommandCardSource(@Nullable CommandCardSource source, @Nullable CommandAction defaultAction) {
        this.commandCardSource = source;
        this.commandCardSelection.clear();
        this.commandCardLabels.clear();
        this.translator.setDefaultAction(defaultAction);
        this.hud.getCommandCard().setButtons(List.of());
    }

    /**
     * Sets the theme of the HUD and the waiting dialog, from then on regardless of the local player's faction. A theme without a font takes the
     * screen's font.
     *
     * @param theme the theme
     */
    public void setTheme(@NotNull Theme theme) {
        this.themes = null;
        this.applyTheme(theme);
    }

    /**
     * Sets the table that chooses the HUD theme by the local player's faction; the screen applies its choice now and at every update, so a replay
     * or an observer without local player shows the theme of the viewed player's faction ({@link #setViewedPlayer}), or the table's default
     * theme while no player is viewed. A theme without a font takes the screen's font.
     *
     * @param themes the theme table
     */
    public void setThemes(@NotNull ThemeTable themes) {
        this.themes = themes;
        this.applyTheme(this.findTheme(themes));
    }

    /**
     * Sets the controller of the window's pointer: from then on every update shows the cursor of the screen's cursor context.
     *
     * @param cursor the controller, or {@code null} to leave the pointer alone
     */
    public void setCursor(@Nullable CursorController cursor) {
        this.cursor = cursor;
    }

    /**
     * Sets the listener of the HUD's button presses, selections, refused actions and waiting producers, for example the mod's sounds and messages.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setListener(@Nullable HudListener listener) {
        this.notices.setListener(listener);
    }


    /**
     * Registers the screen's slash commands: the camera and camera scroll commands of the camera driver.
     *
     * @param registry the registry of the client's commands
     */
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        this.cameraDriver.createCommands().register(registry);
    }

    /**
     * Updates the screen for the time since the last frame: keeps the selection current, scrolls the camera, moves the minimap's pings on,
     * refreshes the command card from its source, tells the listener of a producer that starts waiting, shows the placement footprint while a
     * construction waits for its site, applies the theme of its theme table and shows the cursor of the cursor context.
     *
     * @param milliseconds the time since the last frame
     */
    public void update(long milliseconds) {
        Player player = this.view.getLocalPlayer();
        CommandAction pending = this.translator.getPendingAction();
        ThemeTable table = this.themes;
        CursorController controller = this.cursor;

        this.selection.update();
        this.cameraDriver.update(milliseconds, this.input.getPointerX(), this.input.getPointerY(), this.selection.getBox().isDragging());
        this.hud.getMinimap().update(milliseconds);
        this.updateCommandCard(player);
        this.notices.update();

        if (table != null) {
            this.applyTheme(this.findTheme(table));
        }

        if (pending instanceof ConstructAction construct) {
            if (this.placement.getType() != construct.getBuildingType()) {
                this.placement.show(construct.getBuildingType());
            }
        } else if (this.placement.isShown()) {
            this.placement.hide();
        }

        if (controller != null) {
            OrderType orderType = pending instanceof OrderAction order ? order.getOrderType() : null;

            controller.update(this.cursorResolver.findContext(), orderType);
        }
    }

    /**
     * Draws the screen into the framebuffer in the logical units of a surface: begins the canvas on the surface, draws the backdrop over the
     * whole framebuffer, the world view over all of it and the HUD over the world.
     *
     * @param surface the interface surface of the frame
     * @throws IOException if a world layer cannot read a resource it draws
     */
    public void draw(@NotNull UiSurface surface) throws IOException {
        this.canvas.begin(surface);

        try {
            this.drawContent(surface.getWidth(), surface.getHeight());
        } finally {
            this.canvas.end();
        }
    }

    /**
     * Draws the screen on a canvas that has begun, for a scene that draws more over it: lays the HUD out, places the waiting dialog, then draws the
     * backdrop over the whole canvas, the world view over all of it and the HUD over the world.
     *
     * @param width  the width of the canvas in logical units
     * @param height the height of the canvas in logical units
     * @throws IOException if a world layer cannot read a resource it draws
     */
    public void drawContent(int width, int height) throws IOException {
        BoxStyle shownBackdrop = this.backdrop;

        this.cameraDriver.getCamera().setScreenSize(width, height);
        this.hud.layOut(width, height);
        this.placeWaitingDialog(width);

        if (this.placement.isShown()) {
            this.placement.moveTo(this.input.getPointerX(), this.input.getPointerY());
        }

        if (shownBackdrop != null) {
            shownBackdrop.draw(this.canvas, 0, 0, width, height);
        } else {
            this.canvas.fillRectangle(0, 0, width, height, CLEAR_COLOR);
        }

        this.worldView.draw(this.cameraDriver.getCamera().getTransform());
        this.hud.draw(this.canvas);
    }

    /**
     * Handles an input event through the screen's input route ({@link ScreenInput}); a HUD button the event pressed is told to the listener after
     * the route unless its action was refused, and an event that changed the selection, while units are selected, tells the listener that units
     * were selected.
     *
     * @param event the event
     * @return {@code true} if a part of the screen took the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        OrderedSelection selected = this.selection.getSelection();
        int changes = selected.getChangeCount();

        this.notices.beginEvent();

        boolean taken = this.input.handleInput(event);

        this.notices.endEvent();

        if (selected.getChangeCount() != changes && !selected.isEmpty()) {
            this.notices.reportSelection(selected.getUnits());
        }

        return taken;
    }

    private void updateCommandCard(@Nullable Player player) {
        CommandCardSource source = this.commandCardSource;
        CommandCard card = this.hud.getCommandCard();

        if (source == null || player == null) {
            return;
        }

        List<Unit> units = this.selection.getSelection().getUnits();
        List<CommandButton> buttons = units.isEmpty() ? List.of() : source.createButtons(player, units, card.getCellCount());
        List<String> labels = new ArrayList<>(buttons.size());

        for (CommandButton button : buttons) {
            labels.add(button.getLabel());
        }

        if (units.equals(this.commandCardSelection) && labels.equals(this.commandCardLabels)) {
            return;
        }

        this.commandCardSelection.clear();
        this.commandCardSelection.addAll(units);
        this.commandCardLabels.clear();
        this.commandCardLabels.addAll(labels);
        card.setButtons(buttons);
    }

    private @NotNull Theme findTheme(@NotNull ThemeTable themes) {
        Player local = this.view.getLocalPlayer();
        Player player = local != null ? local : this.viewedPlayer;

        return themes.findTheme(player != null ? this.view.getPlayerView(player).getFaction() : null);
    }

    /**
     * Applies a theme to the HUD and the waiting dialog, with the screen's font where the theme has none; a theme applied already changes nothing.
     */
    private void applyTheme(@NotNull Theme theme) {
        WaitingDialog dialog = this.waitingDialog;

        if (this.appliedTheme == theme) {
            return;
        }

        Theme shown = theme.find(Widget.FONT) != null ? theme : theme.toBuilder().set(Widget.FONT, this.font).build();

        this.appliedTheme = theme;
        this.hud.setTheme(shown);

        if (dialog != null) {
            dialog.setTheme(shown);
        }
    }

    /**
     * Places the waiting dialog at the centre of the world the HUD leaves free and keeps it on the client's layer stack while the session waits.
     */
    private void placeWaitingDialog(int width) {
        WaitingDialog dialog = this.waitingDialog;

        if (dialog == null) {
            return;
        }

        dialog.placeAt(width / HALF, (this.hud.getViewTop() + this.hud.getViewBottom()) / HALF);

        if (dialog.isWaiting() == this.layers.contains(dialog)) {
            return;
        }

        if (dialog.isWaiting()) {
            this.layers.push(dialog);
        } else {
            this.layers.remove(dialog);
        }
    }

    /**
     * Hands an event to the translator: every key event, and a pointer press while an action waits for its target or of another button than the
     * left one; a translator action cancels a running selection box.
     */
    private boolean routeToTranslator(@NotNull InputEvent event) {
        boolean pointerPress = event.getType() == InputEvent.Type.BUTTON_PRESSED;
        boolean translated = this.translator.getPendingAction() != null || event.getButton() != PointerButton.LEFT;

        if ((event.isKeyEvent() || pointerPress && translated) && this.translator.handleInput(event)) {
            this.selection.getBox().cancel();

            return true;
        }

        return false;
    }

    /**
     * Hands a pointer event to the HUD: a pointer move updates the HUD's hover and goes on to the selection box; other pointer events and the
     * wheel end at a HUD widget. The HUD takes no keys: its keys are the translator's hotkeys.
     */
    private boolean routeToHud(@NotNull InputEvent event) {
        if (event.getType() == InputEvent.Type.POINTER_MOVED) {
            this.hud.handleInput(event);

            return false;
        }

        boolean pointer = event.isPointerEvent() || event.getType() == InputEvent.Type.WHEEL_SCROLLED;

        return pointer && this.hud.handleInput(event);
    }

    /**
     * Finds the target of a pointer position for the translator: the minimap's map position, nothing on the other HUD widgets, the snapped
     * site while the placement footprint is shown (nothing where the game's placement rules do not take it), else the world view's target.
     *
     * @param x the logical column
     * @param y the logical row
     * @return the target, or {@code null} if the position shows no map
     */
    private @Nullable CommandTarget pickTarget(float x, float y) {
        Minimap minimap = this.hud.getMinimap();

        if (minimap.isAt(x, y)) {
            return minimap.pick(x, y);
        }

        if (this.cursorResolver.isOverHud(x, y)) {
            return null;
        }

        if (this.placement.isShown()) {
            this.placement.moveTo(x, y);

            return this.placement.isBuildable() ? CommandTarget.at(this.placement.getCenterX(), this.placement.getCenterY()) : null;
        }

        return this.selection.getPicker().pick(x, y);
    }

    /**
     * Disposes resources: takes the waiting dialog off the layer stack and releases the minimap's uploaded image.
     */
    @Override
    public void close() {
        WaitingDialog dialog = this.waitingDialog;

        IgnoreException.execute(
                () -> {
                    if (dialog != null) {
                        this.layers.remove(dialog);
                    }
                },
                this.hud.getMinimap()::close
        );
    }
}
