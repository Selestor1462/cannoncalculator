package dev.selestor1462.cannonencoder.client.easyplace;

import com.mojang.blaze3d.platform.InputConstants;
import dev.selestor1462.cannonencoder.client.ClientSessionContext;
import dev.selestor1462.cannonencoder.client.HighlightManager;
import dev.selestor1462.cannonencoder.client.WorldHighlightRenderer;
import dev.selestor1462.cannonencoder.client.picker.BlockPickerManager;
import dev.selestor1462.cannonencoder.client.picker.BlockPickerManager.PickResult;
import dev.selestor1462.cannonencoder.state.ClientStateStore;
import dev.selestor1462.cannonencoder.template.HighlightPlan;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public final class EasyPlaceManager {
    private final HighlightManager highlightManager;
    private final BlockPickerManager pickerManager;
    private boolean enabled = false;
    private boolean placementRestriction = true;
    private KeyMapping placeKey;
    private KeyMapping toggleKey;

    private static final class PositionCache {
        final BlockPos pos;
        final long expireNano;

        PositionCache(BlockPos pos, long expireNano) {
            this.pos = pos;
            this.expireNano = expireNano;
        }

        boolean hasExpired(long now) {
            return now >= this.expireNano;
        }
    }

    private final List<PositionCache> positionCache = new ArrayList<>();
    private long lastPlaceTimeNano = 0L;
    private long lastCancelMessageTimeNano = 0L;
    private ActivePlacement activePlacement;
    private static volatile boolean isPlacingActive = false;
    // 200ms per block position cooldown (matches Litematica EASY_PLACE_POSITION_CACHE)
    private static final long COOLDOWN_NANO = 200_000_000L;
    // 25ms throttle between actions for fast and responsive placement
    private static final long THROTTLE_NANO = 25_000_000L;
    private static final double HIT_DISTANCE_EPSILON = 1.0e-6;

    private record ActivePlacement(BlockPos pos, Item item) {}

    public EasyPlaceManager(HighlightManager highlightManager, BlockPickerManager pickerManager) {
        this.highlightManager = highlightManager;
        this.pickerManager = pickerManager;
    }

    private void sendCancelMessage(Player player) {
        if (player == null) return;
        long now = System.nanoTime();
        if (now - this.lastCancelMessageTimeNano > 400_000_000L) {
            this.lastCancelMessageTimeNano = now;
            if (player instanceof net.minecraft.client.player.LocalPlayer localPlayer) {
                localPlayer.sendOverlayMessage(Component.translatable("cannoncalculator.gui.easyplace_prevented"));
            }
        }
    }

    public void register(ClientStateStore stateStore) {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("cannoncalculator", "easy_place"));
        this.placeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.cannoncalculator.easy_place", InputConstants.UNKNOWN.getValue(), category));
        this.toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.cannoncalculator.toggle_easy_place", InputConstants.UNKNOWN.getValue(), category));
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (this.toggleKey.consumeClick()) {
                if (client.player == null || client.gui.screen() != null) continue;
                ClientSessionContext.resolve(client).ifPresent(context -> {
                    boolean active = this.toggle();
                    String world = context.environmentKey();
                    stateStore.set(world, stateStore.get(world).withEasyPlace(active));
                    client.player.sendOverlayMessage(Component.translatable("cannoncalculator.gui.easyplace_toggled",
                        Component.translatable(active ? "options.on" : "options.off")));
                });
            }
        });
        ClientTickEvents.START_CLIENT_TICK.register(this::onClientTick);
        UseBlockCallback.EVENT.register(this::onUseBlock);
    }

    public static boolean isCurrentlyPlacing() {
        return isPlacingActive;
    }

    public static boolean isPlaceableHighlight(HighlightType type) {
        return type != HighlightType.SELECTED_LAMP;
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean toggle() {
        this.enabled = !this.enabled;
        return this.enabled;
    }

    public boolean isPlacementRestriction() {
        return this.placementRestriction;
    }

    public void setPlacementRestriction(boolean placementRestriction) {
        this.placementRestriction = placementRestriction;
    }

    private void onClientTick(Minecraft client) {
        if (!this.isEnabled() || client.player == null || client.level == null || client.gameMode == null || client.gui.screen() != null) {
            return;
        }

        // Mod EasyPlace is completely off / idle if no encoding is currently rendering
        Optional<ClientSessionContext> session = ClientSessionContext.resolve(client);
        List<HighlightedBlock> blocks = session.map(this.highlightManager::visibleHighlights).orElseGet(List::of);
        if (blocks.isEmpty()) {
            return;
        }

        boolean useVanillaKey = usesVanillaKey(client);
        KeyMapping placementKey = useVanillaKey ? client.options.keyUse : this.placeKey;
        boolean isDown = placementKey.isDown();
        boolean hadClick = false;
        while (placementKey.consumeClick()) {
            hadClick = true;
        }
        if (isDown || hadClick) {
            boolean handled = tryEasyPlace(client);
            if (!handled && useVanillaKey && hadClick) {
                long now = System.nanoTime();
                if (now - this.lastPlaceTimeNano >= 100_000_000L) {
                    InputConstants.Key key = InputConstants.getKey(client.options.keyUse.saveString());
                    if (key != InputConstants.UNKNOWN) {
                        KeyMapping.click(key);
                    }
                }
            }
        }
    }

    private boolean usesVanillaKey(Minecraft client) {
        return this.placeKey == null || this.placeKey.isUnbound() || this.placeKey.same(client.options.keyUse);
    }

    private InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult) {
        if (!world.isClientSide() || !this.isEnabled() || player == null || hitResult == null) {
            return InteractionResult.PASS;
        }

        if (this.activePlacement != null) {
            ItemStack held = player.getItemInHand(hand);
            return hand == InteractionHand.MAIN_HAND && held.is(this.activePlacement.item())
                && this.activePlacement.pos().equals(placementPosition(player, world, hand, held, hitResult))
                ? InteractionResult.PASS : InteractionResult.FAIL;
        }

        Minecraft client = Minecraft.getInstance();
        if (!usesVanillaKey(client)) return InteractionResult.PASS;

        // If EasyPlace recently placed a block, cancel vanilla's duplicate right-click event
        long now = System.nanoTime();
        if (now - this.lastPlaceTimeNano < 100_000_000L) {
            return InteractionResult.FAIL;
        }

        ItemStack held = player.getItemInHand(hand);
        BlockPos clickedPos = hitResult.getBlockPos();
        BlockState clickedState = world.getBlockState(clickedPos);

        // 3. Resolve active encoding highlights
        Optional<ClientSessionContext> session = ClientSessionContext.resolve(client);
        List<HighlightedBlock> visible = session.map(this.highlightManager::visibleHighlights).orElseGet(List::of);
        if (visible.isEmpty()) {
            return InteractionResult.PASS;
        }

        // 4. Calculate where the block would be placed
        BlockPos targetPlacePos = placementPosition(player, world, hand, held, hitResult);

        // 5. Check if targetPlacePos matches any planned ghost block
        HighlightedBlock matchingPlan = null;
        for (HighlightedBlock hb : visible) {
            BlockPos pos = WorldHighlightRenderer.resolveEffectivePos(world, hb);
            if (isPlaceableHighlight(hb.type()) && pos.equals(targetPlacePos)) {
                matchingPlan = hb;
                break;
            }
        }

        boolean pendingObserver = matchingPlan != null && isObserver(matchingPlan.type())
            && !WorldHighlightRenderer.isBlockSatisfied(world, matchingPlan);
        if (!pendingObserver && ((!player.isShiftKeyDown() && isInteractiveBlock(clickedState))
            || (!(held.getItem() instanceof BlockItem) && !held.is(Items.POWDER_SNOW_BUCKET)))) {
            return InteractionResult.PASS;
        }

        // When EasyPlace is enabled: do NOT allow placing extra blocks if aiming against or near the cannon!
        if (matchingPlan == null || WorldHighlightRenderer.isBlockSatisfied(world, matchingPlan)) {
            boolean nearCannon = this.isPlacementRestriction() && isNearCannonStructure(world, clickedPos, targetPlacePos, visible);
            if (nearCannon) {
                sendCancelMessage(player);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        }

        // Easy Place sends its own use packet. Consuming the callback would also send the original click.
        tryEasyPlace(client, targetPlacePos, hitResult);
        return InteractionResult.FAIL;
    }

    public boolean tryEasyPlace(Minecraft client) {
        return tryEasyPlace(client, null, client.hitResult);
    }

    private boolean tryEasyPlace(Minecraft client, BlockPos requestedPos, HitResult vanillaHit) {
        long now = System.nanoTime();
        if (now - this.lastPlaceTimeNano < THROTTLE_NANO) {
            return false;
        }

        LocalPlayer player = client.player;
        ClientLevel world = client.level;
        MultiPlayerGameMode gameMode = client.gameMode;
        if (player == null || world == null || gameMode == null) {
            return false;
        }

        cleanExpiredPositions(now);

        Optional<ClientSessionContext> session = ClientSessionContext.resolve(client);
        List<HighlightedBlock> blocks = session.map(this.highlightManager::visibleHighlights).orElseGet(List::of);
        if (blocks.isEmpty()) return false;

        double maxReach = player.blockInteractionRange() + 1.0;
        Vec3 eye = player.getEyePosition(1.0f);
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(maxReach));

        EasyPlaceCandidate candidate = findBestCandidate(world, blocks, eye, end, vanillaHit, requestedPos);
        if (candidate == null || isPositionCached(candidate.pos())) {
            return false;
        }

        HighlightedBlock target = candidate.block();
        BlockPos targetPos = candidate.pos();
        boolean observer = isObserver(target.type());
        if (!observer && !player.isShiftKeyDown() && vanillaHit instanceof BlockHitResult hit
            && hit.getType() == HitResult.Type.BLOCK && world.getBlockState(hit.getBlockPos()).is(Blocks.NOTE_BLOCK)) {
            return false;
        }
        BlockHitResult clickHit = resolveClickHitResult(world, targetPos, vanillaHit, target);
        if (clickHit == null) return false;
        Item requiredItem = BlockPickerManager.resolveRequiredItem(target);
        if (requiredItem == Items.AIR) return false;

        PickResult pick = BlockPickerManager.selectOrPickPlacementItem(client, target.type(), requiredItem, false);
        if (pick != PickResult.SELECTED) {
            player.sendOverlayMessage(pick == PickResult.HOTBAR_FULL
                ? Component.translatable("cannoncalculator.gui.pick_hotbar_full")
                : Component.translatable("cannoncalculator.gui.easyplace_missing",
                    BlockPickerManager.placementItemName(target.type(), requiredItem)));
            return true;
        }

        // Verify carried item matches required item
        ItemStack held = player.getMainHandItem();
        if (!BlockPickerManager.matchesPlacementItem(target.type(), held, requiredItem)) {
            return false;
        }

        // Apply Accurate Block Placement protocol (Servux V3 / Carpet V2)
        Vec3 finalHitVec = switch (target.type()) {
            case GLASS, STAINED_GLASS, CATCHER_BLOCK, GRAY_CARPET, OBSERVER, TARGET_OBSERVER -> clickHit.getLocation();
            default -> applyServuxProtocol(targetPos, WorldHighlightRenderer.resolveBlockState(target), clickHit.getLocation());
        };
        BlockHitResult finalHit = new BlockHitResult(finalHitVec, clickHit.getDirection(), clickHit.getBlockPos(), false);
        if (!targetPos.equals(placementPosition(player, world, InteractionHand.MAIN_HAND, held, finalHit))) {
            return true;
        }

        // Send the selected hotbar slot before the placement.
        player.connection.send(new ServerboundSetCarriedItemPacket(player.getInventory().getSelectedSlot()));

        Input originalInput = player.input.keyPresses;
        boolean needSneak = isInteractiveBlock(world.getBlockState(clickHit.getBlockPos()));
        float originalYaw = player.getYRot();
        float originalPitch = player.getXRot();
        Direction facing = observer ? WorldHighlightRenderer.resolveBlockState(target).getValue(ObserverBlock.FACING) : null;
        boolean rotate = facing != null && Direction.orderedByNearest(player)[0] != facing;
        if (needSneak) {
            Input sneaking = new Input(originalInput.forward(), originalInput.backward(), originalInput.left(),
                originalInput.right(), originalInput.jump(), true, originalInput.sprint());
            player.input.keyPresses = sneaking;
            player.connection.send(new ServerboundPlayerInputPacket(sneaking));
        }
        if (facing != null) {
            // Vanilla observers use the player's look direction on both the client and server.
            Vec2 rotation = rotate ? observerPlacementRotation(facing, originalYaw) : new Vec2(originalPitch, originalYaw);
            sendPlacementRotation(player, rotation.y, rotation.x);
        }

        this.activePlacement = new ActivePlacement(targetPos, held.getItem());
        isPlacingActive = true;
        InteractionResult result;
        try {
            result = gameMode.useItemOn(player, InteractionHand.MAIN_HAND, finalHit);
        } finally {
            this.activePlacement = null;
            isPlacingActive = false;
            if (rotate) sendPlacementRotation(player, originalYaw, originalPitch);
            if (needSneak) {
                player.input.keyPresses = originalInput;
                player.connection.send(new ServerboundPlayerInputPacket(originalInput));
            }
        }

        if (result.consumesAction()) {
            cachePosition(targetPos);
            this.lastPlaceTimeNano = System.nanoTime();
            player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
            player.itemUsed(InteractionHand.MAIN_HAND);
            return true;
        }

        return false;
    }

    private static boolean isObserver(HighlightType type) {
        return type == HighlightType.OBSERVER || type == HighlightType.TARGET_OBSERVER;
    }

    static Vec2 observerPlacementRotation(Direction facing, float currentYaw) {
        float yaw = facing.getAxis().isVertical() ? currentYaw : facing.toYRot();
        float pitch = switch (facing) {
            case UP -> -90.0F;
            case DOWN -> 90.0F;
            default -> 0.0F;
        };
        return new Vec2(pitch, yaw);
    }

    private static void sendPlacementRotation(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, player.onGround(), player.horizontalCollision));
    }

    private static BlockPos placementPosition(Player player, Level world, InteractionHand hand, ItemStack stack,
                                               BlockHitResult hit) {
        if (stack.getItem() instanceof BlockItem) {
            return new BlockPlaceContext(player, hand, stack, hit).getClickedPos();
        }
        BlockPos clicked = hit.getBlockPos();
        return world.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
    }

    private static boolean isNearCannonStructure(Level world, BlockPos clickedPos, BlockPos targetPlacePos, List<HighlightedBlock> visible) {
        for (HighlightedBlock hb : visible) {
            BlockPos p = WorldHighlightRenderer.resolveEffectivePos(world, hb);
            if (Math.abs(p.getX() - targetPlacePos.getX()) <= 4 &&
                Math.abs(p.getY() - targetPlacePos.getY()) <= 4 &&
                Math.abs(p.getZ() - targetPlacePos.getZ()) <= 4) {
                return true;
            }
            if (Math.abs(p.getX() - clickedPos.getX()) <= 4 &&
                Math.abs(p.getY() - clickedPos.getY()) <= 4 &&
                Math.abs(p.getZ() - clickedPos.getZ()) <= 4) {
                return true;
            }
        }
        return false;
    }

    record EasyPlaceCandidate(
        HighlightedBlock block,
        BlockPos pos,
        double distSq
    ) {}

    private EasyPlaceCandidate findBestCandidate(
        ClientLevel world,
        List<HighlightedBlock> blocks,
        Vec3 eye,
        Vec3 end,
        HitResult vanillaHit,
        BlockPos requestedPos
    ) {
        double maxAllowedDistSq = (vanillaHit != null && vanillaHit.getType() == HitResult.Type.BLOCK)
            ? eye.distanceToSqr(vanillaHit.getLocation()) + HIT_DISTANCE_EPSILON
            : Double.MAX_VALUE;

        BlockPos placementPos = requestedPos;
        if (placementPos == null && vanillaHit instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos clicked = hit.getBlockPos();
            placementPos = world.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
        }

        EasyPlaceCandidate best = null;
        for (HighlightedBlock hb : blocks) {
            if (!isPlaceableHighlight(hb.type()) || !world.hasChunkAt(hb.pos())
                || WorldHighlightRenderer.isBlockSatisfied(world, hb)
                || (this.highlightManager.isSequentialRails() && WorldHighlightRenderer.isWaitingForStepSupport(world, hb, blocks))) {
                continue;
            }
            BlockPos hbPos = WorldHighlightRenderer.resolveEffectivePos(world, hb);
            if (requestedPos != null && !requestedPos.equals(hbPos)) continue;

            double distSq = WorldHighlightRenderer.ghostHitDistanceSquared(hb.type(), hbPos, eye, end);
            if (hbPos.equals(placementPos)) {
                distSq = Math.min(distSq, eye.distanceToSqr(vanillaHit.getLocation()));
            }
            if (distSq > maxAllowedDistSq || !Double.isFinite(distSq)) {
                continue;
            }
            best = nearerCandidate(best, new EasyPlaceCandidate(hb, hbPos, distSq), placementPos);
        }
        return best;
    }

    static EasyPlaceCandidate nearerCandidate(EasyPlaceCandidate current, EasyPlaceCandidate next, BlockPos placementPos) {
        if (current == null || next.distSq() < current.distSq() - HIT_DISTANCE_EPSILON) {
            return next;
        }
        if (Math.abs(next.distSq() - current.distSq()) <= HIT_DISTANCE_EPSILON) {
            if (next.pos().equals(placementPos)) return next;
            HighlightType nextType = next.block().type();
            HighlightType currentType = current.block().type();
            if (!current.pos().equals(placementPos)
                && (nextType == HighlightType.GLASS || nextType == HighlightType.STAINED_GLASS)
                && (currentType == HighlightType.OBSERVER || currentType == HighlightType.TARGET_OBSERVER)) {
                return next;
            }
        }
        return current;
    }

    private BlockHitResult resolveClickHitResult(
        ClientLevel world,
        BlockPos targetPos,
        HitResult vanillaHit,
        HighlightedBlock target
    ) {
        BlockState targetState = world.getBlockState(targetPos);
        if (!targetState.canBeReplaced()) {
            return null;
        }

        // Rails, redstone dust, twisting vines, and carpet strictly require clicking the top face of the supporting surface below
        if (target != null && (target.type() == HighlightType.RAIL
            || target.type() == HighlightType.REDSTONE_DUST
            || target.type() == HighlightType.GRAY_CARPET
            || target.type() == HighlightType.TWISTING_VINES)) {
            BlockPos below = targetPos.below();
            BlockState belowState = world.getBlockState(below);
            if (belowState.canBeReplaced() || belowState.isAir() || !isValidPlacementSupport(world, below, Direction.UP)) {
                return null; // Not ready yet! (Wait for supporting block below to be placed)
            }
            Vec3 hitPos = new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
            return new BlockHitResult(hitPos, Direction.UP, below, false);
        }

        // Case 1: If crosshair is aiming directly at a supporting block surface that places into targetPos
        if (vanillaHit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos clicked = bhr.getBlockPos();
            if (clicked.relative(bhr.getDirection()).equals(targetPos) && isValidPlacementSupport(world, clicked, bhr.getDirection())) {
                return bhr;
            }
        }

        // Case 2: Vertical support directly below targetPos (for observers, glass, powder snow, catcher)
        BlockPos below = targetPos.below();
        if (isValidPlacementSupport(world, below, Direction.UP)) {
            Vec3 hitPos = new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
            return new BlockHitResult(hitPos, Direction.UP, below, false);
        }

        // Case 3: Horizontal adjacent neighbors (for glass bridge and observers over empty space)
        Direction[] horizontal = new Direction[]{
            Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH
        };
        for (Direction dir : horizontal) {
            BlockPos neighbor = targetPos.relative(dir);
            Direction clickFace = dir.getOpposite(); // Face of neighbor pointing into targetPos
            if (isValidPlacementSupport(world, neighbor, clickFace)) {
                double hx = neighbor.getX() + 0.5 + clickFace.getStepX() * 0.5;
                double hy = neighbor.getY() + 0.5 + clickFace.getStepY() * 0.5;
                double hz = neighbor.getZ() + 0.5 + clickFace.getStepZ() * 0.5;
                return new BlockHitResult(new Vec3(hx, hy, hz), clickFace, neighbor, false);
            }
        }

        // Case 4: Block above targetPos pointing down
        BlockPos above = targetPos.above();
        if (isValidPlacementSupport(world, above, Direction.DOWN)) {
            Vec3 hitPos = new Vec3(above.getX() + 0.5, above.getY(), above.getZ() + 0.5);
            return new BlockHitResult(hitPos, Direction.DOWN, above, false);
        }

        // Case 5: Catcher block fallback (can be placed in mid-air directly at the target position if no supporting neighbors exist)
        if (target != null && target.type() == HighlightType.CATCHER_BLOCK) {
            return new BlockHitResult(Vec3.atCenterOf(targetPos), Direction.UP, targetPos, false);
        }

        return null;
    }

    private static boolean isValidPlacementSupport(ClientLevel world, BlockPos pos, Direction face) {
        BlockState state = world.getBlockState(pos);
        if (state == null || state.isAir() || state.canBeReplaced()) return false;
        if (face != Direction.UP) {
            if (state.getBlock() instanceof BaseRailBlock
                || state.is(Blocks.REDSTONE_WIRE)
                || state.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock) {
                return false;
            }
        }
        return true;
    }

    private static boolean isInteractiveBlock(BlockState state) {
        if (state == null) return false;
        return state.getBlock() instanceof NoteBlock
            || state.getBlock() instanceof DiodeBlock
            || state.getBlock() instanceof ButtonBlock
            || state.getBlock() instanceof LeverBlock
            || state.getBlock() instanceof TrapDoorBlock
            || state.getBlock() instanceof ChestBlock;
    }

    private boolean isPositionCached(BlockPos pos) {
        long now = System.nanoTime();
        for (PositionCache pc : this.positionCache) {
            if (!pc.hasExpired(now) && pc.pos.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    private void cachePosition(BlockPos pos) {
        this.positionCache.add(new PositionCache(pos, System.nanoTime() + COOLDOWN_NANO));
    }

    private void cleanExpiredPositions(long now) {
        this.positionCache.removeIf(pc -> pc.hasExpired(now));
    }

    private static HighlightedBlock findBlockInPlan(HighlightPlan plan, BlockPos pos) {
        for (HighlightedBlock hb : plan.blocks()) {
            if (hb.pos().equals(pos)) {
                return hb;
            }
        }
        return null;
    }

    private static boolean litematicaReflectionInitialized = false;
    private static Object litematicaEasyPlaceConfig = null;
    private static java.lang.reflect.Method litematicaGetBoolean = null;
    private static java.lang.reflect.Method litematicaSetBoolean = null;
    private static Object litematicaRestrictionConfig = null;
    private static java.lang.reflect.Method litematicaGetRestrictionBoolean = null;

    private static void initLitematica() {
        if (litematicaReflectionInitialized) return;
        litematicaReflectionInitialized = true;
        try {
            Class<?> genericClass = Class.forName("fi.dy.masa.litematica.config.Configs$Generic");
            java.lang.reflect.Field field = null;
            try {
                field = genericClass.getField("EASY_PLACE_MODE");
            } catch (NoSuchFieldException e) {
                try {
                    field = genericClass.getField("EASY_PLACE");
                } catch (NoSuchFieldException ignored) {}
            }
            if (field != null) {
                litematicaEasyPlaceConfig = field.get(null);
                if (litematicaEasyPlaceConfig != null) {
                    litematicaGetBoolean = litematicaEasyPlaceConfig.getClass().getMethod("getBooleanValue");
                    litematicaSetBoolean = litematicaEasyPlaceConfig.getClass().getMethod("setBooleanValue", boolean.class);
                }
            }

            try {
                java.lang.reflect.Field rField = genericClass.getField("PLACEMENT_RESTRICTION");
                litematicaRestrictionConfig = rField.get(null);
                if (litematicaRestrictionConfig != null) {
                    litematicaGetRestrictionBoolean = litematicaRestrictionConfig.getClass().getMethod("getBooleanValue");
                }
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {
        }
    }

    public static Boolean getLitematicaEasyPlace() {
        initLitematica();
        if (litematicaEasyPlaceConfig != null && litematicaGetBoolean != null) {
            try {
                return (Boolean) litematicaGetBoolean.invoke(litematicaEasyPlaceConfig);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public static void setLitematicaEasyPlace(boolean val) {
        initLitematica();
        if (litematicaEasyPlaceConfig != null && litematicaSetBoolean != null) {
            try {
                litematicaSetBoolean.invoke(litematicaEasyPlaceConfig, val);
            } catch (Throwable ignored) {}
        }
    }

    public static Vec3 applyServuxProtocol(BlockPos targetPos, BlockState state, Vec3 hitVec) {
        // Let vanilla connect rails and propagate shape changes to their neighbors.
        if (state.getBlock() instanceof BaseRailBlock) {
            return hitVec;
        }

        // 1. Try Litematica's built-in V3 protocol (Servux V3)
        for (String className : new String[]{"fi.dy.masa.litematica.util.WorldUtils", "fi.dy.masa.litematica.util.EasyPlaceUtils"}) {
            try {
                Class<?> epClass = Class.forName(className);
                java.lang.reflect.Method method = epClass.getMethod("applyPlacementProtocolV3", BlockPos.class, BlockState.class, Vec3.class);
                Vec3 res = (Vec3) method.invoke(null, targetPos, state, hitVec);
                if (res != null) {
                    return res;
                }
            } catch (Throwable ignored) {}
        }

        // 2. Try Litematica's Carpet protocol (V2)
        for (String className : new String[]{"fi.dy.masa.litematica.util.WorldUtils", "fi.dy.masa.litematica.util.EasyPlaceUtils"}) {
            try {
                Class<?> epClass = Class.forName(className);
                java.lang.reflect.Method method = epClass.getMethod("applyCarpetProtocolHitVec", BlockPos.class, BlockState.class, Vec3.class);
                Vec3 res = (Vec3) method.invoke(null, targetPos, state, hitVec);
                if (res != null) {
                    return res;
                }
            } catch (Throwable ignored) {}
        }

        // 3. Fallback direct computation for Servux / Carpet accurate placement
        for (net.minecraft.world.level.block.state.properties.Property<?> prop : state.getProperties()) {
            Comparable<?> val = state.getValue(prop);
            if (val instanceof Direction facing) {
                int dataValue = facing.get3DDataValue();
                return new Vec3(hitVec.x + 2.0 + (dataValue * 2.0), hitVec.y, hitVec.z);
            }
        }
        return hitVec;
    }
}
