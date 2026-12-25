package net.frank.explorertent.gametest;

import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.frank.explorertent.tent.ModTentBlocks;
import net.frank.explorertent.tent.ModTentItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Zelt bei Regen in einem echten Client, für den Blick auf Regensäulen und Spritzer, die der Server-Test nicht sieht.
 * Aufruf: ./gradlew runClientGameTest (ohne Bildschirm: xvfb-run -a ...). Screenshots unter
 * build/run/clientGameTest/screenshots, oder im Ordner aus der Umgebungsvariable TENT_SCREENSHOT_DIR.
 */
public class TentRainClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext game = context.worldBuilder().create()) {
            BlockPos anchor = game.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                return new BlockPos(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0), 0);
            });
            game.getServer()
                    .runCommand("fill -4 " + (anchor.getY() - 1) + " -4 4 " + (anchor.getY() - 1) + " 7 grass_block");
            game.getServer().runCommand("time set noon");
            game.getServer().runCommand("weather rain 100000");
            game.getConnection().waitForChunksRender();
            game.getServer().runOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                TentActions.place(player, anchor, Direction.SOUTH, new ItemStack(ModTentItems.EXPLORER_TENT));
                if (!server.overworld().getBlockState(anchor.south(2)).is(ModTentBlocks.TENT_SLEEPING_BAG)) {
                    throw new AssertionError("Zelt steht nicht");
                }
            });
            game.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(client -> client.gui.hud.toggle());
            // Der Regen blendet über rund 100 Ticks ein
            context.waitTicks(200);
            context.runOnClient(client -> {
                if (client.level.getRainLevel(1.0f) < 0.9f) throw new AssertionError("Es regnet nicht");
            });

            int y = anchor.getY();
            // Von außen, schräg vor dem Eingang
            shoot(context, game, "tent_rain_outside", -4.0, y + 1.5, -4.0, -38.0f, 18.0f);
            // Aus dem Eingang ins Zelt: innen darf kein Regen sein
            shoot(context, game, "tent_rain_inside", 0.5, y - 0.4, 0.3, 0.0f, 10.0f);
            // Von der Rückwand durch den Eingang hinaus: Regen erst hinter der Plane
            shoot(context, game, "tent_rain_looking_out", 0.5, y - 0.3, 3.6, 180.0f, 5.0f);
        }
    }

    /** Setzt die Zuschauer-Kamera (Füße; Augen 1,62 darüber) und nimmt ein Bild auf. */
    private static void shoot(
            ClientGameTestContext context,
            TestSingleplayerContext game,
            String name,
            double x,
            double y,
            double z,
            float yaw,
            float pitch) {
        game.getServer().runCommand("tp @a " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        context.waitTicks(20);
        game.getConnection().waitForChunksRender();
        TestScreenshotOptions options =
                TestScreenshotOptions.of(name).disableCounterPrefix().withSize(1280, 720);
        String dir = System.getenv("TENT_SCREENSHOT_DIR");
        if (dir != null) options.withDestinationDir(Path.of(dir));
        context.takeScreenshot(options);
    }
}
