package dev.selestor1462.cannonencoder.client.easyplace;

import dev.selestor1462.cannonencoder.calc.CodingSlot;
import dev.selestor1462.cannonencoder.client.WorldHighlightRenderer;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EasyPlaceManagerTest {
    @Test
    void observerPlacementLooksInThePlannedDirectionOnAllSixFaces() {
        for (Direction facing : Direction.values()) {
            var rotation = EasyPlaceManager.observerPlacementRotation(facing, 37.0F);
            Vec3 view = Vec3.directionFromRotation(rotation);
            double alignment = view.x * facing.getStepX() + view.y * facing.getStepY() + view.z * facing.getStepZ();
            assertEquals(1.0, alignment, 1.0e-6, facing.getName());
        }
    }

    @Test
    void rayTargetsClosestGhostAlongSightline() {
        Vec3 eye = new Vec3(-2, 0.5, 0.5);
        Vec3 end = new Vec3(6, 0.5, 0.5);
        assertEquals(4.0, WorldHighlightRenderer.ghostHitDistanceSquared(HighlightType.OBSERVER, BlockPos.ZERO, eye, end));
        assertEquals(16.0, WorldHighlightRenderer.ghostHitDistanceSquared(HighlightType.GLASS, BlockPos.ZERO.east(2), eye, end));
    }

    @Test
    void rayDoesNotSelectAdjacentGhostAcrossBlockBoundary() {
        Vec3 eye = new Vec3(-2, 0.5, 1.01);
        Vec3 end = new Vec3(6, 0.5, 1.01);
        assertEquals(Double.POSITIVE_INFINITY, WorldHighlightRenderer.ghostHitDistanceSquared(HighlightType.GLASS, BlockPos.ZERO, eye, end));
        assertEquals(4.0, WorldHighlightRenderer.ghostHitDistanceSquared(HighlightType.OBSERVER, BlockPos.ZERO.south(), eye, end));
    }

    @Test
    void thinRailDoesNotInterceptRayAboveIt() {
        Vec3 eye = new Vec3(-2, 0.5, 0.5);
        Vec3 end = new Vec3(6, 0.5, 0.5);
        assertEquals(Double.POSITIVE_INFINITY, WorldHighlightRenderer.ghostHitDistanceSquared(HighlightType.RAIL, BlockPos.ZERO, eye, end));
    }

    @Test
    void keepsTheExactClickedGlassSlotOnASharedEdge() {
        var glass = candidate(HighlightType.GLASS, BlockPos.ZERO, 9);
        var observer = candidate(HighlightType.OBSERVER, BlockPos.ZERO.east(), 9);
        assertSame(glass, EasyPlaceManager.nearerCandidate(observer, glass, glass.pos()));
        assertSame(glass, EasyPlaceManager.nearerCandidate(glass, observer, glass.pos()));
        assertSame(observer, EasyPlaceManager.nearerCandidate(glass, observer, observer.pos()));
    }

    @Test
    void observerCannotWinAgainstGlassAtAnAmbiguousEdge() {
        var glass = candidate(HighlightType.GLASS, BlockPos.ZERO, 9);
        var observer = candidate(HighlightType.OBSERVER, BlockPos.ZERO.east(), 9);
        assertSame(glass, EasyPlaceManager.nearerCandidate(observer, glass, null));
        assertSame(glass, EasyPlaceManager.nearerCandidate(glass, observer, null));
    }

    @Test
    void aClearlyCloserObserverStillWins() {
        var glass = candidate(HighlightType.GLASS, BlockPos.ZERO, 9);
        var observer = candidate(HighlightType.OBSERVER, BlockPos.ZERO.east(), 4);
        assertSame(observer, EasyPlaceManager.nearerCandidate(glass, observer, glass.pos()));
    }

    private static EasyPlaceManager.EasyPlaceCandidate candidate(HighlightType type, BlockPos pos, double distance) {
        var ghost = new HighlightedBlock(pos, CodingSlot.DIRECTION, type, null, 0, 0, 0);
        return new EasyPlaceManager.EasyPlaceCandidate(ghost, pos, distance);
    }
}
