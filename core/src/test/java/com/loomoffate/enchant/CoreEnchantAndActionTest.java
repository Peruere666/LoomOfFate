package com.loomoffate.enchant;

import com.loomoffate.action.ActionSafetyGuard;
import com.loomoffate.action.BatchDropTracker;
import com.loomoffate.action.JunkItemRules;
import com.loomoffate.action.TargetHighlightState;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.rng.RngStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreEnchantAndActionTest {

    @Test
    void enchantmentDefSupportsExplicitPerLevelCosts() {
        EnchantmentDef def = new EnchantmentDef(
            "minecraft:custom", "enchantment.custom", 42,
            1, 3, 5,
            new int[]{5, 13, 21},
            new int[]{20, 35, 50},
            Collections.<String>emptySet()
        );
        assertEquals(5, def.getMinCost(1));
        assertEquals(13, def.getMinCost(2));
        assertEquals(50, def.getMaxCost(3));
    }

    @Test
    void simulatorDiagnosesProtectionIvPlusFeatherFallingDisjoint() {
        EnchantmentDef prot = new EnchantmentDef(
            "minecraft:protection", "enchantment.minecraft.protection", 1,
            1, 4, 10, 1, 11, 12, 11, Collections.singleton("minecraft:fire_protection")
        );
        EnchantmentDef fireProt = new EnchantmentDef(
            "minecraft:fire_protection", "enchantment.minecraft.fire_protection", 2,
            1, 4, 5, 10, 8, 18, 8, Collections.singleton("minecraft:protection")
        );
        EnchantmentDef ff = new EnchantmentDef(
            "minecraft:feather_falling", "enchantment.minecraft.feather_falling", 3,
            1, 4, 5, 5, 6, 11, 6, Collections.<String>emptySet()
        );
        Set<String> bootIds = new HashSet<String>(Arrays.asList(prot.id(), fireProt.id(), ff.id()));
        EnchantmentRegistrySnapshot reg = EnchantmentRegistrySnapshot.of(Arrays.asList(prot, fireProt, ff));
        EnchantableItemSnapshot boots = new EnchantableItemSnapshot("minecraft:diamond_boots", 10, false, bootIds);

        Map<String, Integer> req = new HashMap<String, Integer>();
        req.put(prot.id(), Integer.valueOf(4));
        req.put(ff.id(), Integer.valueOf(3));
        VanillaEnchantSimulator.FilterDiagnostic diag = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, boots, reg, new SearchFilter(req, Collections.<String>emptySet(), SearchFilter.ALL_SLOTS_MASK)
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, diag.status());
        assertFalse(diag.insufficientBookshelves());

        Map<String, Integer> exclReq = new HashMap<String, Integer>();
        exclReq.put(prot.id(), Integer.valueOf(1));
        exclReq.put(fireProt.id(), Integer.valueOf(1));
        assertEquals(
            VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE,
            VanillaEnchantSimulator.diagnoseFilterFeasibility(
                15, boots, reg, new SearchFilter(exclReq, Collections.<String>emptySet(), SearchFilter.ALL_SLOTS_MASK)
            )
        );
    }

    @Test
    void batchDropTrackerCompletesMultiRoundAndHandlesTimeoutAndResume() {
        BatchDropTracker tracker = new BatchDropTracker();
        assertFalse(tracker.canStart(0));
        assertTrue(tracker.canStart(1));

        tracker.begin(10, 10);
        int remaining = 10;
        // Drop batch of 3
        for (int i = 0; i < 3; i++) {
            tracker.recordOneDrop();
            remaining--;
        }
        assertEquals(BatchDropTracker.PostDropDecision.WAIT_REFILL, tracker.evaluateAfterDropBatch(remaining, false, 0));
        tracker.enterWaitingRefill();
        for (int t = 0; t < 39; t++) {
            assertEquals(BatchDropTracker.RefillTickResult.WAIT, tracker.tickWaitingRefill(0));
        }
        assertEquals(BatchDropTracker.RefillTickResult.RESUME, tracker.tickWaitingRefill(3));
        assertEquals(2, tracker.batchNumber());

        // Timeout check
        tracker.enterWaitingRefill();
        BatchDropTracker.RefillTickResult last = BatchDropTracker.RefillTickResult.WAIT;
        for (int t = 0; t < BatchDropTracker.MAX_REFILL_WAIT_TICKS; t++) {
            last = tracker.tickWaitingRefill(0);
        }
        assertEquals(BatchDropTracker.RefillTickResult.TIMEOUT, last);

        // Resume preserves progress
        tracker.begin(10, remaining);
        assertEquals(3, tracker.completedDrops());
        for (int i = 0; i < remaining; i++) {
            tracker.recordOneDrop();
        }
        assertEquals(BatchDropTracker.PostDropDecision.FINISH, tracker.evaluateAfterDropBatch(0, false, 0));
    }

    @Test
    void configManagerAndJunkRulesAndSafetyGuardWork(@TempDir Path tempDir) {
        List<String> warnings = new java.util.ArrayList<String>();
        ConfigManager cm = new ConfigManager(tempDir.resolve("loomoffate.json"), warnings::add);
        cm.load();
        LoomOfFateConfig cfg = cm.get();
        assertFalse(JunkItemRules.toggleItemAllowed("cobblestone", cfg, JunkItemRules.MODERN_DEFAULT_JUNK_IDS));
        assertFalse(JunkItemRules.isItemIdAllowed("cobblestone", cfg, JunkItemRules.MODERN_DEFAULT_JUNK_IDS));
        // toggle again restores default
        assertTrue(JunkItemRules.toggleItemAllowed("cobblestone", cfg, JunkItemRules.MODERN_DEFAULT_JUNK_IDS));
        assertTrue(JunkItemRules.isItemIdAllowed("cobblestone", cfg, JunkItemRules.MODERN_DEFAULT_JUNK_IDS));

        assertTrue(JunkItemRules.isItemIdAllowed("minecraft:planks", cfg, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS));
        assertFalse(JunkItemRules.isItemIdAllowed("minecraft:diamond", cfg, JunkItemRules.LEGACY_112_DEFAULT_JUNK_IDS));

        cm.save();
        assertEquals(Optional.empty(), ActionSafetyGuard.evaluateState(
            0, 64, 0, 20f, 0, 64, 0, 20f, 0, true, false, false, false, false, RngStatus.SYNCED, false, true
        ));

        TargetHighlightState highlight = new TargetHighlightState();
        EnchantmentSlotResult slot = new EnchantmentSlotResult(2, 30, Collections.<SimulatedEnchantment>emptyList(), null);
        SearchPlan plan = new SearchPlan(SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, 2, true, 2, 1234, slot, 1);
        highlight.setActivePlan(plan);
        highlight.decrementRemainingDrops();
        assertEquals(1, highlight.getRemainingDrops());
    }
}
