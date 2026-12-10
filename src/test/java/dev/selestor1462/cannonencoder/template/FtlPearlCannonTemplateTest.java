package dev.selestor1462.cannonencoder.template;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FtlPearlCannonTemplateTest {
    @Test
    void manualAnchorIsTheTemplateOriginEvenBelowZero() {
        BlockPos anchor = new BlockPos(30, -12, 22);
        assertEquals(anchor, FtlPearlCannonTemplate.resolveBaseAnchor(anchor, null));
        assertEquals(-36, FtlPearlCannonTemplate.resolveCannonBaseY(anchor, null));
    }

    @Test
    void keepsUsingAnExplicitPanelEvenBelowZero() {
        BlockPos anchor = new BlockPos(8, -10, 8);
        BlockPos panel = anchor.offset(4, -1, -2);
        assertEquals(panel, FtlPearlCannonTemplate.resolveBaseAnchor(anchor, panel));
        assertEquals(-35, FtlPearlCannonTemplate.resolveCannonBaseY(anchor, panel));
    }
}
