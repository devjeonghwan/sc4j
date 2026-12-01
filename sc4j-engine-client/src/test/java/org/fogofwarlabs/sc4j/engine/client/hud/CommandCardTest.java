package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.command.TrainAction;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.production.TrainUnitCommandType;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that the command card finds the icon of a button's action in its icon catalog: orders by their order type, production by the made
 * unit type.
 */
final class CommandCardTest {
    private static final int COMMAND_ID = 0;
    private static final int OPAQUE_YELLOW = 0xFFFFCC00;

    @Test
    void find_icon_should_map_orders_to_their_icons_and_production_to_the_unit_icon(@TempDir @NotNull Path folder) throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario scenario = skirmish.getScenario();
        Picture picture = new Picture(1, 1, PixelLayer.ofRgba(new int[]{OPAQUE_YELLOW}));

        Files.writeString(folder.resolve("pack.json"), "{\"format\": 1, \"namespace\": \"test\"}", StandardCharsets.UTF_8);

        try (PackAssets pack = PackAssets.open(folder);
             PictureRenderer renderer = new PictureRenderer(new ImageCanvas(1, 1), pack)) {
            IconCatalog icons = new IconCatalog(renderer);
            IssueOrderCommandType orders = new IssueOrderCommandType(COMMAND_ID, 0);

            icons.put(HudIcons.ORDER, scenario.getMove(), picture);
            icons.put(HudIcons.UNIT, scenario.getKeeper(), picture);

            OrderAction move = new OrderAction(skirmish.getSession().getGame(), orders, scenario.getMove(), true);
            OrderAction patrol = new OrderAction(skirmish.getSession().getGame(), orders, scenario.getPatrol(), true);
            TrainAction train = new TrainAction(skirmish.getSession().getGame(), new TrainUnitCommandType(COMMAND_ID), scenario.getKeeper());

            Assertions.assertSame(picture, CommandCard.findIcon(icons, move).getPicture());
            Assertions.assertNull(CommandCard.findIcon(icons, patrol));
            Assertions.assertSame(picture, CommandCard.findIcon(icons, train).getPicture());
            Assertions.assertThrows(IllegalStateException.class, () -> IconCatalog.createEmpty().put(HudIcons.UNIT, scenario.getKeeper(), picture),
                                    "a catalog without renderer takes no pictures");
        }
    }
}
