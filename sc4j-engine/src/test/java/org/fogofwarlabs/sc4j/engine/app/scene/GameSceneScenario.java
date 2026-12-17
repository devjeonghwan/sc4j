package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.MessagePanel;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the engine default game and replay scenes offscreen on the engine-only skirmish content: games of the Twin Rocks map with the engine
 * commands, recorded in the engine replay format, under a look of one font that keeps the sounds it plays and trains the keeper on
 * {@link #KEEPER_KEY}. The person plays the wardens at slot {@value #PERSON_SLOT} against the raiders of a computer player at slot
 * {@value #RAIDER_SLOT}, or the raiders against the wardens.
 */
final class GameSceneScenario implements AutoCloseable {
    /**
     * The slot of the person, the first human slot of the setup, and of the wardens.
     */
    static final int PERSON_SLOT = 0;
    /**
     * The slot of the raiders, a computer player unless the person plays them.
     */
    static final int RAIDER_SLOT = 1;
    /**
     * The key of the keeper's command card button.
     */
    static final @NotNull Key KEEPER_KEY = Key.K;
    /**
     * The duration of one tick of the games in milliseconds.
     */
    static final long TICK_MILLISECONDS = 50;

    private static final int NEUTRAL_SLOT = 2;
    private static final int SCOUT_SLOT = 3;
    private static final long SEED = 0x5C4A_2026_1217L;

    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "scenes";
    private static final @NotNull String MOD_VERSION = "1.0.0";
    private static final int DIGEST_LENGTH = 32;

    /**
     * Creates the games of the skirmish content on its one map.
     */
    private static final class SkirmishGames implements ModGames {
        private final @NotNull SkirmishScenario content;
        private final @NotNull MapReference map;

        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<CommandType<?>> commands;
        private final @NotNull GameSetupCodec setupCodec;

        private SkirmishGames(@NotNull SkirmishScenario content, @NotNull MapModel model, byte @NotNull [] contents) {
            this.content = content;
            this.map     = new MapReference(model.getName(), contents.length, contents);

            this.definition = content.createDefinition(model).build();
            this.commands   = new StandardCommands.Builder().build().getRegistry();
            this.setupCodec = new GameSetupCodec(List.of(content.getWardens(), content.getRaiders()), List.of());
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(this.map);
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            return this.setupCodec;
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            return Game.create(this.definition, setup);
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return this.commands;
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            return this.createSetup(ControllerKind.COMPUTER, ControllerKind.COMPUTER, seed);
        }

        private @NotNull GameSetup createSetup(@NotNull ControllerKind wardens, @NotNull ControllerKind raiders, long seed) {
            return new GameSetup.Builder(this.map)
                    .addPlayer(new PlayerSlot(PERSON_SLOT, wardens, PERSON_SLOT, PERSON_SLOT, this.content.getWardens()))
                    .addPlayer(new PlayerSlot(RAIDER_SLOT, raiders, RAIDER_SLOT, RAIDER_SLOT, this.content.getRaiders()))
                    .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, NEUTRAL_SLOT, NEUTRAL_SLOT, null))
                    .addPlayer(new PlayerSlot(SCOUT_SLOT, wardens, PERSON_SLOT, SCOUT_SLOT, this.content.getWardens()))
                    .setSeed(seed)
                    .build();
        }
    }

    /**
     * Looks like the default scenes with one font, trains the keeper on {@link #KEEPER_KEY} and keeps the sounds it plays.
     */
    static final class RecordingLook implements ClientLook {
        private final @NotNull Font font;
        private final @NotNull UnitType keeper;

        private final @NotNull List<@NotNull ClientSound> sounds;

        private RecordingLook(@NotNull Font font, @NotNull UnitType keeper) {
            this.font   = font;
            this.keeper = keeper;

            this.sounds = new ArrayList<>();
        }

        /**
         * @return the played sounds in playing order
         */
        @NotNull List<@NotNull ClientSound> getSounds() {
            return this.sounds;
        }

        @Override
        public @NotNull Font getFont() {
            return this.font;
        }

        @Override
        public @NotNull CommandHotkeys createHotkeys() {
            CommandHotkeys hotkeys = CommandCardUtils.createHotkeys();

            hotkeys.setHotkey(this.keeper, Hotkey.of(KEEPER_KEY));

            return hotkeys;
        }

        @Override
        public void play(@NotNull ClientSound sound) {
            this.sounds.add(sound);
        }

        @Override
        public void close() {
            // The scenario closes the font.
        }
    }

    private final @NotNull SkirmishScenario content;
    private final @NotNull SkirmishGames games;

    private final @NotNull ModHost host;
    private final @NotNull BitmapFont font;
    private final @NotNull SceneClient client;
    private final @NotNull RecordingLook look;
    private final @NotNull StandardClient standard;

    /**
     * Creates a {@link GameSceneScenario} instance: boots the test mod with the engine replay format in a folder and opens an offscreen client
     * with the shared services of the default scenes over the skirmish games.
     *
     * @param storage the folder of the test install; the replays of its games are stored in it
     * @throws IOException  if the map cannot be read or the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    GameSceneScenario(@NotNull Path storage) throws IOException, ModException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        SkirmishScenario skirmish = new SkirmishScenario();
        MapModel map = new JsonMapLoader(skirmish.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        SkirmishGames created = new SkirmishGames(skirmish, map, contents);
        SessionIdentity identity = SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(MOD_VERSION), new byte[DIGEST_LENGTH],
                                                      new byte[DIGEST_LENGTH]);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        this.content = skirmish;
        this.games   = created;

        this.host     = ClientLaunchScenario.openHost(storage, List.of(new EngineReplayFormat(identity, created.commands, created.setupCodec)));
        this.font     = ClientLaunchScenario.createFont(canvas);
        this.client   = ClientLaunchScenario.createClient(this.host, canvas);
        this.look     = new RecordingLook(this.font, skirmish.getKeeper());
        this.standard = new StandardClient(this.client, created, this.look);
    }

    /**
     * @return the skirmish content
     */
    @NotNull SkirmishScenario getContent() {
        return this.content;
    }

    /**
     * @return the offscreen client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the look of the default scenes
     */
    @NotNull RecordingLook getLook() {
        return this.look;
    }

    /**
     * @return the shared services of the default scenes
     */
    @NotNull StandardClient getStandard() {
        return this.standard;
    }

    /**
     * @return the mod's replay folder
     */
    @NotNull Path getReplaysDirectory() {
        return this.host.getRun().getContext().getFiles().getReplaysDirectory();
    }


    /**
     * Starts the client on the game scene of the person playing the wardens at slot {@value #PERSON_SLOT}.
     *
     * @return the open game scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardGameScene startGame() throws IOException, ModException {
        return this.startGame(PERSON_SLOT);
    }

    /**
     * Starts the client on the game scene of the person's setup and runs its first frame and the frame of its first tick, which shows the
     * person's units. The person plays the wardens at slot {@value #PERSON_SLOT} or the raiders at slot {@value #RAIDER_SLOT}; the other
     * faction is a computer player.
     *
     * @param personSlot the person's slot, {@value #PERSON_SLOT} or {@value #RAIDER_SLOT}
     * @return the open game scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardGameScene startGame(int personSlot) throws IOException, ModException {
        ControllerKind wardens = personSlot == PERSON_SLOT ? ControllerKind.HUMAN : ControllerKind.COMPUTER;
        ControllerKind raiders = personSlot == RAIDER_SLOT ? ControllerKind.HUMAN : ControllerKind.COMPUTER;
        StandardGameScene scene = new StandardGameScene(this.standard, this.games.createSetup(wardens, raiders, SEED));

        this.client.start(started -> scene);
        this.runFrame(0);
        this.runFrame(TICK_MILLISECONDS);

        return scene;
    }

    /**
     * Starts the client on the replay scene of a replay file and runs its first frame.
     *
     * @param file the replay file
     * @return the open replay scene
     * @throws IOException  if the replay cannot be read or the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardReplayScene startReplay(@NotNull Path file) throws IOException, ModException {
        StandardReplayScene scene = new StandardReplayScene(this.standard, file);

        this.client.start(started -> scene);
        this.runFrame(0);

        return scene;
    }

    /**
     * Runs a frame of the client at a client time.
     *
     * @param time the client time in milliseconds
     * @throws IOException if the frame cannot be drawn
     */
    void runFrame(long time) throws IOException {
        this.client.runFrame(time, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
    }

    /**
     * Presses and releases the left pointer button at a point.
     *
     * @param x the logical x
     * @param y the logical y
     */
    void click(float x, float y) {
        this.client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        this.client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    /**
     * Presses and releases a key.
     *
     * @param key the key
     */
    void press(@NotNull Key key) {
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    /**
     * Types a line into the console of a session scene: Enter opens it, the characters fill it and Enter submits it.
     *
     * @param line the line
     */
    void typeLine(@NotNull String line) {
        this.press(Key.ENTER);
        line.codePoints().forEach(codePoint -> this.client.handleInput(InputEvent.createCharacterTyped(codePoint)));
        this.press(Key.ENTER);
    }

    /**
     * Returns the message lines of a session scene's console.
     *
     * @param scene the open scene
     * @return the lines, the oldest first
     */
    @NotNull List<@NotNull String> getMessages(@NotNull SessionScene scene) {
        MessagePanel messages = Assertions.assertInstanceOf(MessagePanel.class, scene.getScreen().getHud().getMessageDisplay());

        return messages.getConsole().getLines();
    }

    /**
     * Finds the first unit of a type that a player owns in a scene's view; fails if there is none.
     *
     * @param scene the open scene
     * @param slot  the player's slot
     * @param type  the unit type
     * @return the unit
     */
    @NotNull Unit findUnit(@NotNull SessionScene scene, int slot, @NotNull UnitType type) {
        GameView view = scene.getScreen().getView();
        Player owner = scene.getSession().getGame().getPlayer(slot);

        for (Unit unit : view.getUnits()) {
            UnitView shown = view.getUnitView(unit);

            if (shown.getOwner() == owner && shown.getType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of slot " + slot + ".");
    }

    /**
     * Disposes resources: closes the shared services of the default scenes, the client, the font and the mod's host.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close,
                this.client::close,
                this.font::close,
                this.host::close
        );
    }
}
