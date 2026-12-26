package dev.selestor1462.cannonencoder;

import dev.selestor1462.cannonencoder.calc.ftl.FtlCalculationResult;
import dev.selestor1462.cannonencoder.calc.ftl.FtlEncodingData;
import dev.selestor1462.cannonencoder.calc.ftl.Vec3d;
import dev.selestor1462.cannonencoder.calc.CalculationResult;
import dev.selestor1462.cannonencoder.state.AnchorState;
import dev.selestor1462.cannonencoder.state.CannonMode;
import dev.selestor1462.cannonencoder.state.ClientStateStore;
import dev.selestor1462.cannonencoder.state.SessionState;
import dev.selestor1462.cannonencoder.state.TargetRecord;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

public class StatePersistenceTest {

    @Test
    public void savedFtlAnchorAndPanelSurviveReload(@TempDir Path tempDir) {
        Path file = tempDir.resolve("cannoncalculator.json");
        String world = "singleplayer:anchor_test";
        AnchorState anchor = new AnchorState(new BlockPos(16, 128, -2), "minecraft:overworld", "ftl_836",
            new BlockPos(14, 129, -5));
        ClientStateStore store = new ClientStateStore(file);
        store.set(world, SessionState.empty().withFtlAnchor(anchor));

        ClientStateStore reloaded = new ClientStateStore(file);
        assertNull(reloaded.get("singleplayer:other_world").ftlAnchor());
        assertEquals(anchor, reloaded.findSavedSession(world).ftlAnchor());
    }

    @Test
    public void acceptsManualFtlAnchorAtSameOriginAndClearsTrajectoryForMovedAnchor() {
        BlockPos lever = new BlockPos(16, 128, 0);
        BlockPos panel = lever.north(4);
        AnchorState anchor = new AnchorState(lever, "minecraft:overworld", "ftl_836", panel);
        FtlCalculationResult calculation = new FtlCalculationResult(0, 0, 0, 0, 0, null, null, null,
            0, false, 0, 0, new Vec3d(100, 256, 200), null);
        SessionState state = SessionState.empty().withFtlAnchor(anchor).withFtlCalculation(calculation);

        SessionState manual = state.withFtlAnchor(new AnchorState(lever, anchor.dimensionId(), anchor.templateId()));
        assertNull(manual.ftlAnchor().panelPos());
        assertEquals(calculation, manual.ftlCalculation());
        assertNotNull(manual.activeCatcherPos());

        SessionState moved = state.withFtlAnchor(new AnchorState(lever.west(2), anchor.dimensionId(), anchor.templateId()));
        assertNull(moved.ftlCalculation());
        assertNull(moved.activeCatcherPos());
    }

    @Test
    public void manualAnchorsPersistAtZeroAndBelowZero(@TempDir Path tempDir) {
        Path file = tempDir.resolve("cannoncalculator.json");
        String world = "singleplayer:manual";
        AnchorState pig = new AnchorState(new BlockPos(-15, -20, 34), "minecraft:overworld", "cannon_v1");
        AnchorState ftl = new AnchorState(new BlockPos(30, 0, 22), "minecraft:the_nether", "ftl_836");
        ClientStateStore store = new ClientStateStore(file);
        store.set(world, SessionState.empty().withAnchor(pig).withFtlAnchor(ftl));

        SessionState saved = new ClientStateStore(file).get(world);
        assertEquals(pig, saved.anchor());
        assertEquals(ftl, saved.ftlAnchor());
    }

    @Test
    public void changingPigLaunchOriginClearsThePreviousCalculation() {
        AnchorState anchor = new AnchorState(new BlockPos(0, -10, 0), "minecraft:overworld", "cannon_v1");
        CalculationResult calculation = new CalculationResult(0, 0, 100, 200, 100, 200, 100, 200,
            1.5, 2.5, 10, 20, 5, 5, 1);
        SessionState state = SessionState.empty().withAnchor(anchor).withLastCalculation(calculation);

        assertEquals(calculation, state.withAnchor(anchor).lastCalculation());
        AnchorState moved = new AnchorState(anchor.pos().east(2), anchor.dimensionId(), anchor.templateId());
        assertNull(state.withAnchor(moved).lastCalculation());
    }

