package dev.selestor1462.cannonencoder.template;

import dev.selestor1462.cannonencoder.calc.CalculationResult;
import dev.selestor1462.cannonencoder.calc.CodingSlot;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public record DirectionTemplate(int directionCode, Map<CodingSlot, SlotPattern> slotPatterns, int rotSteps) {
    private static final Set<CodingSlot> REQUIRED_SLOTS = Set.of(
        CodingSlot.DIRECTION,
        CodingSlot.FOURTH_ACCEL,
        CodingSlot.THIRD_ACCEL,
        CodingSlot.SECOND_ACCEL,
        CodingSlot.FIRST_ACCEL
    );

    public DirectionTemplate(int directionCode, Map<CodingSlot, SlotPattern> slotPatterns) {
        this(directionCode, slotPatterns, 0);
    }

    public DirectionTemplate {
        slotPatterns = Map.copyOf(slotPatterns);
    }

    public boolean isConfigured() {
        return this.slotPatterns.keySet().containsAll(REQUIRED_SLOTS);
    }

    public Optional<HighlightPlan> resolve(String templateId, BlockPos anchor, CalculationResult result) {
        return this.resolve(templateId, anchor, result, 0, 0);
    }

    public Optional<HighlightPlan> resolve(String templateId, BlockPos anchor, CalculationResult result, int level, int column) {
        return this.resolve(templateId, anchor, result, level, column, null);
    }

    public Optional<HighlightPlan> resolve(String templateId, BlockPos anchor, CalculationResult result, int level, int column, BlockPos knownPanelPos) {
        if (!this.isConfigured() || anchor == null) {
            return Optional.empty();
        }

        int clampedLevel = Math.max(0, Math.min(3, level));
        int clampedCol = Math.max(0, Math.min(8, column));

        BlockPos panelBottomLeft = knownPanelPos;
        BlockPos lampPos = null;
        if (panelBottomLeft != null) {
            boolean runsAlongX = panelBottomLeft.getX() > anchor.getX();
            lampPos = panelBottomLeft.offset(runsAlongX ? clampedCol : 0, clampedLevel, runsAlongX ? 0 : clampedCol);
        }

        ArrayList<HighlightedBlock> blocks = new ArrayList<>();
        if (result != null) {
            for (CodingSlot slot : REQUIRED_SLOTS) {
                SlotPattern pattern = this.slotPatterns.get(slot);
                if (pattern != null) {
                    blocks.addAll(pattern.resolve(anchor, result, level, column));
                }
            }
        }

        // Add Selected Lamp in the world on the Lamp Selector Panel ONLY if panel is known
        if (lampPos != null) {
            blocks.add(new HighlightedBlock(
                lampPos,
                CodingSlot.DIRECTION,
                HighlightType.SELECTED_LAMP,
                null, 0, clampedLevel, clampedCol, 0xFFFFB300
            ));
        }

        // Add Landing Block for Pig Cannon at destination (Twisting Vines destination indicator)
        if (result != null) {
            int lx = result.landingX();
            int lz = result.landingZ();
            Minecraft mc = Minecraft.getInstance();
            int startY = (mc != null && mc.level != null) ? mc.level.getMaxBuildHeight() - 2 : 256;
            int landY = startY;
            if (mc != null && mc.level != null && mc.level.hasChunkAt(new BlockPos(lx, startY, lz))) {
                landY = dev.selestor1462.cannonencoder.client.WorldHighlightRenderer.findObstacleGroundY(mc.level, lx, startY, lz);
            }
            blocks.add(new HighlightedBlock(
                new BlockPos(lx, landY, lz),
                CodingSlot.DIRECTION,
                HighlightType.TWISTING_VINES,
                null, 0, 0, 0, 0xFF00E5FF
            ));
        }

        return Optional.of(new HighlightPlan(templateId, this.directionCode, blocks, level, column));
    }
}
