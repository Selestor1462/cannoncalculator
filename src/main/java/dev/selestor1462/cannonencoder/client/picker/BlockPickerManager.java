package dev.selestor1462.cannonencoder.client.picker;

import dev.selestor1462.cannonencoder.client.ClientSessionContext;
import dev.selestor1462.cannonencoder.client.HighlightManager;
import dev.selestor1462.cannonencoder.client.WorldHighlightRenderer;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class BlockPickerManager {
    private static final int OFFHAND_MENU_SLOT = 45;

    public enum PickResult {
        SELECTED, MISSING, HOTBAR_FULL
    }

    private final HighlightManager highlightManager;
    private boolean wasPickDown = false;

    public BlockPickerManager(HighlightManager highlightManager) {
        this.highlightManager = highlightManager;
    }

    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void onClientTick(Minecraft client) {
        if (client.player == null || client.level == null || client.gameMode == null) {
            return;
        }

        boolean isDown = client.options.keyPickItem.isDown();
        if (isDown && !this.wasPickDown) {
            HighlightedBlock target = getTargetedHighlightedBlock(client, this.highlightManager, 5.5);
            if (target != null) {
                boolean handled = tryPickHighlightedBlock(client);
                if (handled) {
                    while (client.options.keyPickItem.consumeClick()) {
                        // Consumed so vanilla doesn't pick world block behind the ghost block
                    }
                }
            }
        }
        this.wasPickDown = isDown;
    }

    public boolean tryPickHighlightedBlock(Minecraft client) {
        HighlightedBlock targeted = getTargetedHighlightedBlock(client, this.highlightManager, 5.5);
        if (targeted == null) {
            return false;
        }

        Item requiredItem = resolveRequiredItem(targeted);
        if (requiredItem == null || requiredItem == Items.AIR) {
            return false;
        }

        boolean exactOnly = targeted.type() == HighlightType.CATCHER_BLOCK;
        PickResult result = selectOrPickItem(client, targeted.type(), requiredItem, exactOnly, true);
        if (result != PickResult.SELECTED && client.player != null) {
            client.player.sendOverlayMessage(
                result == PickResult.HOTBAR_FULL
                    ? Component.translatable("cannoncalculator.gui.pick_hotbar_full")
                    : Component.translatable("cannoncalculator.gui.pick_missing", exactOnly
                        ? requiredItem.getDefaultInstance().getHoverName() : placementItemName(targeted.type(), requiredItem))
            );
        }
        return true;
    }

    public static PickResult selectOrPickPlacementItem(Minecraft client, HighlightType type, Item requiredItem, boolean playFeedback) {
        return selectOrPickItem(client, type, requiredItem, false, playFeedback);
    }

    private static PickResult selectOrPickItem(Minecraft client, HighlightType type, Item requiredItem,
                                                boolean exactOnly, boolean playFeedback) {
        if (client.player == null || client.gameMode == null || requiredItem == null || requiredItem == Items.AIR) {
            return PickResult.MISSING;
        }
        Inventory inv = client.player.getInventory();
        int selected = inv.getSelectedSlot();
        IntFunction<ItemStack> stackAt = slot -> slot == OFFHAND_MENU_SLOT
            ? client.player.getOffhandItem() : inv.getItem(slot);
        int sourceSlot = findMaterialSlot(selected, stackAt, type, requiredItem, exactOnly);
        if (sourceSlot == -1 && !client.player.isCreative()) return PickResult.MISSING;

        int destination = sourceSlot >= 0 && sourceSlot < 9 ? sourceSlot : findSafeHotbarSlot(selected, inv::getItem);
        if (destination == -1) {
            // A usable hotbar substitute still works when the preferred item would displace a protected slot.
            sourceSlot = findMaterialSlot(selected, slot -> slot < 9 ? inv.getItem(slot) : ItemStack.EMPTY,
                type, requiredItem, exactOnly);
            if (sourceSlot == -1) return PickResult.HOTBAR_FULL;
            destination = sourceSlot;
        }
        if (sourceSlot == selected) return PickResult.SELECTED;

        Item pickedItem = sourceSlot == -1 ? requiredItem : stackAt.apply(sourceSlot).getItem();
        selectHotbarSlot(client, inv, destination);
        if (sourceSlot >= 9) {
            client.gameMode.handleContainerInput(
                client.player.inventoryMenu.containerId, sourceSlot, destination, ContainerInput.SWAP, client.player
            );
        } else if (sourceSlot == -1) {
            ItemStack stack = new ItemStack(requiredItem);
            inv.setItem(destination, stack);
            client.gameMode.handleCreativeModeItemAdd(stack, 36 + destination);
        }
        if (playFeedback) {
            playPickSound(client);
            showPickFeedback(client, pickedItem);
        }
        return PickResult.SELECTED;
    }

    static int findMaterialSlot(int selected, IntFunction<ItemStack> stackAt, HighlightType type, Item preferred,
                                boolean exactOnly) {
        int exact = findMatchingSlot(selected, stackAt, stack -> stack.is(preferred));
        if (exact != -1 || exactOnly) return exact;
        return findMatchingSlot(selected, stackAt, stack -> matchesPlacementItem(type, stack, preferred));
    }

    private static int findMatchingSlot(int selected, IntFunction<ItemStack> stackAt, Predicate<ItemStack> matches) {
        if (matches.test(stackAt.apply(selected))) return selected;
        for (int slot = 0; slot < 9; slot++) {
            if (matches.test(stackAt.apply(slot))) return slot;
        }
        if (matches.test(stackAt.apply(OFFHAND_MENU_SLOT))) return OFFHAND_MENU_SLOT;
        for (int slot = 9; slot < 36; slot++) {
            if (matches.test(stackAt.apply(slot))) return slot;
        }
        return -1;
    }

    private static void selectHotbarSlot(Minecraft client, Inventory inventory, int slot) {
        if (inventory.getSelectedSlot() == slot) return;
        inventory.setSelectedSlot(slot);
        if (client.getConnection() != null) {
            client.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(slot));
        }
    }

    static int findSafeHotbarSlot(int selectedSlot, IntFunction<ItemStack> stackAt) {
        if (stackAt.apply(selectedSlot).isEmpty()) return selectedSlot;
        for (int i = 0; i < 9; i++) {
            if (stackAt.apply(i).isEmpty()) return i;
        }
        if (!isProtectedHotbarItem(stackAt.apply(selectedSlot))) return selectedSlot;
        for (int i = 0; i < 9; i++) {
            if (!isProtectedHotbarItem(stackAt.apply(i))) return i;
        }
        return -1;
    }

    private static boolean isProtectedHotbarItem(ItemStack stack) {
        return stack.has(DataComponents.TOOL) || stack.has(DataComponents.MAX_DAMAGE)
            || stack.is(Items.FIREWORK_ROCKET) || stack.is(Items.FIREWORK_STAR);
    }

    public static boolean matchesPlacementItem(HighlightType type, ItemStack stack, Item requiredItem) {
        if (stack.isEmpty()) return false;
        return switch (type) {
            case GLASS, STAINED_GLASS ->
                stack.getItem() instanceof BlockItem blockItem && WorldHighlightRenderer.isFullGlass(blockItem.getBlock());
            case CATCHER_BLOCK -> isCatcherItem(stack);
            case GRAY_CARPET ->
                stack.getItem() instanceof BlockItem blockItem && WorldHighlightRenderer.isColoredCarpet(blockItem.getBlock());
            default -> stack.is(requiredItem);
        };
    }

    public static boolean isCatcherItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem
            && WorldHighlightRenderer.isCatcherBlock(blockItem.getBlock().defaultBlockState());
    }

    public static PickResult selectOrPickCatcherItem(Minecraft client, boolean playFeedback) {
        return selectOrPickPlacementItem(client, HighlightType.CATCHER_BLOCK, Blocks.STAINED_GLASS.red().asItem(), playFeedback);
    }

    public static Component placementItemName(HighlightType type, Item requiredItem) {
        return switch (type) {
            case GLASS, STAINED_GLASS -> Component.translatable("cannoncalculator.gui.any_glass_block");
            case CATCHER_BLOCK -> Component.translatable("cannoncalculator.gui.catcher_materials");
            case GRAY_CARPET -> Component.translatable("cannoncalculator.gui.any_wool_carpet");
            default -> requiredItem.getName(requiredItem.getDefaultInstance());
        };
    }

    public static HighlightedBlock getTargetedHighlightedBlock(Minecraft client, HighlightManager highlightManager, double maxDist) {
        if (client.player == null || client.level == null) return null;
        Optional<ClientSessionContext> session = ClientSessionContext.resolve(client);
        if (session.isEmpty()) return null;

        List<HighlightedBlock> blocks = highlightManager.visibleHighlights(session.get());
        if (blocks.isEmpty()) return null;

        Vec3 eye = client.player.getEyePosition(1.0f);
        Vec3 look = client.player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(maxDist));

        HighlightedBlock bestBlock = null;
        double bestDistSq = client.hitResult != null && client.hitResult.getType() == HitResult.Type.BLOCK
            ? eye.distanceToSqr(client.hitResult.getLocation()) + 0.5
            : Double.POSITIVE_INFINITY;

        for (HighlightedBlock hb : blocks) {
            if (hb.type() == HighlightType.SELECTED_LAMP || !client.level.hasChunkAt(hb.pos()) ||
                (highlightManager.isSequentialRails() && WorldHighlightRenderer.isWaitingForStepSupport(client.level, hb, blocks))) {
                continue;
            }
            if (WorldHighlightRenderer.isBlockSatisfied(client.level, hb)) {
                continue;
            }
            BlockPos pos = WorldHighlightRenderer.resolveEffectivePos(client.level, hb);
            if (!client.level.getBlockState(pos).canBeReplaced()) continue;
            double distSq = WorldHighlightRenderer.ghostHitDistanceSquared(hb.type(), pos, eye, end);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestBlock = hb;
            }
        }
        return bestBlock;
    }

    public static Item resolveRequiredItem(HighlightedBlock hb) {
        if (hb == null) return Items.AIR;
        if (hb.type() == HighlightType.CATCHER_BLOCK) {
            return Blocks.STAINED_GLASS.red().asItem();
        }
        if (hb.type() == HighlightType.GLASS || hb.type() == HighlightType.STAINED_GLASS) {
            return Blocks.STAINED_GLASS.black().asItem();
        }
        if (hb.type() == HighlightType.LANDING_BLOCK) {
            return Items.POWDER_SNOW_BUCKET;
        }
        BlockState state = WorldHighlightRenderer.resolveBlockState(hb);
        if (state == null) return Items.AIR;
        return state.getBlock().asItem();
    }

    private static void playPickSound(Minecraft client) {
        if (client.level != null && client.player != null) {
            client.level.playLocalSound(
                client.player.getX(), client.player.getY(), client.player.getZ(),
                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4f, 1.4f, false
            );
        }
    }

    private static void showPickFeedback(Minecraft client, Item item) {
        if (client.player != null) {
            String name = item.getName(item.getDefaultInstance()).getString();
            client.player.sendOverlayMessage(Component.literal("§a[Pick Block] Selected §f" + name));
        }
    }
}