    @Test
    public void testEasyPlaceAndSequentialRailsPersistAcrossRejoin(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");

        // 1. Initial store: default EasyPlace and SequentialRails are false
        ClientStateStore store1 = new ClientStateStore(configFile);
        assertFalse(store1.globalEasyPlace());
        assertFalse(store1.globalSequentialRails());

        String envKey = "singleplayer:my_test_world";
        SessionState state1 = store1.get(envKey);
        assertFalse(state1.easyPlaceEnabled());
        assertFalse(state1.sequentialRails());

        SessionState modified = state1.withEasyPlace(true).withSequentialRails(true);
        store1.set(envKey, modified);

        // 2. Simulate rejoin / reload from disk
        ClientStateStore store2 = new ClientStateStore(configFile);
        assertTrue(store2.globalEasyPlace(), "Global easy place preference should be remembered");
        assertTrue(store2.globalSequentialRails(), "Global sequential rails preference should be remembered");

        SessionState loaded = store2.get(envKey);
        assertNotNull(loaded);
        assertTrue(loaded.easyPlaceEnabled(), "EasyPlace state must be persisted across rejoin");
        assertTrue(loaded.sequentialRails(), "Sequential rails state must be persisted across rejoin");
    }

    @Test
    public void testSequentialRailsDefaultsToFalse(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");
        ClientStateStore store = new ClientStateStore(configFile);
        assertFalse(store.globalSequentialRails());

        SessionState emptyState = store.get("singleplayer:default");
        assertFalse(emptyState.sequentialRails());
    }

    @Test
    public void testDifferentEnvironmentsKeepIndependentSettings(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");
        ClientStateStore store = new ClientStateStore(configFile);

        store.set("server:play.example.com", SessionState.empty().withEasyPlace(true).withSequentialRails(true));
        store.set("singleplayer:test_creative", SessionState.empty().withEasyPlace(false).withSequentialRails(false));

        ClientStateStore reloaded = new ClientStateStore(configFile);
        SessionState serverSession = reloaded.get("server:play.example.com");
        SessionState spSession = reloaded.get("singleplayer:test_creative");

        assertTrue(serverSession.easyPlaceEnabled());
        assertTrue(serverSession.sequentialRails());

        assertFalse(spSession.easyPlaceEnabled());
        assertFalse(spSession.sequentialRails());
    }

    @Test
    public void testTargetRecordCustomLabelAndDeletion(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");
        ClientStateStore store1 = new ClientStateStore(configFile);
        String envKey = "singleplayer:test_world";

        TargetRecord rec1 = new TargetRecord(1000, 2000, CannonMode.FTL_PEARL_CANNON, 0, 1, 2236.0, System.currentTimeMillis(), "Main Base");
        TargetRecord rec2 = new TargetRecord(500, 600, CannonMode.PIG_CANNON, 1, 2, 781.0, System.currentTimeMillis(), "Farm");

        SessionState state = store1.get(envKey).addTarget(rec1).addTarget(rec2);
        store1.set(envKey, state);

        // Reload and verify labels persisted
        ClientStateStore store2 = new ClientStateStore(configFile);
        SessionState loaded = store2.get(envKey);
        assertEquals(2, loaded.targetHistory().size());
        assertEquals("Farm", loaded.targetHistory().get(0).label());
        assertEquals("Main Base", loaded.targetHistory().get(1).label());

        // Update label
        SessionState updatedLabel = loaded.updateTargetLabel(0, 1, CannonMode.FTL_PEARL_CANNON, "Renamed Outpost");
        store2.set(envKey, updatedLabel);

        ClientStateStore store3 = new ClientStateStore(configFile);
        SessionState loaded3 = store3.get(envKey);
        assertEquals("Renamed Outpost", loaded3.targetHistory().get(1).label());

        // Delete rec2 (Farm)
        SessionState deleted = loaded3.removeTarget(loaded3.targetHistory().get(0));
        assertEquals(1, deleted.targetHistory().size());
        assertEquals("Renamed Outpost", deleted.targetHistory().get(0).label());
        store3.set(envKey, deleted);

        ClientStateStore store4 = new ClientStateStore(configFile);
        SessionState loaded4 = store4.get(envKey);
        assertEquals(1, loaded4.targetHistory().size());
        assertEquals(1000, loaded4.targetHistory().get(0).destX());
    }

