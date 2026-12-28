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
import com.loomoffate.rng.XpSeedSolver;
import com.loomoffate.rng.XpSeedSyncMode;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForgeGuiControllerTest {
    @TempDir
    Path tempDir;

    private LoomOfFateGuiController newController(
        Path configPath,
        ShadowRngManager rngManager,
        TargetHighlightState highlightState,
        AsyncEnchantSearcher searcher
    ) {
        ConfigManager configManager = new ConfigManager(configPath);
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        return new LoomOfFateGuiController(configManager, rngManager, searcher, autoSolve, autoDrop, highlightState);
    }

    private ShadowRngManager newRng() {
        return new ShadowRngManager(
            VelocityEncoding.SHORT_8000,
            TrigTableMode.CLASSIC_FLOAT_TRUNC,
            XpSeedSyncMode.MASKED_LOW_4_ZERO
        );
    }

    @Test
    void getHighlightedSlotHandlesNullKnownXpSeedWithoutUnboxingNpe() {
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(
                tempDir.resolve("loomoffate.json"), newRng(), new TargetHighlightState(), searcher
            );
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
            LoomOfFateGuiController controller = newController(
                tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher
            );
            rngManager.setKnownCurrentXpSeed(Integer.valueOf(12345));
            SearchPlan plan = new SearchPlan(
                SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, 2, 12345,
                new EnchantmentSlotResult(2, 30, Collections.emptyList(), null), 0L
            );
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
            LoomOfFateGuiController controller = newController(
                tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher
            );
            rngManager.setKnownCurrentXpSeed(Integer.valueOf(12345));
            SearchPlan stalePlan = new SearchPlan(
                SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, 2, 12345,
                new EnchantmentSlotResult(2, 30, Collections.emptyList(), null), 0L
            );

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
        LoomOfFateGuiController controller = newController(
            tempDir.resolve("loomoffate.json"), rngManager, new TargetHighlightState(), searcher
        );

        EnchantmentDef protection = new EnchantmentDef(
            "minecraft:protection", "enchantment.protect.all", 0, 1, 4, 10, 1, 11, 12, 11,
            Collections.singleton("minecraft:fire_protection")
        );
        EnchantmentDef fireProt = new EnchantmentDef(
            "minecraft:fire_protection", "enchantment.protect.fire", 1, 1, 4, 5, 10, 8, 18, 8,
            Collections.singleton("minecraft:protection")
        );
        EnchantmentDef featherFalling = new EnchantmentDef(
            "minecraft:feather_falling", "enchantment.protect.fall", 2, 1, 4, 5, 5, 6, 11, 6,
            Collections.<String>emptySet()
        );
        Map<String, EnchantmentDef> byId = new HashMap<String, EnchantmentDef>();
        byId.put(protection.id(), protection);
        byId.put(fireProt.id(), fireProt);
        byId.put(featherFalling.id(), featherFalling);
        Map<Integer, EnchantmentDef> byRegId = new HashMap<Integer, EnchantmentDef>();
        byRegId.put(Integer.valueOf(0), protection);
        byRegId.put(Integer.valueOf(1), fireProt);
        byRegId.put(Integer.valueOf(2), featherFalling);
        EnchantmentRegistrySnapshot registry = new EnchantmentRegistrySnapshot(
            Arrays.asList(protection, fireProt, featherFalling), byId, byRegId
        );
        Set<String> primary = new HashSet<String>(Arrays.asList(
            protection.id(), fireProt.id(), featherFalling.id()
        ));
        EnchantableItemSnapshot boots = new EnchantableItemSnapshot("minecraft:diamond_boots", 10, false, primary);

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
            assertEquals(
                VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES,
                controller.getCurrentDiagnostic().status()
            );
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void junkEditorPersistsToggleAndResetChangesToConfigFile() {
        Path configPath = tempDir.resolve("loomoffate.json");
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        try {
            LoomOfFateGuiController controller = newController(
                configPath, newRng(), new TargetHighlightState(), searcher
            );
            // minecraft:planks is a legacy 1.12.2 default junk item, minecraft:reeds is not.
            assertTrue(controller.toggleJunkItemAllowed("minecraft:reeds"));
            assertFalse(controller.toggleJunkItemAllowed("minecraft:planks"));
            assertTrue(controller.hasCustomJunkRules());
            ConfigManager reloaded = new ConfigManager(configPath);
            reloaded.load();
            assertEquals(Collections.singletonList("minecraft:reeds"), reloaded.get().extraJunkItemIds);
            assertEquals(Collections.singletonList("minecraft:planks"), reloaded.get().protectedItemIds);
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
            LoomOfFateGuiController controller = newController(
                tempDir.resolve("loomoffate.json"), rngManager, highlightState, searcher
            );
            SearchPlan dropPlan = new SearchPlan(
                SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 1, 55555,
                new EnchantmentSlotResult(1, 20, Collections.emptyList(), null), 0L
            );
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

    @Test
    void maskedLow4XpSeedMatchesAndLiftsUniqueSeed() {
        ShadowRngManager rngManager = newRng();
        final int realXpSeed = 0x5A3C7E9B;
        short maskedShort = (short) (realXpSeed & 0xFFFFFFF0);
        assertTrue(rngManager.shortXpSeedMatches(realXpSeed, maskedShort));
        assertFalse(rngManager.shortXpSeedMatches(realXpSeed ^ 0x10, maskedShort));

        int[] costs = new int[]{5, 14, 30};
        List<Integer> lifted = XpSeedSolver.liftMaskedLow4XpSeed(
            maskedShort,
            costs,
            new IntPredicate() {
                @Override
                public boolean test(int candidate) {
                    return candidate == realXpSeed;
                }
            }
        );
        assertEquals(Collections.singletonList(Integer.valueOf(realXpSeed)), lifted);
    }
}
