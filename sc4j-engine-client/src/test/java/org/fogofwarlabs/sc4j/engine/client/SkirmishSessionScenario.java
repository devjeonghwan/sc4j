package org.fogofwarlabs.sc4j.engine.client;

import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Starts an engine-only client session of the skirmish map without installed game data: two engine default computer players (wardens and raiders), a
 * neutral player and the person of {@link #LOCAL_SLOT}, whose commands go through the session's local command queue.
 */
public final class SkirmishSessionScenario {
    /**
     * The slot of the local player, a person on the wardens' team.
     */
    public static final int LOCAL_SLOT = 3;
    /**
     * The team colours by colour index: blue, red, grey and teal.
     */
    public static final int @NotNull [] TEAM_COLORS = {0x2050E0, 0xE03020, 0xA0A0A0, 0x20C0C0};

    private static final long SEED = 0x5C4A_2026_1105L;

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull MapModel map;
    private final @NotNull GameSession session;
    private final @NotNull GameView view;

    /**
     * Creates a {@link SkirmishSessionScenario} instance: loads the map, creates the game, places the map's units and opens a local session
     * with the engine default view of the local player.
     *
     * @throws IOException if the map cannot be read
     */
    public SkirmishSessionScenario() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);

        this.scenario = new SkirmishScenario();
        this.map      = new JsonMapLoader(this.scenario.getUnitTypes(), this.scenario.getResourceKinds()).read(contents, MapTestResources.TWIN_ROCKS);

        StandardMapData data = this.map.requireModData(StandardMapData.class);
        GameSetup setup = new GameSetup.Builder(new MapReference(data.getName(), contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .addPlayer(new PlayerSlot(LOCAL_SLOT, ControllerKind.HUMAN, 0, LOCAL_SLOT, this.scenario.getWardens()))
                .setSeed(SEED)
                .build();
        Game game = Game.create(this.scenario.createDefinition(this.map.getTerrain(), data.getTriggers()).build(), setup);
        Player localPlayer = game.getPlayer(LOCAL_SLOT);

        this.scenario.prepare(game);
        MapPlacementUtils.placeUnits(game, this.map);
        this.session = SessionFactory.createLocal(game, localPlayer);
        this.view    = new StandardGameView(game, localPlayer, this.map.getTerrain(), this.scenario.getBounds(), StandardCombatSystem.FRACTION_BITS,
                                            this.scenario.getResourceKinds(), TEAM_COLORS);
    }

    /**
     * @return the skirmish content
     */
    public @NotNull SkirmishScenario getScenario() {
        return this.scenario;
    }

    /**
     * @return the loaded map
     */
    public @NotNull MapModel getMap() {
        return this.map;
    }

    /**
     * @return the local session
     */
    public @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * @return the engine default view of the game for the local player
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * Runs ticks of the session's game.
     *
     * @param ticks the number of ticks
     */
    public void runTicks(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            this.session.runTick();
        }
    }
}
