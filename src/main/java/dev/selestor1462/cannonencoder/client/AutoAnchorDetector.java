package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.state.CannonMode;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class AutoAnchorDetector {
    public record DetectionResult(BlockPos pos, BlockPos panelPos) {}

    public static DetectionResult detectAnchor(Level world, BlockPos origin, CannonMode mode) {
        if (world == null || origin == null) return null;

        // Include the full panel and the blocks beside each potential anchor in the loaded area.
        int radius = 25;
        if (!world.hasChunksAt(origin.offset(-radius, 0, -radius), origin.offset(radius, 0, radius))) return null;

        return findVerifiedAnchor(origin, mode, world.getMinBuildHeight(), world.getMaxBuildHeight() - 1, world::getBlockState);
    }

    static DetectionResult findVerifiedAnchor(BlockPos origin, CannonMode mode, int minY, int maxY,
                                               Function<BlockPos, BlockState> blockAt) {
        int radius = 16;
        int height = 15;
        int bottom = Math.max(minY, origin.getY() - height);
        int top = Math.min(maxY, origin.getY() + height);
        if (bottom > top) return null;

        DetectionResult found = null;
        for (BlockPos pos : BlockPos.betweenClosed(
            new BlockPos(origin.getX() - radius, bottom, origin.getZ() - radius),
            new BlockPos(origin.getX() + radius, top, origin.getZ() + radius)
        )) {
            DetectionResult candidate = verifyPigPanel(pos, blockAt);
            if (candidate == null) continue;
            if (found != null) return null;
            found = candidate;
        }
        return found;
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
