package net.frank.explorertent.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.frank.explorertent.tent.ExplorerTentLogic;
import net.frank.explorertent.tent.ModTentBlocks;
import net.frank.explorertent.tent.ModTentItems;
import net.frank.explorertent.tent.TentCanvasBlock;
import net.frank.explorertent.tent.TentChestBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Das Zelt im laufenden Server. {@code skyAccess = true}: ohne Barriere-Decke über der Testzelle, die sonst selbst in
 * der Heightmap zählt. Die Heightmap-Prüfung verlangt Gleichheit und kann so von keiner Decke erfüllt werden.
 */
public class TentGameTest {

    private static final BlockPos ANCHOR = new BlockPos(3, 1, 3);

    @GameTest(skyAccess = true)
    public void rainStopsAtTheRoofFacingNorth(GameTestHelper helper) {
        checkRoofHeightmap(helper, Direction.NORTH);
    }

    @GameTest(skyAccess = true)
    public void rainStopsAtTheRoofFacingSouth(GameTestHelper helper) {
        checkRoofHeightmap(helper, Direction.SOUTH);
    }

    @GameTest(skyAccess = true)
    public void rainStopsAtTheRoofFacingEast(GameTestHelper helper) {
        checkRoofHeightmap(helper, Direction.EAST);
    }

    @GameTest(skyAccess = true)
    public void rainStopsAtTheRoofFacingWest(GameTestHelper helper) {
        checkRoofHeightmap(helper, Direction.WEST);
    }

