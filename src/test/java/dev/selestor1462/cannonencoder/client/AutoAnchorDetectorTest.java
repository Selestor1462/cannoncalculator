package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.state.CannonMode;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutoAnchorDetectorTest {
    private static final BlockPos LEVER = new BlockPos(8, 129, 8);
    private static final BlockPos PANEL = new BlockPos(12, 128, 6);
    private static final BlockPos VIEWER = new BlockPos(12, 128, 11);

    @BeforeAll
    static void loadMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void matchesThe836LeverAndPanelFromTheReportedWorld() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        world.put(new BlockPos(8, 127, 6), wallLever());

        var result = find(world, CannonMode.FTL_PEARL_CANNON);
        assertNotNull(result);
        assertEquals(LEVER, result.pos());
        assertEquals(PANEL, result.panelPos());
    }

    @Test
    void rejectsLeverWithoutSignEvenWithAValidPanel() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        world.remove(LEVER.south());

        assertNull(find(world, CannonMode.FTL_PEARL_CANNON));
    }

    @Test
    void rejectsSignedLeverWithPanelTwoBlocksOff() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        for (int col = 0; col < 2; col++) {
            for (int row = 0; row < 4; row++) world.remove(PANEL.east(col).above(row));
        }
        addPanel(world, PANEL.east(2), Direction.EAST);

        assertNull(find(world, CannonMode.FTL_PEARL_CANNON));
    }

    @Test
    void rejectsFtlPanelWithMissingInteriorLamp() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        world.remove(PANEL.east(4).above(2));

        assertNull(find(world, CannonMode.FTL_PEARL_CANNON));
    }

    @Test
    void rejectsTwoVerifiedFtlCannonsEvenWhenOneIsCloser() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        addFtl(world, LEVER.south(10));

        assertNull(find(world, CannonMode.FTL_PEARL_CANNON));
    }

    @Test
    void rejectsCompetingLeverBesideTheSameSign() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        world.put(LEVER.south(2), wallLever());

        assertNull(find(world, CannonMode.FTL_PEARL_CANNON));
    }

    @Test
    void rejectsPanelWhereAChunkHidesTheEdge() {
        Map<BlockPos, BlockState> world = new HashMap<>();
        addFtl(world, LEVER);
        assertFalse(AutoAnchorDetector.isCompletePanel(PANEL, Direction.EAST,
            pos -> pos.getX() >= 16 ? null : world.getOrDefault(pos, Blocks.AIR.defaultBlockState())));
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

    private static void addFtl(Map<BlockPos, BlockState> world, BlockPos lever) {
        world.put(lever, wallLever());
        world.put(lever.west(), Blocks.STONE.defaultBlockState());
        world.put(lever.south(), Blocks.BIRCH_WALL_SIGN.defaultBlockState());
        addPanel(world, lever.offset(4, -1, -2), Direction.EAST);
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

    private static BlockState wallLever() {
        return Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
            .setValue(LeverBlock.FACING, Direction.EAST);
    }
}