    @Test
    public void savesIndependentFtlSolutionsForTheSameDestinationInDifferentLamps(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");
        String world = "singleplayer:ftl_history";
        Vec3d catcher = new Vec3d(1409, 255, 2561);
        FtlCalculationResult solution = new FtlCalculationResult(76, 62, 138, 0.9, 24, catcher, catcher, Vec3d.ZERO,
            0, false, 1, 0, catcher, FtlEncodingData.compute(76, 62, 0, false, 1, 0, catcher, 1672));
        Vec3d otherCatcher = new Vec3d(1410, 255, 2561);
        FtlCalculationResult otherSolution = new FtlCalculationResult(72, 65, 137, 0.8, 23, otherCatcher, otherCatcher,
            Vec3d.ZERO, 0, false, 1, 0, otherCatcher, FtlEncodingData.compute(72, 65, 0, false, 1, 0, otherCatcher, 1672));

        TargetRecord first = new TargetRecord(1410.5, 2561, CannonMode.FTL_PEARL_CANNON, 3, 3, 0, 1, "Outpost")
            .withFtlSolution(solution);
        TargetRecord second = new TargetRecord(1410.5, 2561, CannonMode.FTL_PEARL_CANNON, 3, 4, 0, 2)
            .withFtlSolution(otherSolution);
        SessionState state = SessionState.empty().addTarget(first).addTarget(second)
            .updateTargetLabel(3, 3, CannonMode.FTL_PEARL_CANNON, "Renamed");
        new ClientStateStore(configFile).set(world, state);

        List<TargetRecord> saved = new ClientStateStore(configFile).get(world).targetHistory();
        assertEquals(List.of(second, first.withLabel("Renamed")), saved);
        assertEquals("1410.5", saved.get(0).destXText());
        assertEquals("2561", saved.get(0).destZText());
    }

    @Test
    public void testHighlightsVisibleAndCalculationsPersist(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("cannoncalculator.json");
        ClientStateStore store1 = new ClientStateStore(configFile);

        // Default should be true
        assertTrue(store1.globalHighlightsVisible(), "Global highlights default should be true (ON)");

        String envKey = "singleplayer:test_world";
        SessionState state1 = store1.get(envKey);
        assertTrue(state1.highlightsVisible(), "Initial session highlights should default to true (ON)");

        // 1. Set a calculation and keep highlightsVisible true
        dev.selestor1462.cannonencoder.calc.CalculationResult calc = new dev.selestor1462.cannonencoder.calc.CalculationResult(
            0, 0, 100, 200, 100, 200, 100, 200, 1.5, 2.5, 10, 20, 5, 5, 1
        );
        SessionState withCalc = state1.withLastCalculation(calc);
        store1.set(envKey, withCalc);

        // Reload and verify calculation & highlightsVisible persisted
        ClientStateStore store2 = new ClientStateStore(configFile);
        assertTrue(store2.globalHighlightsVisible());
        SessionState loaded2 = store2.get(envKey);
        assertTrue(loaded2.highlightsVisible());
        assertNotNull(loaded2.lastCalculation());
        assertEquals(100, loaded2.lastCalculation().destX());
        assertEquals(200, loaded2.lastCalculation().destZ());

        // 2. User explicitly toggles glowing OFF
        SessionState disabled = loaded2.withHighlightsVisible(false);
        store2.set(envKey, disabled);

        // Reload and verify highlightsVisible stays disabled (false)
        ClientStateStore store3 = new ClientStateStore(configFile);
        assertFalse(store3.globalHighlightsVisible(), "Global highlights should stay false when explicitly disabled");
        SessionState loaded3 = store3.get(envKey);
        assertFalse(loaded3.highlightsVisible(), "Session highlights should stay false when explicitly disabled");
        assertNotNull(loaded3.lastCalculation(), "Calculation should still persist when glowing is disabled");
    }
}
