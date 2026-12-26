package com.loomoffate.action;

import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.rng.RngStatus;
import com.loomoffate.rng.ShadowRngManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JunkWhitelistAndSafetyTest {

    @Test
    void configDefaultsAndSanitizeClampBounds() {
        LoomOfFateConfig cfg = new LoomOfFateConfig();
        assertEquals(2, cfg.dropIntervalTicks);
        assertEquals(1, cfg.dropsPerTick);
        assertEquals(2000, cfg.defaultMaxDrops);
        assertTrue(cfg.enablePadEnchantCombo);
        assertEquals(8, cfg.padEnchantPenaltyDrops);
        assertTrue(cfg.sidebarExpanded);
        assertTrue(cfg.showFullTooltipOnCurrent);

        cfg.dropIntervalTicks = 999;
        cfg.dropsPerTick = 0;
        cfg.defaultMaxDrops = 5_000_000;
        cfg.padEnchantPenaltyDrops = -5;
        cfg.extraJunkItemIds = Arrays.asList("  NETHERRACK ", null, "", "minecraft:netherrack", "sandstone");
        cfg.protectedItemIds = Arrays.asList("Cobblestone", "minecraft:COBBLESTONE", "  ");
        cfg.sanitize();

        assertEquals(LoomOfFateConfig.MAX_DROP_INTERVAL_TICKS, cfg.dropIntervalTicks);
        assertEquals(LoomOfFateConfig.MIN_DROPS_PER_TICK, cfg.dropsPerTick);
        assertEquals(LoomOfFateConfig.MAX_DEFAULT_MAX_DROPS, cfg.defaultMaxDrops);
        assertEquals(LoomOfFateConfig.MIN_PAD_PENALTY_DROPS, cfg.padEnchantPenaltyDrops);
        assertEquals(List.of("minecraft:netherrack", "minecraft:sandstone"), cfg.extraJunkItemIds);
        assertEquals(List.of("minecraft:cobblestone"), cfg.protectedItemIds);

        cfg.dropIntervalTicks = -10;
        cfg.dropsPerTick = 12;
        cfg.defaultMaxDrops = 0;
        cfg.padEnchantPenaltyDrops = 9999;
        cfg.extraJunkItemIds = null;
        cfg.protectedItemIds = null;
        cfg.sanitize();

        assertEquals(LoomOfFateConfig.MIN_DROP_INTERVAL_TICKS, cfg.dropIntervalTicks);
        assertEquals(LoomOfFateConfig.MAX_DROPS_PER_TICK, cfg.dropsPerTick);
        assertEquals(LoomOfFateConfig.MIN_DEFAULT_MAX_DROPS, cfg.defaultMaxDrops);
        assertEquals(LoomOfFateConfig.MAX_PAD_PENALTY_DROPS, cfg.padEnchantPenaltyDrops);
        assertNotNull(cfg.extraJunkItemIds);
        assertNotNull(cfg.protectedItemIds);
        assertTrue(cfg.extraJunkItemIds.isEmpty());
        assertTrue(cfg.protectedItemIds.isEmpty());
    }

    @Test
    void configManagerRoundTripAndCorruptJsonFallback(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve("loomoffate.json");
        ConfigManager manager = new ConfigManager(configFile);
        manager.load();
        assertTrue(Files.exists(configFile));

        LoomOfFateConfig cfg = manager.get();
        cfg.dropIntervalTicks = 5;
        cfg.dropsPerTick = 3;
        cfg.sidebarExpanded = false;
        cfg.extraJunkItemIds = List.of("end_stone");
        cfg.protectedItemIds = List.of("dirt");
        manager.save();

        ConfigManager reloaded = new ConfigManager(configFile);
        reloaded.load();
        assertEquals(5, reloaded.get().dropIntervalTicks);
        assertEquals(3, reloaded.get().dropsPerTick);
        assertFalse(reloaded.get().sidebarExpanded);
        assertEquals(List.of("minecraft:end_stone"), reloaded.get().extraJunkItemIds);
        assertEquals(List.of("minecraft:dirt"), reloaded.get().protectedItemIds);

        Files.writeString(configFile, "{not-valid-json", StandardCharsets.UTF_8);
        reloaded.load();
        assertEquals(2, reloaded.get().dropIntervalTicks);
        assertEquals(1, reloaded.get().dropsPerTick);
        assertTrue(reloaded.get().sidebarExpanded);
    }

    @Test
    void whitelistAllowsAllDefaultJunkAndBlocksValuables() {
        LoomOfFateConfig cfg = new LoomOfFateConfig();
        List<String> expectedDefaults = List.of(
            "minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:dirt",
            "minecraft:coarse_dirt", "minecraft:sand", "minecraft:red_sand",
            "minecraft:gravel", "minecraft:netherrack", "minecraft:stone",
            "minecraft:deepslate", "minecraft:granite", "minecraft:diorite",
            "minecraft:andesite", "minecraft:tuff", "minecraft:basalt",
            "minecraft:blackstone", "minecraft:rotten_flesh", "minecraft:wheat_seeds",
            "minecraft:stick", "minecraft:oak_planks", "minecraft:spruce_planks",
            "minecraft:birch_planks", "minecraft:kelp", "minecraft:snowball"
        );
        for (String id : expectedDefaults) {
            assertTrue(JunkItemWhitelist.isItemIdAllowed(id, cfg), "Expected allowed: " + id);
        }

        List<String> valuables = List.of(
            "minecraft:diamond", "minecraft:netherite_ingot", "minecraft:enchanted_golden_apple",
            "minecraft:shulker_box", "minecraft:elytra", "minecraft:totem_of_undying",
            "minecraft:beacon", "minecraft:nether_star", "minecraft:diamond_pickaxe",
            "minecraft:enchanted_book", "minecraft:bundle", ""
        );
        for (String id : valuables) {
            assertFalse(JunkItemWhitelist.isItemIdAllowed(id, cfg), "Expected blocked: " + id);
        }
    }

    @Test
    void whitelistSupportsExtrasAndPrioritizesProtectedList() {
        LoomOfFateConfig cfg = new LoomOfFateConfig();
        cfg.extraJunkItemIds = List.of("end_stone", "minecraft:clay_ball");
        cfg.protectedItemIds = List.of("cobblestone", "clay_ball");

        assertTrue(JunkItemWhitelist.isItemIdAllowed("minecraft:end_stone", cfg));
        assertTrue(JunkItemWhitelist.isItemIdAllowed("END_STONE", cfg));
        assertFalse(JunkItemWhitelist.isItemIdAllowed("minecraft:cobblestone", cfg));
        assertFalse(JunkItemWhitelist.isItemIdAllowed("minecraft:clay_ball", cfg));
    }

    @Test
    void whitelistMetadataRejectsAnySpecialOrValuableFlag() {
        LoomOfFateConfig cfg = new LoomOfFateConfig();
        assertTrue(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, false, false, false, false, false, cfg));

        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            true, "minecraft:cobblestone", false, false, false, false, false, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", true, false, false, false, false, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, true, false, false, false, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, true, false, false, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, true, false, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, false, true, false, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, false, false, true, false, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, false, false, false, true, false, cfg));
        assertFalse(JunkItemWhitelist.isSafeJunkMetadata(
            false, "minecraft:cobblestone", false, false, false, false, false, false, false, true, cfg));
    }

    @Test
    void safetyGuardDetectsMovementScreenHazardDesyncAndNoJunk() {
        // 正常静止状态
        assertEquals(Optional.empty(), ActionSafetyGuard.evaluateState(
            10.0, 64.0, -5.0, 20.0f,
            10.03, 64.0, -5.02, 20.0f, 0, true,
            false, false, false, false,
            RngStatus.SYNCED, false, true
        ));

        // 坐标位移 > 0.05
        assertTrue(ActionSafetyGuard.hasExceededDisplacement(0, 0, 0, 0.051, 0, 0, 0.05));
        assertTrue(ActionSafetyGuard.hasExceededDisplacement(0, 0, 0, 0.03, 0.03, 0.03, 0.05));
        assertFalse(ActionSafetyGuard.hasExceededDisplacement(0, 0, 0, 0.049, 0, 0, 0.05));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_MOVED), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f,
            0.06, 64, 0, 20.0f, 0, true,
            false, false, false, false,
            RngStatus.SYNCED, false, true
        ));

        // 打开任意屏幕（含 ESC 暂停菜单）
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_SCREEN_OPENED), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f,
            0, 64, 0, 20.0f, 0, true,
            true, false, false, false,
            RngStatus.SYNCED, false, true
        ));

        // 失步检查：推进任务中止，求解阶段允许
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_DESYNC), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f,
            0, 64, 0, 20.0f, 0, true,
            false, false, false, false,
            RngStatus.DESYNCED, false, true
        ));
        assertEquals(Optional.empty(), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f,
            0, 64, 0, 20.0f, 0, true,
            false, false, false, false,
            RngStatus.DESYNCED, true, true
        ));

        // 受伤 / 死亡 / 疾跑 / 涉水 / 进食
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 19.0f, 0, true, false, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 2, true, false, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, false, false, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true, false, true, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true, false, false, true, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true, false, false, false, true, RngStatus.SYNCED, false, true));

        // 杂物耗尽
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_NO_JUNK), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true, false, false, false, false, RngStatus.SYNCED, false, false));
    }

    @Test
    void targetHighlightStateTransitionsAcrossAllPlanKinds() {
        TargetHighlightState state = new TargetHighlightState();

        // 1. CURRENT_TABLE：立即高亮
        EnchantmentSlotResult slot2Result = new EnchantmentSlotResult(2, 30, List.of(), null);
        SearchPlan current = new SearchPlan(
            SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, 2, 0x12345678, slot2Result, 1L);
        state.setActivePlan(current);
        assertEquals(2, state.getHighlightedSlotOrNegativeOne(0x12345678));
        assertEquals(-1, state.getHighlightedSlotOrNegativeOne(0x00000001));
        state.onPlayerEnchanted(0x76543210);
        assertNull(state.getActivePlan());
        assertEquals(-1, state.getHighlightedSlotOrNegativeOne(0x12345678));

        // 2. DROP_THEN_REFRESH：丢物 -> 刷新命中 -> 高亮 -> 目标附魔清除
        EnchantmentSlotResult slot1Result = new EnchantmentSlotResult(1, 20, List.of(), null);
        SearchPlan dropPlan = new SearchPlan(
            SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 2, true, 1, 0xCAFEBABE, slot1Result, 5L);
        state.setActivePlan(dropPlan);
        assertEquals(-1, state.getHighlightedSlotOrNegativeOne(0xCAFEBABE));
        state.decrementRemainingDrops();
        assertEquals(1, state.getRemainingDrops());
        state.decrementRemainingDrops();
        assertEquals(0, state.getRemainingDrops());
        assertEquals(-1, state.getHighlightedSlotOrNegativeOne(0xCAFEBABE)); // 仍需 1 次刷新附魔

        state.onPlayerEnchanted(0xCAFEBABE);
        assertEquals(1, state.getHighlightedSlotOrNegativeOne(0xCAFEBABE));
        state.onPlayerEnchanted(0x11111111); // 执行最终目标附魔
        assertNull(state.getActivePlan());

        // 3. PAD_AND_DROP：前置垫附魔 -> 丢物 -> 刷新失败自动清除
        EnchantmentSlotResult slot0Result = new EnchantmentSlotResult(0, 7, List.of(), null);
        SearchPlan padPlan = new SearchPlan(
            SearchPlan.PlanKind.PAD_AND_DROP, 1, 1, true, 0, 0x0BADF00D, slot0Result, 9L);
        state.setActivePlan(padPlan);
        assertEquals(1, state.getRemainingPrePads());
        state.onPlayerEnchanted(0x22222222);
        assertEquals(0, state.getRemainingPrePads());
        state.decrementRemainingDrops();
        state.onPlayerEnchanted(0x33333333); // 刷新种子不匹配，安全清除
        assertNull(state.getActivePlan());
        assertEquals(-1, state.getHighlightedSlotOrNegativeOne(0x0BADF00D));
    }

    @Test
    void actionStatusSnapshotCopiesArgsDefensively() {
        Object[] args = new Object[]{1, 3};
        ActionStatusSnapshot snap = new ActionStatusSnapshot(
            ActionPhase.DROP_RUNNING, 1, 3, "loomoffate.hud.dropping_progress", args);
        args[0] = 999;
        assertEquals(1, snap.messageArgs()[0]);

        ActionStatusSnapshot idle = ActionStatusSnapshot.idle();
        assertEquals(ActionPhase.IDLE, idle.phase());
        assertEquals("", idle.messageKey());
        assertEquals(0, idle.messageArgs().length);
    }

    @Test
    void cancelWhileIdleIsNoOpWithoutSpammingStatus(@TempDir Path tempDir) {
        ConfigManager configManager = new ConfigManager(tempDir.resolve("loomoffate.json"));
        ShadowRngManager rngManager = new ShadowRngManager();
        TargetHighlightState highlightState = new TargetHighlightState();

        AutoSolveController solveController = new AutoSolveController(rngManager, configManager);
        assertFalse(solveController.isRunning());
        solveController.cancel(null, ActionSafetyGuard.ABORT_USER_CANCEL);
        assertEquals(ActionPhase.IDLE, solveController.getStatus().phase());
        assertEquals("", solveController.getStatus().messageKey());
        assertEquals(RngStatus.UNSYNCED, rngManager.getStatus());

        AutoDropExecutor dropExecutor = new AutoDropExecutor(rngManager, configManager, highlightState);
        assertFalse(dropExecutor.isRunning());
        dropExecutor.cancel(null, ActionSafetyGuard.ABORT_USER_CANCEL);
        assertEquals(ActionPhase.IDLE, dropExecutor.getStatus().phase());
        assertEquals("", dropExecutor.getStatus().messageKey());
    }

    @Test
    void junkRuleMutationsSupportToggleSetResetAndOrderedDefaults() {
        List<String> defaults = JunkItemWhitelist.getOrderedDefaultJunkItemIds();
        assertEquals(24, defaults.size());
        assertEquals(24, defaults.stream().distinct().count());

        LoomOfFateConfig cfg = new LoomOfFateConfig();
        assertEquals(JunkItemWhitelist.JunkRuleState.DEFAULT_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:cobblestone", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.NOT_ALLOWED, JunkItemWhitelist.getRuleState("sugar_cane", cfg));

        // 默认项：切换 -> 屏蔽；再切换 -> 恢复默认（不在 extra 冗余出现）
        assertFalse(JunkItemWhitelist.toggleItemAllowed("Cobblestone", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.PROTECTED_BLOCKED, JunkItemWhitelist.getRuleState("minecraft:cobblestone", cfg));
        assertFalse(JunkItemWhitelist.isItemIdAllowed("minecraft:cobblestone", cfg));
        assertTrue(JunkItemWhitelist.toggleItemAllowed("minecraft:cobblestone", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.DEFAULT_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:cobblestone", cfg));
        assertTrue(cfg.protectedItemIds.isEmpty());
        assertTrue(cfg.extraJunkItemIds.isEmpty());

        // 非默认项：切换 -> 自定义允许；再切换 -> 移除
        assertTrue(JunkItemWhitelist.toggleItemAllowed("sugar_cane", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.CUSTOM_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:sugar_cane", cfg));
        assertTrue(JunkItemWhitelist.isItemIdAllowed("minecraft:sugar_cane", cfg));
        assertFalse(JunkItemWhitelist.toggleItemAllowed("minecraft:sugar_cane", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.NOT_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:sugar_cane", cfg));

        // setItemAllowed 幂等性
        assertTrue(JunkItemWhitelist.setItemAllowed("minecraft:feather", true, cfg));
        assertFalse(JunkItemWhitelist.setItemAllowed("feather", true, cfg));
        assertTrue(JunkItemWhitelist.setItemAllowed("minecraft:dirt", false, cfg));
        assertFalse(JunkItemWhitelist.setItemAllowed("dirt", false, cfg));

        // resetCustomRules 一键恢复默认
        JunkItemWhitelist.resetCustomRules(cfg);
        assertTrue(cfg.extraJunkItemIds.isEmpty());
        assertTrue(cfg.protectedItemIds.isEmpty());
        assertEquals(JunkItemWhitelist.JunkRuleState.DEFAULT_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:dirt", cfg));
        assertEquals(JunkItemWhitelist.JunkRuleState.NOT_ALLOWED, JunkItemWhitelist.getRuleState("minecraft:feather", cfg));
    }

    @Test
    void batchDropTrackerAllowsStartingWithFewerItemsAndRejectsZero() {
        AutoDropExecutor.BatchDropTracker tracker = new AutoDropExecutor.BatchDropTracker();
        assertFalse(tracker.canStart(0));
        assertFalse(tracker.canStart(-1));
        assertTrue(tracker.canStart(1));
        assertTrue(tracker.canStart(3));
        assertEquals("loomoffate.action.abort.no_junk_drop", ActionSafetyGuard.ABORT_NO_JUNK_DROP);
    }

    @Test
    void batchDropTrackerRunsFourBatchesWithRefillWaitsToCompletion() {
        EnchantmentSlotResult slotResult = new EnchantmentSlotResult(2, 30, List.of(), null);
        SearchPlan plan = new SearchPlan(
            SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 2, 0x13579BDF, slotResult, 1L);
        TargetHighlightState highlight = new TargetHighlightState();
        highlight.setActivePlan(plan);

        AutoDropExecutor.BatchDropTracker tracker = new AutoDropExecutor.BatchDropTracker();
        assertTrue(tracker.canStart(3));
        tracker.begin(plan.dropsRequired(), highlight.getRemainingDrops());
        assertEquals(1, tracker.batchNumber());
        assertEquals(10, tracker.planTotalDrops());
        assertEquals(0, tracker.completedDrops());

        int[] batchSizes = {3, 3, 3, 1};
        for (int batchIdx = 0; batchIdx < batchSizes.length; batchIdx++) {
            int available = batchSizes[batchIdx];
            assertEquals(batchIdx + 1, tracker.batchNumber());
            for (int i = 0; i < batchSizes[batchIdx]; i++) {
                available--;
                tracker.recordOneDrop();
                highlight.decrementRemainingDrops();
            }

            AutoDropExecutor.PostDropDecision decision =
                tracker.evaluateAfterDropBatch(highlight.getRemainingDrops(), false, available);
            if (batchIdx < batchSizes.length - 1) {
                assertEquals(AutoDropExecutor.PostDropDecision.WAIT_REFILL, decision);
                tracker.enterWaitingRefill();
                for (int t = 1; t <= 40; t++) {
                    assertEquals(AutoDropExecutor.RefillTickResult.WAIT, tracker.tickWaitingRefill(0));
                    assertEquals(t % AutoDropExecutor.REFILL_HUD_REFRESH_INTERVAL_TICKS == 0,
                        tracker.shouldRefreshRefillHud());
                }
                assertEquals(AutoDropExecutor.RefillTickResult.RESUME,
                    tracker.tickWaitingRefill(batchSizes[batchIdx + 1]));
                assertEquals(0, tracker.refillWaitTicks());
                assertEquals(batchIdx + 2, tracker.batchNumber());
            } else {
                assertEquals(AutoDropExecutor.PostDropDecision.FINISH, decision);
            }
        }

        assertEquals(10, tracker.completedDrops());
        assertEquals(0, highlight.getRemainingDrops());
        assertEquals(4, tracker.batchNumber());
    }

    @Test
    void batchDropTrackerFinishesImmediatelyWhenLastJunkCompletesLastDrop() {
        AutoDropExecutor.BatchDropTracker tracker = new AutoDropExecutor.BatchDropTracker();
        tracker.begin(1, 1);
        tracker.recordOneDrop();
        assertEquals(
            AutoDropExecutor.PostDropDecision.FINISH,
            tracker.evaluateAfterDropBatch(0, false, 0)
        );
    }

    @Test
    void batchDropTrackerSwitchesToRefillWhenMultiDropRunsOutMidTick() {
        EnchantmentSlotResult slotResult = new EnchantmentSlotResult(1, 18, List.of(), null);
        SearchPlan plan = new SearchPlan(
            SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 1, 0x2468ACE0, slotResult, 1L);
        TargetHighlightState highlight = new TargetHighlightState();
        highlight.setActivePlan(plan);

        AutoDropExecutor.BatchDropTracker tracker = new AutoDropExecutor.BatchDropTracker();
        tracker.begin(plan.dropsRequired(), highlight.getRemainingDrops());

        int dropsPerCycle = 3;
        int available = 2;
        boolean enteredRefill = false;
        for (int i = 0; i < dropsPerCycle && highlight.getRemainingDrops() > 0; i++) {
            if (available <= 0) {
                tracker.enterWaitingRefill();
                enteredRefill = true;
                break;
            }
            available--;
            tracker.recordOneDrop();
            highlight.decrementRemainingDrops();
        }

        assertTrue(enteredRefill);
        assertEquals(2, tracker.completedDrops());
        assertEquals(8, highlight.getRemainingDrops());
        assertEquals(0, tracker.refillWaitTicks());
    }

    @Test
    void batchDropTrackerTimesOutAfterMaxWaitAndPreservesRemainingDrops() {
        EnchantmentSlotResult slotResult = new EnchantmentSlotResult(0, 10, List.of(), null);
        SearchPlan plan = new SearchPlan(
            SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 0, 0x0F0E0D0C, slotResult, 1L);
        TargetHighlightState highlight = new TargetHighlightState();
        highlight.setActivePlan(plan);

        AutoDropExecutor.BatchDropTracker tracker = new AutoDropExecutor.BatchDropTracker();
        tracker.begin(plan.dropsRequired(), highlight.getRemainingDrops());
        for (int i = 0; i < 3; i++) {
            tracker.recordOneDrop();
            highlight.decrementRemainingDrops();
        }
        tracker.enterWaitingRefill();

        for (int t = 1; t < AutoDropExecutor.MAX_REFILL_WAIT_TICKS; t++) {
            assertEquals(AutoDropExecutor.RefillTickResult.WAIT, tracker.tickWaitingRefill(0));
        }
        assertEquals(AutoDropExecutor.RefillTickResult.TIMEOUT, tracker.tickWaitingRefill(0));
        assertEquals(3, tracker.completedDrops());
        assertEquals(7, highlight.getRemainingDrops());
        assertNotNull(highlight.getActivePlan());
    }

    @Test
    void batchDropTrackerResumesFromSavedRemainingDropsOnSamePlan() {
        EnchantmentSlotResult slotResult = new EnchantmentSlotResult(2, 30, List.of(), null);
        SearchPlan plan = new SearchPlan(
            SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 10, true, 2, 0x55AA55AA, slotResult, 1L);
        TargetHighlightState highlight = new TargetHighlightState();
        highlight.setActivePlan(plan);

        AutoDropExecutor.BatchDropTracker firstRun = new AutoDropExecutor.BatchDropTracker();
        firstRun.begin(plan.dropsRequired(), highlight.getRemainingDrops());
        for (int i = 0; i < 6; i++) {
            firstRun.recordOneDrop();
            highlight.decrementRemainingDrops();
        }
        assertEquals(4, highlight.getRemainingDrops());

        // 模拟取消/超时后对同一 SearchPlan 再次启动续丢
        AutoDropExecutor.BatchDropTracker resumedRun = new AutoDropExecutor.BatchDropTracker();
        resumedRun.begin(plan.dropsRequired(), highlight.getRemainingDrops());
        assertEquals(10, resumedRun.planTotalDrops());
        assertEquals(6, resumedRun.completedDrops());
        assertEquals(4, resumedRun.remainingDrops());
        assertEquals(1, resumedRun.batchNumber());

        while (highlight.getRemainingDrops() > 0) {
            resumedRun.recordOneDrop();
            highlight.decrementRemainingDrops();
        }
        assertEquals(10, resumedRun.completedDrops());
        assertEquals(0, highlight.getRemainingDrops());
        assertEquals(
            AutoDropExecutor.PostDropDecision.FINISH,
            resumedRun.evaluateAfterDropBatch(highlight.getRemainingDrops(), false, 0)
        );
    }

    @Test
    void waitingRefillStillRespectsSafetyGuardAborts() {
        // 传入 hasJunk=true（模拟 DROP_WAITING_REFILL 调用 safetyGuard.check），各项危险仍须急停
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_MOVED), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0.2, 64, 0, 20.0f, 0, true,
            false, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_SCREEN_OPENED), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true,
            true, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_DESYNC), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true,
            false, false, false, false, RngStatus.DESYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 18.0f, 2, true,
            false, false, false, false, RngStatus.SYNCED, false, true));
        assertEquals(Optional.of(ActionSafetyGuard.ABORT_HAZARD), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20.0f, 0, 64, 0, 20.0f, 0, true,
            false, true, false, false, RngStatus.SYNCED, false, true));
    }
}
