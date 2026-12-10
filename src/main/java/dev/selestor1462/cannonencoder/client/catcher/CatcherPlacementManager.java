package dev.selestor1462.cannonencoder.client.catcher;

import dev.selestor1462.cannonencoder.client.ClientSessionContext;
import dev.selestor1462.cannonencoder.client.picker.BlockPickerManager;
import dev.selestor1462.cannonencoder.client.picker.BlockPickerManager.PickResult;
import dev.selestor1462.cannonencoder.state.ClientStateStore;
import dev.selestor1462.cannonencoder.state.SessionState;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class CatcherPlacementManager {
    private final ClientStateStore stateStore;

    public CatcherPlacementManager(ClientStateStore stateStore) {
        this.stateStore = stateStore;
    }

    public void register() {
        UseItemCallback.EVENT.register(this::handleUseItem);
    }

    private InteractionResult handleUseItem(Player player, Level world, InteractionHand hand) {
        if (!world.isClientSide()) {
            return InteractionResult.PASS;
        }

        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof BlockItem)) {
            return InteractionResult.PASS;
        }

        Minecraft client = Minecraft.getInstance();
        Optional<ClientSessionContext> session = ClientSessionContext.resolve(client);
        if (session.isEmpty()) {
            return InteractionResult.PASS;
        }

        SessionState state = this.stateStore.get(session.get().environmentKey());
        if (!state.easyPlaceEnabled()) {
            return InteractionResult.PASS;
        }

        BlockPos catcherPos = state.activeCatcherPos();
        if (catcherPos == null || !world.hasChunkAt(catcherPos) || !world.getBlockState(catcherPos).canBeReplaced()) {
            return InteractionResult.PASS;
        }

        // Raycast check: ONLY when the player is actually aiming directly at the catcher block ghost!
        Vec3 eye = player.getEyePosition(1.0f);
        Vec3 look = player.getViewVector(1.0f);
        Vec3 reach = eye.add(look.scale(6.5));
        AABB box = new AABB(catcherPos).inflate(0.1);

        Optional<Vec3> hitOpt = box.clip(eye, reach);
        if (hitOpt.isEmpty()) {
            return InteractionResult.PASS;
        }

        InteractionHand placementHand = selectCatcherHand(client, player, hand);
        return placementHand != null && placeAt(client, player, placementHand, catcherPos, hitOpt.get())
            ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    public static boolean placeNow(Minecraft client, Player player, BlockPos catcherPos) {
        if (client == null || player == null || catcherPos == null || client.gameMode == null || client.level == null
            || !client.level.hasChunkAt(catcherPos) || !client.level.getBlockState(catcherPos).canBeReplaced()) {
            return false;
        }
        InteractionHand hand = selectCatcherHand(client, player, InteractionHand.MAIN_HAND);
        return hand != null && placeAt(client, player, hand, catcherPos, Vec3.atCenterOf(catcherPos));
    }

    private static InteractionHand selectCatcherHand(Minecraft client, Player player, InteractionHand preferred) {
        if (BlockPickerManager.isCatcherItem(player.getItemInHand(preferred))) return preferred;
        InteractionHand other = preferred == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (BlockPickerManager.isCatcherItem(player.getItemInHand(other))) return other;

        PickResult result = BlockPickerManager.selectOrPickCatcherItem(client, false);
        if (result == PickResult.SELECTED) {
            return BlockPickerManager.isCatcherItem(player.getMainHandItem()) ? InteractionHand.MAIN_HAND : null;
        }
        player.sendOverlayMessage(Component.translatable(result == PickResult.HOTBAR_FULL
            ? "cannoncalculator.gui.pick_hotbar_full" : "cannoncalculator.gui.catcher_missing"));
        return null;
    }

    private static boolean placeAt(Minecraft client, Player player, InteractionHand hand, BlockPos pos, Vec3 hitVec) {
        if (client.gameMode == null || client.level == null || !(player instanceof LocalPlayer localPlayer)) return false;
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, pos, false);
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            BlockState state = client.level.getBlockState(neighbor);
            if (!state.isAir() && !state.canBeReplaced()) {
                Direction face = dir.getOpposite();
                Vec3 faceCenter = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                hit = new BlockHitResult(faceCenter, face, neighbor, false);
                break;
            }
        }
        if (!client.gameMode.useItemOn(localPlayer, hand, hit).consumesAction()) return false;
        localPlayer.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        player.sendOverlayMessage(Component.literal("§a[FTL] Placed catcher block at " + pos.toShortString() + "!"));
        return true;
    }
}
