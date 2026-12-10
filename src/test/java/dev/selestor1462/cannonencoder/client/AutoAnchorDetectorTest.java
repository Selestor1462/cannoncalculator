package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.state.CannonMode;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutoAnchorDetectorTest {
    private static final BlockPos PANEL = new BlockPos(12, 128, 6);
    private static final BlockPos VIEWER = new BlockPos(12, 128, 11);

    @BeforeAll
    static void loadMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void acceptsOnlyTheExactPigSnowPositionForBothOrientations() {
        for (Direction direction : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            Map<BlockPos, BlockState> world = new HashMap<>();
            BlockPos snow = direction == Direction.EAST ? PANEL.offset(-6, 0, 6) : PANEL.offset(6, 0, -6);
            addPanel(world, PANEL, direction);
            addBarrel(world, snow, direction == Direction.EAST ? Direction.NORTH : Direction.WEST);

            var result = find(world, CannonMode.PIG_CANNON);
            assertNotNull(result);
            assertEquals(snow, result.pos());
            assertEquals(PANEL, result.panelPos());
        }
    }

    @Test
    void rejectsNearbySnowAndUnrelatedSnowRows() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        BlockPos expected = PANEL.offset(-6, 0, 6);
        world.put(expected.above(), Blocks.SNOW.defaultBlockState());
        world.put(expected.west(2), Blocks.SNOW.defaultBlockState());
        world.put(expected.west(3), Blocks.SNOW.defaultBlockState());

        assertNull(find(world, CannonMode.PIG_CANNON));
        addPanel(world, PANEL, Direction.EAST);
        assertNull(find(world, CannonMode.PIG_CANNON));
    }

    @Test
    void refusesAnAmbiguousPigAnchor() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        BlockPos other = PANEL.south(10);
        for (BlockPos panel : new BlockPos[]{PANEL, other}) {
            addPanel(world, panel, Direction.EAST);
            addBarrel(world, panel.offset(-6, 0, 6), Direction.NORTH);
        }

        assertNull(find(world, CannonMode.PIG_CANNON));
    }

    @Test
    void loneSnowAtExactPigAnchorCannotPassForTheBarrel() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addPanel(world, PANEL, Direction.EAST);
        world.put(PANEL.offset(-6, 0, 6), Blocks.SNOW.defaultBlockState());
        assertNull(find(world, CannonMode.PIG_CANNON));
    }

    private static AutoAnchorDetector.DetectionResult find(Map<BlockPos, BlockState> world, CannonMode mode) {
        return AutoAnchorDetector.findVerifiedAnchor(VIEWER, mode, -64, 319,
            pos -> world.getOrDefault(pos, Blocks.AIR.defaultBlockState()));
    }

    private static void addPanel(Map<BlockPos, BlockState> world, BlockPos corner, Direction columns) {
        for (int col = 0; col < 9; col++) {
            for (int row = 0; row < 4; row++) {
                world.put(corner.relative(columns, col).above(row), Blocks.REDSTONE_LAMP.defaultBlockState());
            }
        }
    }

    private static void addBarrel(Map<BlockPos, BlockState> world, BlockPos end, Direction barrel) {
        for (int offset = 0; offset < 4; offset++) {
            world.put(end.relative(barrel, offset), Blocks.SNOW.defaultBlockState());
        }
    }
}
