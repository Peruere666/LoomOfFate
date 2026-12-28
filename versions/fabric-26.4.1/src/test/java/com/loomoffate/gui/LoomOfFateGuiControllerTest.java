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

    @Test
    void getHighlightedSlotHandlesNullKnownXpSeedWithoutUnboxingNpe() {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );
        try {
            assertEquals(-1, controller.getHighlightedSlot());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void getHighlightedSlotReturnsTargetSlotWhenKnownXpSeedMatchesActivePlan() {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );
        try {
            rngManager.setKnownCurrentXpSeed(12345);
            EnchantmentSlotResult slotResult = new EnchantmentSlotResult(2, 30, List.of(), null);
            SearchPlan plan = new SearchPlan(
                SearchPlan.PlanKind.CURRENT_TABLE,
                0,
                0,
                false,
                2,
                12345,
                slotResult,
                0L
            );
            highlightState.setActivePlan(plan);

            assertEquals(2, controller.getHighlightedSlot());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void changingFiltersClearsStaleActivePlanAndHighlight() {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );
        try {
            rngManager.setKnownCurrentXpSeed(12345);
            EnchantmentSlotResult slotResult = new EnchantmentSlotResult(2, 30, List.of(), null);
            SearchPlan stalePlan = new SearchPlan(
                SearchPlan.PlanKind.CURRENT_TABLE,
                0,
                0,
                false,
                2,
                12345,
                slotResult,
                0L
            );

            highlightState.setActivePlan(stalePlan);
            assertEquals(2, controller.getHighlightedSlot());
            controller.cycleRequiredLevel("minecraft:feather_falling", 4, 1);
            assertNull(highlightState.getActivePlan());
            assertEquals(-1, controller.getHighlightedSlot());

            highlightState.setActivePlan(stalePlan);
            assertEquals(2, controller.getHighlightedSlot());
            controller.toggleExcluded("minecraft:fire_protection");
            assertNull(highlightState.getActivePlan());
            assertEquals(-1, controller.getHighlightedSlot());

            highlightState.setActivePlan(stalePlan);
            assertEquals(2, controller.getHighlightedSlot());
            controller.clearFilter();
            assertNull(highlightState.getActivePlan());
            assertEquals(-1, controller.getHighlightedSlot());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void selectingImpossibleCombinationsImmediatelyDiagnosesAndDisablesSearch() {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        rngManager.setSyncedState(0x123456789ABCL, "test");
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );

        EnchantmentDef protection = new EnchantmentDef(
            "minecraft:protection", "enchantment.minecraft.protection", 1,
            1, 4, 10, 1, 11, 12, 11, Set.of("minecraft:fire_protection")
        );
        EnchantmentDef fireProt = new EnchantmentDef(
            "minecraft:fire_protection", "enchantment.minecraft.fire_protection", 2,
            1, 4, 5, 10, 8, 18, 8, Set.of("minecraft:protection")
        );
        EnchantmentDef featherFalling = new EnchantmentDef(
            "minecraft:feather_falling", "enchantment.minecraft.feather_falling", 3,
            1, 4, 5, 5, 6, 11, 6, Set.of()
        );
        EnchantmentDef unbreaking = new EnchantmentDef(
            "minecraft:unbreaking", "enchantment.minecraft.unbreaking", 4,
            1, 3, 5, 5, 8, 55, 8, Set.of()
        );
        List<EnchantmentDef> defs = List.of(protection, fireProt, featherFalling, unbreaking);
        EnchantmentRegistrySnapshot registry = new EnchantmentRegistrySnapshot(
            defs,
            Map.of(
                protection.id(), protection,
                fireProt.id(), fireProt,
                featherFalling.id(), featherFalling,
                unbreaking.id(), unbreaking
            ),
            Map.of(1, protection, 2, fireProt, 3, featherFalling, 4, unbreaking)
        );
        EnchantableItemSnapshot boots = new EnchantableItemSnapshot(
            "minecraft:diamond_boots", 10, false,
            Set.of(protection.id(), fireProt.id(), featherFalling.id(), unbreaking.id())
        );

        try {
            int rev0 = controller.getFilterRevision();
            controller.setContextForTesting(15, boots, registry);
            assertTrue(controller.getFilterRevision() > rev0);

            // 1. 选保护 IV：15 书架下可行
            controller.cycleRequiredLevel(protection.id(), protection.maxLevel(), -1); // 0 -> 4
            assertEquals(4, controller.getRequiredLevel(protection.id()));
            assertFalse(controller.isCurrentFilterImpossible());
            assertTrue(controller.canSearch());

            // 2. 逐行预判：火焰保护 1 级互斥冲突；摔落缓冲 4 级区间无交集；耐久 1 级不冲突
            VanillaEnchantSimulator.FilterDiagnostic firePreview = controller.previewCandidateDiagnostic(fireProt.id(), 1);
            assertNotNull(firePreview);
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE, firePreview.status());
            assertTrue(firePreview.involvesEnchantment(fireProt.id()));

            VanillaEnchantSimulator.FilterDiagnostic ff4Preview = controller.previewCandidateDiagnostic(featherFalling.id(), 4);
            assertNotNull(ff4Preview);
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, ff4Preview.status());
            assertTrue(ff4Preview.involvesEnchantment(featherFalling.id()));

            VanillaEnchantSimulator.FilterDiagnostic unbPreview = controller.previewCandidateDiagnostic(unbreaking.id(), 1);
            assertNotNull(unbPreview);
            assertTrue(unbPreview.isFeasible());

            // 3. 未点「搜索目标」，直接勾选摔落缓冲 IV -> 立刻诊断区间无交集并禁用搜索按钮
            controller.cycleRequiredLevel(featherFalling.id(), featherFalling.maxLevel(), -1); // 0 -> 4
            assertTrue(controller.isCurrentFilterImpossible());
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, controller.getCurrentDiagnostic().status());
            assertTrue(controller.isEnchantmentInConflict(protection.id()));
            assertTrue(controller.isEnchantmentInConflict(featherFalling.id()));
            assertFalse(controller.isEnchantmentInConflict(unbreaking.id()));
            assertFalse(controller.canSearch());

            // 4. 清空后选互斥组合 -> 立刻诊断 IMPOSSIBLE_EXCLUSIVE 并禁用搜索
            controller.clearFilter();
            assertFalse(controller.isCurrentFilterImpossible());
            controller.cycleRequiredLevel(protection.id(), protection.maxLevel(), 1);
            controller.cycleRequiredLevel(fireProt.id(), fireProt.maxLevel(), 1);
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE, controller.getCurrentDiagnostic().status());
            assertFalse(controller.canSearch());

            // 5. 书架不足：0 书架勾选保护 IV -> 立刻诊断 IMPOSSIBLE_BOOKSHELVES，补到 15 书架恢复可行
            controller.clearFilter();
            controller.setContextForTesting(0, boots, registry);
            controller.cycleRequiredLevel(protection.id(), protection.maxLevel(), -1); // 0 -> 4
            assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES, controller.getCurrentDiagnostic().status());
            assertTrue(controller.getCurrentDiagnostic().insufficientBookshelves());
            assertFalse(controller.canSearch());

            controller.setContextForTesting(15, boots, registry);
            assertFalse(controller.isCurrentFilterImpossible());
            assertTrue(controller.canSearch());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void junkEditorPersistsToggleAndResetChangesToConfigFile() {
        Path configPath = tempDir.resolve("loomoffate.json");
        ConfigManager configManager = new ConfigManager(configPath);
        ShadowRngManager rngManager = new ShadowRngManager();
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );
        try {
            assertFalse(controller.isJunkEditorOpen());
            controller.toggleJunkEditor();
            assertTrue(controller.isJunkEditorOpen());
            assertFalse(controller.hasCustomJunkRules());

            // 1. 新增自定义杂物 + 屏蔽默认杂物并立刻落盘
            assertTrue(controller.toggleJunkItemAllowed("minecraft:sugar_cane"));
            assertFalse(controller.toggleJunkItemAllowed("minecraft:cobblestone"));
            assertTrue(controller.hasCustomJunkRules());
            assertEquals(1, controller.getCustomExtraJunkCount());
            assertEquals(1, controller.getProtectedJunkCount());

            ConfigManager reloaded = new ConfigManager(configPath);
            reloaded.load();
            assertEquals(List.of("minecraft:sugar_cane"), reloaded.get().extraJunkItemIds);
            assertEquals(List.of("minecraft:cobblestone"), reloaded.get().protectedItemIds);

            // 2. 恢复默认并立刻落盘
            controller.resetJunkWhitelistDefaults();
            assertFalse(controller.hasCustomJunkRules());
            assertEquals(0, controller.getCustomExtraJunkCount());
            assertEquals(0, controller.getProtectedJunkCount());

            ConfigManager reloadedAfterReset = new ConfigManager(configPath);
            reloadedAfterReset.load();
            assertTrue(reloadedAfterReset.get().extraJunkItemIds.isEmpty());
            assertTrue(reloadedAfterReset.get().protectedItemIds.isEmpty());
        } finally {
            searcher.shutdown();
        }
    }

    @Test
    void resumeDropHelpersTrackRemainingCountsAndMultiBatchBoundaries() {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        rngManager.setSyncedState(0x2468ACE13579L, "test");
        AsyncEnchantSearcher searcher = new AsyncEnchantSearcher();
        TargetHighlightState highlightState = new TargetHighlightState();
        AutoSolveController autoSolve = new AutoSolveController(rngManager, configManager);
        AutoDropExecutor autoDrop = new AutoDropExecutor(rngManager, configManager, highlightState);
        LoomOfFateGuiController controller = new LoomOfFateGuiController(
            configManager,
            rngManager,
            searcher,
            autoSolve,
            autoDrop,
            highlightState
        );
        try {
            EnchantmentSlotResult slotResult = new EnchantmentSlotResult(1, 20, List.of(), null);

            // 1. 无计划
            assertEquals(0, controller.getActionableRemainingDrops());
            assertFalse(controller.isResumingPartialDrops());
            assertFalse(controller.canStartAutoDrop());

            // 2. 全量未丢 (DROP_THEN_REFRESH, 10 drops)
            SearchPlan dropPlan = new SearchPlan(
                SearchPlan.PlanKind.DROP_THEN_REFRESH,
                0,
                10,
                true,
                1,
                55555,
                slotResult,
                0L
            );
            highlightState.setActivePlan(dropPlan);
            assertEquals(10, controller.getActionableRemainingDrops());
            assertFalse(controller.isResumingPartialDrops());
            assertTrue(controller.canStartAutoDrop());

            // 3. 部分已丢 (剩 7/10)
            highlightState.decrementRemainingDrops();
            highlightState.decrementRemainingDrops();
            highlightState.decrementRemainingDrops();
            assertEquals(7, controller.getActionableRemainingDrops());
            assertTrue(controller.isResumingPartialDrops());
            assertTrue(controller.canStartAutoDrop());

            // 4. 全部丢完 (剩 0/10)
            for (int i = 0; i < 7; i++) {
                highlightState.decrementRemainingDrops();
            }
            assertEquals(0, controller.getActionableRemainingDrops());
            assertFalse(controller.isResumingPartialDrops());
            assertFalse(controller.canStartAutoDrop());

            // 5. 前置垫附魔尚未完成 (PAD_AND_DROP, prePad=1, drops=6) -> 即使减过丢物也不视为续丢
            SearchPlan padPlan = new SearchPlan(
                SearchPlan.PlanKind.PAD_AND_DROP,
                1,
                6,
                true,
                2,
                66666,
                slotResult,
                0L
            );
            highlightState.setActivePlan(padPlan);
            assertEquals(6, controller.getActionableRemainingDrops());
            assertFalse(controller.isResumingPartialDrops());
            highlightState.decrementRemainingDrops();
            assertEquals(5, controller.getActionableRemainingDrops());
            assertFalse(controller.isResumingPartialDrops());

            // 6. 完成前置垫附魔后，剩余 5/6 -> 识别为续丢
            highlightState.onPlayerEnchanted(77777);
            assertTrue(controller.isResumingPartialDrops());
            assertTrue(controller.canStartAutoDrop());

            // 7. isMultiBatchExpected 边界判定
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(0, 10));
            assertTrue(LoomOfFateGuiController.isMultiBatchExpected(1, 10));
            assertTrue(LoomOfFateGuiController.isMultiBatchExpected(9, 10));
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(10, 10));
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(20, 10));
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(3, 0));
            assertFalse(LoomOfFateGuiController.isMultiBatchExpected(3, -1));
        } finally {
            searcher.shutdown();
        }
    }
}
