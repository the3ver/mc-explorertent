package net.frank.explorertent.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Rechtsklicks wie vom Spieler: derselbe Serverweg, den ein Paket vom Client nimmt. */
final class TentActions {

    private TentActions() {}

    /** Stellt das Zelt mit dem Item in der Hand auf den Boden unter {@code anchor}, Blickrichtung {@code facing}. */
    static InteractionResult place(ServerPlayer player, BlockPos anchor, Direction facing, ItemStack tent) {
        BlockPos stand = anchor.relative(facing.getOpposite(), 2);
        player.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, facing.toYRot(), 30.0f);
        return click(player, anchor.below(), tent);
    }

    /** Rechtsklick auf die Oberseite des Blocks bei {@code pos} mit {@code stack} in der Haupthand. */
    static InteractionResult click(ServerPlayer player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0), Direction.UP, pos, false);
        return player.gameMode.useItemOn(player, player.level(), stack, InteractionHand.MAIN_HAND, hit);
    }
}
