package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.ProductionQueuePanel;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Tests the engine default game scene: the camera's start, the production queue panel's cancel, the HUD's refusal feedback and the options of
 * the game menu.
 */
final class StandardGameSceneTest {
    private static final int GOLD = 500;
    private static final int QUEUED_KEEPERS = 2;
    private static final float HALF = 2;
    private static final @NotNull String GOLD_REFUSAL = "Not enough gold.";

    private static boolean isShown(@NotNull Camera camera, float x, float y) {
        return x >= camera.getShownX() && x < camera.getShownX() + camera.getShownWidth() &&
               y >= camera.getShownY() && y < camera.getShownY() + camera.getShownHeight();
    }

    /**
     * Finds the middle of a filled slot of the queue panel in the HUD's queue region; fails if the panel shows no such slot.
     *
     * @param screen the screen whose HUD hosts the panel
     * @param panel  the panel
     * @param slot   the slot index
     * @return the logical x and y of the slot's middle
     */
    private static float @NotNull [] findSlot(@NotNull GameScreen screen, @NotNull ProductionQueuePanel panel, int slot) {
        Widget region = screen.getHud().getQueueRegion();
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, -1, -1};

        for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
            for (float x = region.getLeft(); x < region.getLeft() + region.getWidth(); x++) {
                if (panel.findSlotAt(x, y) == slot) {
                    box[0] = Math.min(box[0], x);
                    box[1] = Math.min(box[1], y);
                    box[2] = Math.max(box[2], x);
                    box[3] = Math.max(box[3], y);
                }
            }
        }

        Assertions.assertTrue(box[2] >= 0, "slot " + slot + " is shown");

        return new float[]{(box[0] + box[2]) / HALF, (box[1] + box[3]) / HALF};
    }

    /**
     * Finds a point of a layer's widget in client coordinates; fails if no point of the layer presses the widget.
     *
     * @param layer  the layer
     * @param widget the widget
     * @return the logical x and y of the point
     */
    private static float @NotNull [] findWidget(@NotNull UiLayer layer, @NotNull Widget widget) {
        for (float y = 0; y < layer.getHeight(); y++) {
            for (float x = 0; x < layer.getWidth(); x++) {
                if (layer.findWidgetAt(x, y) == widget) {
                    return new float[]{layer.getX() + x, layer.getY() + y};
                }
            }
        }

        return Assertions.fail("The widget " + widget.getId() + " takes no press.");
    }

    private static @NotNull UnitType findDepotType(@NotNull SkirmishScenario content, int slot) {
        return slot == GameSceneScenario.PERSON_SLOT ? content.getKeep() : content.getLodge();
    }

    private static void select(@NotNull SessionScene scene, @NotNull Unit unit) {
        Assertions.assertInstanceOf(OrderedSelection.class, scene.getScreen().getSelection()).select(unit);
    }

    @ParameterizedTest
    @ValueSource(ints = {GameSceneScenario.PERSON_SLOT, GameSceneScenario.RAIDER_SLOT})
    void game_scene_starts_the_camera_on_the_resource_depot_of_the_local_player(int personSlot, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame(personSlot);
            SkirmishScenario content = scenario.getContent();
            int otherSlot = personSlot == GameSceneScenario.PERSON_SLOT ? GameSceneScenario.RAIDER_SLOT : GameSceneScenario.PERSON_SLOT;
            UnitView ownDepot = scene.getScreen().getView().getUnitView(scenario.findUnit(scene, personSlot, findDepotType(content, personSlot)));
            UnitView otherDepot = scene.getScreen().getView().getUnitView(scenario.findUnit(scene, otherSlot, findDepotType(content, otherSlot)));
            Camera camera = scene.getScreen().getCamera();

            Assertions.assertSame(scene.getSession().getGame().getPlayer(personSlot), scene.getScreen().getView().getLocalPlayer());
            Assertions.assertTrue(isShown(camera, ownDepot.getX(), ownDepot.getY()), "the person's depot is shown");
            Assertions.assertFalse(isShown(camera, otherDepot.getX(), otherDepot.getY()), "the other player's depot is not shown");
            Assertions.assertFalse(isShown(camera, camera.getMapWidth() / HALF, camera.getMapHeight() / HALF), "the camera left the middle");
        }
    }

    @Test
    void a_press_on_a_queue_slot_cancels_its_entry(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            SkirmishScenario content = scenario.getContent();
            Game game = scene.getSession().getGame();
            Player person = game.getPlayer(GameSceneScenario.PERSON_SLOT);
            ProductionSystem production = game.getSystem(ProductionSystem.KEY);
            Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, content.getKeep());

            game.getSystem(EconomySystem.KEY).setAmount(person, content.getGold(), GOLD);

            for (int entry = 0; entry < QUEUED_KEEPERS; entry++) {
                Assertions.assertTrue(production.enqueueUnit(keep, content.getKeeper()).isAllowed());
            }

            select(scene, keep);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            ProductionQueuePanel panel = Assertions.assertInstanceOf(ProductionQueuePanel.class, scene.getScreen().getHud().getQueueDisplay());
            float[] second = findSlot(scene.getScreen(), panel, 1);

            Assertions.assertNotNull(panel.getCancelAction(), "the panel cancels through the command card");

            scenario.click(second[0], second[1]);
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(QUEUED_KEEPERS - 1, production.getQueueLength(keep), "the pressed entry is cancelled");
            Assertions.assertTrue(scenario.getLook().getSounds().contains(ClientSound.CLICK), "the press clicks");
        }
    }

    @Test
    void a_refused_command_shows_its_message_and_plays_the_refusal_sound(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            SkirmishScenario content = scenario.getContent();
            Game game = scene.getSession().getGame();
            Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, content.getKeep());

            game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(GameSceneScenario.PERSON_SLOT), content.getGold(), 0);
            select(scene, keep);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            scenario.press(GameSceneScenario.KEEPER_KEY);

            Assertions.assertTrue(scenario.getMessages(scene).contains(GOLD_REFUSAL), "the refusal shows as a message");
            Assertions.assertEquals(ClientSound.REFUSAL, scenario.getLook().getSounds().getLast());
            Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        }
    }

    @Test
    void the_game_menu_opens_the_options_over_the_paused_game_and_closing_the_scene_closes_both(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();

            scenario.press(Key.ESCAPE);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            UiLayer menu = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(menu);
            Assertions.assertTrue(scene.getPacer().isPaused(), "the open menu pauses the game");

            float[] options = findWidget(menu, menu.getController().get(SessionScene.OPTIONS_ID, Widget.class));

            scenario.click(options[0], options[1]);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            UiLayer popup = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(popup);
            Assertions.assertNotSame(menu, popup, "the options open over the menu");
            Assertions.assertInstanceOf(ComboBox.class, popup.findWidget(MenuLayerUtils.FIRST_LIST_ID));
            Assertions.assertTrue(scenario.getClient().getLayers().contains(menu), "the menu stays open under the options");

            scene.close();

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "the closed scene closes the options");
            Assertions.assertFalse(scenario.getClient().getLayers().contains(menu), "the closed scene closes the menu");
        }
    }
}
