package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.state.CannonMode;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class AutoAnchorDetector {
    public record DetectionResult(BlockPos pos, BlockPos panelPos) {}

    public static DetectionResult detectAnchor(Level world, BlockPos origin, CannonMode mode) {
        if (world == null || origin == null) return null;

        // Include the full panel and the blocks beside each potential anchor in the loaded area.
        int radius = 25;
        if (!world.hasChunksAt(origin.offset(-radius, 0, -radius), origin.offset(radius, 0, radius))) return null;

        return findVerifiedAnchor(origin, mode, world.getMinY(), world.getMaxY(), world::getBlockState);
    }

    static DetectionResult findVerifiedAnchor(BlockPos origin, CannonMode mode, int minY, int maxY,
                                               Function<BlockPos, BlockState> blockAt) {
        boolean ftl = mode == CannonMode.FTL_PEARL_CANNON;
        int radius = ftl ? 12 : 16;
        int height = ftl ? 6 : 15;
        int bottom = Math.max(minY, origin.getY() - height);
        int top = Math.min(maxY, origin.getY() + height);
        if (bottom > top) return null;

        DetectionResult found = null;
        for (BlockPos pos : BlockPos.betweenClosed(
            new BlockPos(origin.getX() - radius, bottom, origin.getZ() - radius),
            new BlockPos(origin.getX() + radius, top, origin.getZ() + radius)
        )) {
            DetectionResult candidate = ftl
                ? verifyFtlLever(pos, blockAt)
                : verifyPigPanel(pos, blockAt);
            if (candidate == null) continue;
            if (found != null) return null;
            found = candidate;
        }
        return found;
    }

    private static DetectionResult verifyFtlLever(BlockPos lever, Function<BlockPos, BlockState> blockAt) {
        BlockState state = blockAt.apply(lever);
        if (state == null || !state.is(Blocks.LEVER)) return null;
        BlockPos support = switch (state.getValue(LeverBlock.FACE)) {
            case FLOOR -> lever.below();
            case CEILING -> lever.above();
            case WALL -> lever.relative(state.getValue(LeverBlock.FACING).getOpposite());
        };
        BlockState supportState = blockAt.apply(support);
        if (!isKnownNonLamp(supportState) || supportState.canBeReplaced()) return null;

        // The 836 template's selector panel sits four blocks east, one down and two north of the firing lever.
        BlockPos panel = lever.offset(4, -1, -2);
        if (!isCompletePanel(panel, Direction.EAST, blockAt)) return null;

        for (Direction side : Direction.values()) {
            BlockPos sign = lever.relative(side);
            BlockState marker = blockAt.apply(sign);
            if (marker != null && marker.getBlock() instanceof SignBlock && hasOnlyLeverBeside(sign, lever, blockAt)) {
                return new DetectionResult(lever.immutable(), panel);
            }
        }
        return null;
    }

    private static boolean hasOnlyLeverBeside(BlockPos sign, BlockPos anchor, Function<BlockPos, BlockState> blockAt) {
        for (Direction side : Direction.values()) {
            BlockPos pos = sign.relative(side);
            if (pos.equals(anchor)) continue;
            BlockState state = blockAt.apply(pos);
            if (state == null || state.is(Blocks.LEVER)) return false;
        }
        return true;
    }

    private static DetectionResult verifyPigPanel(BlockPos panel, Function<BlockPos, BlockState> blockAt) {
        boolean east = isCompletePanel(panel, Direction.EAST, blockAt);
        boolean south = isCompletePanel(panel, Direction.SOUTH, blockAt);
        if (east == south) return null;
        BlockPos snow = east ? panel.offset(-6, 0, 6) : panel.offset(6, 0, -6);
        Direction barrel = east ? Direction.NORTH : Direction.WEST;
        for (int offset = 0; offset < 4; offset++) {
            BlockState state = blockAt.apply(snow.relative(barrel, offset));
            if (state == null || !state.is(Blocks.SNOW)) return null;
        }
        BlockState before = blockAt.apply(snow.relative(barrel.getOpposite()));
        BlockState after = blockAt.apply(snow.relative(barrel, 4));
        if (before == null || after == null || before.is(Blocks.SNOW) || after.is(Blocks.SNOW)) return null;
        return new DetectionResult(snow, panel.immutable());
    }

    static boolean isCompletePanel(BlockPos corner, Direction columns, Function<BlockPos, BlockState> blockAt) {
        BlockState first = blockAt.apply(corner);
        if (first == null || !first.is(Blocks.REDSTONE_LAMP)) return false;
        for (int col = 0; col < 9; col++) {
            BlockPos bottom = corner.relative(columns, col);
            if (!isKnownNonLamp(blockAt.apply(bottom.below())) || !isKnownNonLamp(blockAt.apply(bottom.above(4)))) {
                return false;
            }
            for (int row = 0; row < 4; row++) {
                BlockState cell = blockAt.apply(bottom.above(row));
                if (cell == null || !cell.is(Blocks.REDSTONE_LAMP)) return false;
            }
        }
        BlockPos before = corner.relative(columns.getOpposite());
        BlockPos after = corner.relative(columns, 9);
        for (int row = 0; row < 4; row++) {
            if (!isKnownNonLamp(blockAt.apply(before.above(row))) || !isKnownNonLamp(blockAt.apply(after.above(row)))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isKnownNonLamp(BlockState state) {
        return state != null && !state.is(Blocks.REDSTONE_LAMP);
    }
}