    @GameTest(skyAccess = true)
    public void packingUpKeepsChestContentsAndColor(GameTestHelper helper) {
        ItemStack tent = new ItemStack(ModTentItems.EXPLORER_TENT);
        tent.set(DataComponents.DYED_COLOR, new DyedItemColor(ExplorerTentLogic.getColorRgb("red")));
        ServerPlayer player = placeTent(helper, Direction.NORTH, tent);
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Zelt-Item wurde beim Aufstellen nicht verbraucht");

        TentChestBlockEntity chest = chestOf(helper, Direction.NORTH);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        chest.setItem(26, new ItemStack(Items.APPLE));

        // Schleichen + Rechtsklick mit leerer Hand packt das Zelt ein
        player.setShiftKeyDown(true);
        TentActions.click(player, bagHead(helper, Direction.NORTH), ItemStack.EMPTY);

        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(7, 3, 7))) {
            helper.assertBlockPresent(Blocks.AIR, pos);
        }
        ItemStack packed = ItemStack.EMPTY;
        for (ItemStack stack : player.getInventory()) {
            if (stack.is(ModTentItems.EXPLORER_TENT)) packed = stack;
        }
        helper.assertTrue(!packed.isEmpty(), "Zelt liegt nach dem Einpacken nicht im Inventar");
        DyedItemColor color = packed.get(DataComponents.DYED_COLOR);
        helper.assertValueEqual(
                color == null ? -1 : color.rgb(), ExplorerTentLogic.getColorRgb("red"), "Farbe des Zelts");
        helper.assertEntityNotPresent(EntityTypes.ITEM);

        // Erneut aufgestellt liegt der Inhalt wieder an denselben Plätzen
        player.setShiftKeyDown(false);
        player.getInventory().clearContent();
        TentActions.place(player, helper.absolutePos(ANCHOR), Direction.NORTH, packed);
        TentChestBlockEntity restored = chestOf(helper, Direction.NORTH);
        helper.assertValueEqual(restored.getItem(0).getCount(), 3, "Diamanten in Fach 0");
        helper.assertTrue(restored.getItem(0).is(Items.DIAMOND), "Fach 0 enthält keine Diamanten");
        helper.assertTrue(restored.getItem(26).is(Items.APPLE), "Fach 26 enthält keinen Apfel");

        leave(helper, player);
    }

    @GameTest(skyAccess = true)
    public void sleepingInTheTentKeepsTheSpawnPoint(GameTestHelper helper) {
        ServerPlayer player = placeTent(helper, Direction.NORTH, new ItemStack(ModTentItems.EXPLORER_TENT));
        helper.setTime(18000);
        ServerPlayer.RespawnConfig before = player.getRespawnConfig();
        BlockPos head = bagHead(helper, Direction.NORTH);
        player.snapTo(head.getX() + 0.5, head.getY(), head.getZ() + 0.5);

        // Die Uhrzeit wirkt erst ab dem nächsten Tick auf die Bettregel
        helper.runAfterDelay(2, () -> {
            TentActions.click(player, head, ItemStack.EMPTY);
            helper.assertTrue(player.isSleeping(), "Spieler schläft nicht");
            helper.assertTrue(
                    Objects.equals(before, player.getRespawnConfig()),
                    "Schlafen im Zelt hat den Spawnpunkt geändert: " + player.getRespawnConfig());
        });
        // Vanilla weckt Schlafende im nächsten Tick, wenn der Block kein Bett ist
        helper.runAfterDelay(7, () -> {
            helper.assertTrue(player.isSleeping(), "Spieler wurde sofort wieder geweckt");
            player.stopSleeping();
            leave(helper, player);
        });
    }

    /** Alle 12 Spalten: Regen (MOTION_BLOCKING) endet genau auf der Dachoberkante. */
    private static void checkRoofHeightmap(GameTestHelper helper, Direction facing) {
        ServerPlayer player = placeTent(helper, facing, new ItemStack(ModTentItems.EXPLORER_TENT));
        BlockPos anchor = helper.absolutePos(ANCHOR);
        int roofTop = anchor.getY() + ExplorerTentLogic.HEIGHT;
        for (int relX = -1; relX <= 1; relX++) {
            for (int relZ = 0; relZ < ExplorerTentLogic.LENGTH; relZ++) {
                BlockPos column = tentPos(anchor, facing, relX, 0, relZ);
                helper.assertValueEqual(
                        helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()),
                        roofTop,
                        "Regenhöhe in Spalte relX=" + relX + " relZ=" + relZ);
                BlockState roof = helper.getLevel().getBlockState(tentPos(anchor, facing, relX, 1, relZ));
                helper.assertTrue(
                        roof.getBlock() instanceof TentCanvasBlock && roof.isSolid(),
                        "Dach ist keine solide Zeltplane: " + roof);
            }
        }
        leave(helper, player);
    }

    private static ServerPlayer placeTent(GameTestHelper helper, Direction facing, ItemStack tent) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
        ServerPlayer player = connectPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        var result = TentActions.place(player, helper.absolutePos(ANCHOR), facing, tent);
        BlockState head = helper.getLevel().getBlockState(bagHead(helper, facing));
        helper.assertTrue(
                head.is(ModTentBlocks.TENT_SLEEPING_BAG),
                "Zelt steht nicht (" + result + "), am Kopfende: " + head + ", origin "
                        + helper.absolutePos(BlockPos.ZERO) + ", anchor " + helper.absolutePos(ANCHOR));
        return player;
    }

    // useItemOn und Schlafen brauchen einen Spieler mit Verbindung. GameTestHelper.makeMockServerPlayerInLevel() ist
    // zum Entfernen vorgemerkt, daher derselbe Weg von Hand.
    private static ServerPlayer connectPlayer(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie =
                CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "tent-test"), false);
        ServerPlayer player =
                new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void leave(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static TentChestBlockEntity chestOf(GameTestHelper helper, Direction facing) {
        BlockPos pos = tentPos(helper.absolutePos(ANCHOR), facing, 1, 0, 1);
        if (helper.getLevel().getBlockEntity(pos) instanceof TentChestBlockEntity chest) return chest;
        throw new AssertionError("Keine Zeltkiste bei " + List.of(pos));
    }

    private static BlockPos bagHead(GameTestHelper helper, Direction facing) {
        return tentPos(helper.absolutePos(ANCHOR), facing, 0, 0, 2);
    }

    private static BlockPos tentPos(BlockPos anchor, Direction facing, int relX, int relY, int relZ) {
        ExplorerTentLogic.BlockCoord pos = ExplorerTentLogic.toWorldPos(
                anchor.getX(),
                anchor.getY(),
                anchor.getZ(),
                ExplorerTentLogic.Facing.fromDirectionName(facing.name()),
                relX,
                relY,
                relZ);
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }
}
