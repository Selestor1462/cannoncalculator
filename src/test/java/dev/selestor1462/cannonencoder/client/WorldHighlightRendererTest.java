package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.calc.CodingSlot;
import dev.selestor1462.cannonencoder.state.AnchorState;
import dev.selestor1462.cannonencoder.state.CannonMode;
import dev.selestor1462.cannonencoder.state.SessionState;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldHighlightRendererTest {
    private static final BlockPos ORIGIN = new BlockPos(16, 128, 0);
    private static final ClientSessionContext OVERWORLD = new ClientSessionContext("singleplayer:test", "minecraft:overworld");

    @BeforeAll
    static void loadMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void marksSavedLeverBeforeCalculationInsteadOfSelectorPanel() {
        AnchorState anchor = new AnchorState(ORIGIN, OVERWORLD.dimensionId(), "ftl_836", ORIGIN.west(2));
        SessionState state = SessionState.empty().withFtlAnchor(anchor);

        assertEquals(ORIGIN, WorldHighlightRenderer.anchorMarkerPosition(state, OVERWORLD));
        assertNull(WorldHighlightRenderer.anchorMarkerPosition(state,
            new ClientSessionContext(OVERWORLD.environmentKey(), "minecraft:the_nether")));
        assertNull(WorldHighlightRenderer.anchorMarkerPosition(state.withFtlAnchor(null), OVERWORLD));
    }

    @Test
    void marksTheAnchorForTheActiveCannonMode() {
        AnchorState lever = new AnchorState(ORIGIN, OVERWORLD.dimensionId(), "ftl_836");
        AnchorState snow = new AnchorState(ORIGIN.east(2), OVERWORLD.dimensionId(), "cannon_v1");
        SessionState state = SessionState.empty().withFtlAnchor(lever).withAnchor(snow).withMode(CannonMode.PIG_CANNON);
        assertEquals(snow.pos(), WorldHighlightRenderer.anchorMarkerPosition(state, OVERWORLD));
    }

    @Test
    void marksManualAnchorAtExactHeightEvenWhenOtherHighlightsAreHidden() {
        BlockPos manualPos = new BlockPos(30, 0, 22);
        AnchorState manual = new AnchorState(manualPos, OVERWORLD.dimensionId(), "ftl_836");
        SessionState state = SessionState.empty().withFtlAnchor(manual).withHighlightsVisible(false);
        assertEquals(manualPos, WorldHighlightRenderer.anchorMarkerPosition(state, OVERWORLD));
    }

    @Test
    void stepObserverWaitsForThePlannedNoteBlock() {
        HighlightedBlock note = ghost(ORIGIN, HighlightType.NOTE_BLOCK);
        HighlightedBlock observer = ghost(ORIGIN.above(), HighlightType.OBSERVER);
        List<HighlightedBlock> plan = List.of(note, observer);

        assertTrue(WorldHighlightRenderer.isWaitingForNoteBlock(observer, plan, Blocks.AIR.defaultBlockState()));
        assertTrue(WorldHighlightRenderer.isWaitingForNoteBlock(observer, plan, Blocks.STONE.defaultBlockState()));
        assertFalse(WorldHighlightRenderer.isWaitingForNoteBlock(observer, plan, Blocks.NOTE_BLOCK.defaultBlockState()));
    }

    @Test
    void stepIgnoresObserversWithoutANoteBlockDirectlyBelow() {
        HighlightedBlock observer = ghost(ORIGIN.above(), HighlightType.OBSERVER);
        HighlightedBlock otherNote = ghost(ORIGIN.east(), HighlightType.NOTE_BLOCK);
        HighlightedBlock glass = ghost(ORIGIN, HighlightType.GLASS);
        assertFalse(WorldHighlightRenderer.isWaitingForNoteBlock(observer, List.of(otherNote, glass), Blocks.AIR.defaultBlockState()));
    }

    private static HighlightedBlock ghost(BlockPos pos, HighlightType type) {
        return new HighlightedBlock(pos, CodingSlot.FTL_ANGLE, type, Direction.DOWN, 0, 0, 0);
    }
}
