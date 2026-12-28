package com.loomoffate.gui;

import com.loomoffate.action.AutoDropExecutor;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.action.TargetHighlightState;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.enchant.AsyncEnchantSearcher;
import com.loomoffate.enchant.EnchantableItemSnapshot;
import com.loomoffate.enchant.EnchantmentDef;
import com.loomoffate.enchant.EnchantmentRegistrySnapshot;
import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.enchant.VanillaEnchantSimulator;
import com.loomoffate.rng.ShadowRngManager;
import com.loomoffate.rng.TrigTableMode;
import com.loomoffate.rng.VelocityEncoding;
import com.loomoffate.rng.XpSeedSyncMode;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoomOfFateGuiControllerTest {
    @TempDir
    Path tempDir;

    private LoomOfFateGuiController newController(Path configPath, ShadowRngManager rngManager, TargetHighlightState highlightState, AsyncEnchantSearcher searcher) {
        ConfigManager configManager = new ConfigManager(configPath);
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        return new LoomOfFateGuiController(configManager, rngManager, searcher, autoSolve, autoDrop, highlightState);
    }

    private ShadowRngManager newRng() {
        return new ShadowRngManager(VelocityEncoding.SHORT_8000, TrigTableMode.CLASSIC_FLOAT_TRUNC, XpSeedSyncMode.LOW_16_BITS);
    }

    @Test
    void getHighlightedSlotHandlesNullKnownXpSeedWithoutUnboxingNpe() {
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(tempDir.resolve("loomoffate.json"), newRng(), new TargetHighlightState(), searcher);
            assertEquals(-1, controller.getHighlightedSlot());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void getHighlightedSlotReturnsTargetSlotWhenKnownXpSeedMatchesActivePlan() {
        ShadowRngManager rngManager = newRng();
        TargetHighlightState highlightState = new TargetHighlightState();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher);
            rngManager.setKnownCurrentXpSeed(12345);
            SearchPlan plan = new SearchPlan(SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, 2, 12345, new EnchantmentSlotResult(2, 30, List.of(), null), 0L);
            highlightState.setActivePlan(plan);
            assertEquals(2, controller.getHighlightedSlot());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void changingFiltersClearsStaleActivePlanAndHighlight() {
        ShadowRngManager rngManager = newRng();
        TargetHighlightState highlightState = new TargetHighlightState();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher);
            rngManager.setKnownCurrentXpSeed(12345);
            SearchPlan stalePlan = new SearchPlan(SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, 2, 12345, new EnchantmentSlotResult(2, 30, List.of(), null), 0L);

            highlightState.setActivePlan(stalePlan);
            controller.cycleRequiredLevel("minecraft:feather_falling", 4, 1);
            assertNull(highlightState.getActivePlan());
            assertEquals(-1, controller.getHighlightedSlot());

            highlightState.setActivePlan(stalePlan);
            controller.toggleExcluded("minecraft:fire_protection");
            assertNull(highlightState.getActivePlan());

            highlightState.setActivePlan(stalePlan);
            controller.clearFilter();
            assertNull(highlightState.getActivePlan());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void selectingImpossibleCombinationsImmediatelyDiagnosesAndDisablesSearch() {
        ShadowRngManager rngManager = newRng();
        rngManager.setSyncedState(0x123456789ABCL, "test");
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        LoomOfFateGuiController controller = newController(tempDir.resolve("loomoffate.json"), rngManager, new TargetHighlightState(), searcher);

        EnchantmentDef protection = new EnchantmentDef("minecraft:protection", "enchantment.minecraft.protection", 1, 1, 4, 10, 1, 11, 12, 11, Set.of("minecraft:fire_protection"));
        EnchantmentDef fireProt = new EnchantmentDef("minecraft:fire_protection", "enchantment.minecraft.fire_protection", 2, 1, 4, 5, 10, 8, 18, 8, Set.of("minecraft:protection"));
        EnchantmentDef featherFalling = new EnchantmentDef("minecraft:feather_falling", "enchantment.minecraft.feather_falling", 3, 1, 4, 5, 5, 6, 11, 6, Set.of());
        EnchantmentRegistrySnapshot registry = new EnchantmentRegistrySnapshot(
            List.of(protection, fireProt, featherFalling),
            Map.of(protection.id(), protection, fireProt.id(), fireProt, featherFalling.id(), featherFalling),
            Map.of(1, protection, 2, fireProt, 3, featherFalling)
        );
        EnchantableItemSnapshot boots = new EnchantableItemSnapshot("minecraft:diamond_boots", 10, false, Set.of(protection.id(), fireProt.id(), featherFalling.id()));

        try {
            controller.setContextForTesting(15, boots, registry);
            controller.cycleRequiredLevel(protection.id(), protection.maxLevel(), -1);
            assertTrue(controller.canSearch());
            VanillaEnchantSimulator.FilterDiagnostic firePreview = controller.previewCandidateDiagnostic(fireProt.id(), 1);
            assertNotNull(firePreview);
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE, firePreview.status());
            controller.cycleRequiredLevel(featherFalling.id(), featherFalling.maxLevel(), -1);
            assertTrue(controller.isCurrentFilterImpossible());
            assertFalse(controller.canSearch());
            controller.clearFilter();
            controller.setContextForTesting(0, boots, registry);
            controller.cycleRequiredLevel(protection.id(), protection.maxLevel(), -1);
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES, controller.getCurrentDiagnostic().status());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void junkEditorPersistsToggleAndResetChangesToConfigFile() {
        Path configPath = tempDir.resolve("loomoffate.json");
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(configPath, newRng(), new TargetHighlightState(), searcher);
            assertTrue(controller.toggleJunkItemAllowed("minecraft:sugar_cane"));
            assertFalse(controller.toggleJunkItemAllowed("minecraft:cobblestone"));
            assertTrue(controller.hasCustomJunkRules());
            ConfigManager reloaded = new ConfigManager(configPath);
            reloaded.load();
            assertEquals(List.of("minecraft:sugar_cane"), reloaded.get().extraJunkItemIds);
            assertEquals(List.of("minecraft:cobblestone"), reloaded.get().protectedItemIds);
            controller.resetJunkWhitelistDefaults();
            assertFalse(controller.hasCustomJunkRules());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void resumeDropHelpersTrackRemainingCountsAndMultiBatchBoundaries() {
        ShadowRngManager rngManager = newRng();
        rngManager.setSyncedState(0x2468ACE13579L, "test");
        TargetHighlightState highlightState = new TargetHighlightState();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher);
            SearchPlan dropPlan = new SearchPlan(SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 1, 55555, new EnchantmentSlotResult(1, 20, List.of(), null), 0L);
            highlightState.setActivePlan(dropPlan);
            highlightState.decrementRemainingDrops();
            highlightState.decrementRemainingDrops();
            assertEquals(8, controller.getActionableRemainingDrops());
            assertTrue(controller.isResumingPartialDrops());
            assertTrue(LoomOfFateGuiController.isMultiBatchExpected(3, 8));
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(8, 8));
        } finally {
            searcher.shutdown();
        }
    }
}
