package com.loomoffate.enchant;

import com.loomoffate.rng.LegacyLcg;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static com.loomoffate.enchant.VanillaEnchantSimulatorTest.BOOK;
import static com.loomoffate.enchant.VanillaEnchantSimulatorTest.DIAMOND_PICKAXE;
import static com.loomoffate.enchant.VanillaEnchantSimulatorTest.IRON_SWORD;
import static com.loomoffate.enchant.VanillaEnchantSimulatorTest.VANILLA_26_4_1_REGISTRY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link SearchFilter} and {@link AsyncEnchantSearcher}, verifying
 * filtering, CURRENT_TABLE priority, DROP_ONLY vs DROP_AND_PAD_COMBO phase search,
 * deterministic multi-threaded scoring/tie-breaking, progress reporting, and cancellation.
 */
class AsyncEnchantSearcherTest {

    private AsyncEnchantSearcher searcher;

    @AfterEach
    void tearDown() {
        if (searcher != null) {
            searcher.shutdown();
        }
    }

    @Test
    void searchFilterEnforcesRequiredMinLevelsExclusionsAndSlotMask() {
        EnchantmentDef eff = VANILLA_26_4_1_REGISTRY.byId().get("minecraft:efficiency");
        EnchantmentDef fort = VANILLA_26_4_1_REGISTRY.byId().get("minecraft:fortune");
        EnchantmentDef unb = VANILLA_26_4_1_REGISTRY.byId().get("minecraft:unbreaking");

        EnchantmentSlotResult slot2 = new EnchantmentSlotResult(
            2,
            30,
            List.of(
                new SimulatedEnchantment(eff, 4),
                new SimulatedEnchantment(fort, 3),
                new SimulatedEnchantment(unb, 3)
            ),
            new SimulatedEnchantment(fort, 3)
        );

        assertTrue(SearchFilter.empty().isEmpty());
        assertTrue(SearchFilter.empty().matches(slot2));

        SearchFilter wantHigh = new SearchFilter(
            Map.of("minecraft:efficiency", 4, "minecraft:fortune", 3),
            Set.of("minecraft:silk_touch"),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertFalse(wantHigh.isEmpty());
        assertTrue(wantHigh.matches(slot2));

        SearchFilter tooHigh = new SearchFilter(
            Map.of("minecraft:efficiency", 5),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertFalse(tooHigh.matches(slot2));

        SearchFilter excludedHit = new SearchFilter(
            Map.of("minecraft:fortune", 3),
            Set.of("minecraft:unbreaking"),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertFalse(excludedHit.matches(slot2));

        SearchFilter onlySlot01 = new SearchFilter(
            Map.of("minecraft:fortune", 3),
            Set.of(),
            0b011
        );
        assertFalse(onlySlot01.matches(slot2));

        SearchFilter onlySlot2 = new SearchFilter(
            Map.of("minecraft:fortune", 3),
            Set.of(),
            0b100
        );
        assertTrue(onlySlot2.matches(slot2));

        EnchantmentSlotResult unavailable = new EnchantmentSlotResult(2, 0, List.of(), null);
        assertFalse(SearchFilter.empty().matches(unavailable));
    }

    @Test
    void currentTableTakesImmediatePriorityOverFutureDrops() throws Exception {
        searcher = new AsyncEnchantSearcher(4);
        SearchFilter filter = new SearchFilter(
            Map.of("minecraft:efficiency", 3),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );

        // Find a currentXpSeed that matches in at least one slot on DIAMOND_PICKAXE.
        Integer matchingCurrentSeed = null;
        int expectedSlot = -1;
        for (int seed = 100; seed < 5000; seed++) {
            TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(
                seed, 15, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
            );
            for (int s = 0; s < 3; s++) {
                if (filter.matches(sim.slots()[s])) {
                    matchingCurrentSeed = seed;
                    expectedSlot = s;
                    break;
                }
            }
            if (matchingCurrentSeed != null) {
                break;
            }
        }
        assertTrue(matchingCurrentSeed != null, "Should find a matching currentXpSeed");

        SearchRequest request = new SearchRequest(
            0x123456789ABCL,
            matchingCurrentSeed,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            filter,
            SearchMode.DROP_AND_PAD_COMBO,
            1000,
            8
        );

        List<SearchProgress> updates = new CopyOnWriteArrayList<>();
        Optional<SearchPlan> planOpt = searcher.startSearch(request, updates::add).get(5, TimeUnit.SECONDS);

        assertTrue(planOpt.isPresent());
        SearchPlan plan = planOpt.get();
        assertEquals(SearchPlan.PlanKind.CURRENT_TABLE, plan.kind());
        assertEquals(0, plan.prePadEnchants());
        assertEquals(0, plan.dropsRequired());
        assertFalse(plan.needsFinalRefresh());
        assertEquals(expectedSlot, plan.targetSlot());
        assertEquals(matchingCurrentSeed.intValue(), plan.targetXpSeed());
        assertTrue(filter.matches(plan.matchedResult()));
        assertFalse(updates.isEmpty());
        assertFalse(updates.getLast().running());
        assertFalse(updates.getLast().cancelled());
    }

    @Test
    void padAndDropComboFinds4dPlus2PlanUnreachableByDropOnly() throws Exception {
        searcher = new AsyncEnchantSearcher(4);
        SearchFilter filter = new SearchFilter(
            Map.of("minecraft:fortune", 3, "minecraft:efficiency", 4),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );

        // Find a starting internal state where phase 4d+2 hits strictly before any 4d+1 hit.
        long startState = -1L;
        int padDropHit = -1;
        int dropOnlyHit = -1;

        for (long candidateState = 1000L; candidateState < 50_000L; candidateState += 97L) {
            int firstDrop = findFirstPhaseHit(candidateState, 1, 60, DIAMOND_PICKAXE, filter);
            int firstPad = findFirstPhaseHit(candidateState, 2, 20, DIAMOND_PICKAXE, filter);
            if (firstPad >= 0 && (firstDrop < 0 || firstDrop > firstPad + 12)) {
                startState = candidateState;
                padDropHit = firstPad;
                dropOnlyHit = firstDrop;
                break;
            }
        }
        assertTrue(startState >= 0, "Should find a state where 4d+2 hits well before 4d+1");

        // Search with maxDrops strictly below dropOnlyHit (or 25 if dropOnlyHit == -1)
        int maxDrops = dropOnlyHit >= 0 ? Math.min(dropOnlyHit - 1, padDropHit + 10) : padDropHit + 10;

        SearchRequest dropOnlyReq = new SearchRequest(
            startState,
            null,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            filter,
            SearchMode.DROP_ONLY,
            maxDrops,
            8
        );
        Optional<SearchPlan> dropOnlyResult = searcher.startSearch(dropOnlyReq, null).get(5, TimeUnit.SECONDS);
        assertTrue(dropOnlyResult.isEmpty(), "DROP_ONLY must not see 4d+2 hit");

        SearchRequest comboReq = new SearchRequest(
            startState,
            null,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            filter,
            SearchMode.DROP_AND_PAD_COMBO,
            maxDrops,
            8
        );
        Optional<SearchPlan> comboResult = searcher.startSearch(comboReq, null).get(5, TimeUnit.SECONDS);
        assertTrue(comboResult.isPresent(), "DROP_AND_PAD_COMBO must find the 4d+2 hit");

        SearchPlan plan = comboResult.get();
        assertEquals(SearchPlan.PlanKind.PAD_AND_DROP, plan.kind());
        assertEquals(1, plan.prePadEnchants());
        assertEquals(padDropHit, plan.dropsRequired());
        assertTrue(plan.needsFinalRefresh());

        int expectedSeed = (int) (LegacyLcg.advance(startState, 4L * padDropHit + 2L) >>> 16);
        assertEquals(expectedSeed, plan.targetXpSeed());
        assertTrue(filter.matches(plan.matchedResult()));
    }

    @Test
    void equalScoreTieBreakerDeterministicallyPrefersNoPrePadAcrossThreads() throws Exception {
        SearchFilter filter = new SearchFilter(
            Map.of("minecraft:efficiency", 4, "minecraft:unbreaking", 3),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );

        // Locate a state where both DROP_THEN_REFRESH(dDrop) and PAD_AND_DROP(dPad) exist
        // with dDrop > dPad >= 1, spanning across chunks if possible so workers race.
        long startState = -1L;
        int dDrop = -1;
        int dPad = -1;
        for (long candidateState = 0x55AA112233L; candidateState < 0x55AA112233L + 500_000L; candidateState += 131L) {
            int firstPad = findFirstPhaseHit(candidateState, 2, 100, DIAMOND_PICKAXE, filter);
            int firstDrop = findFirstPhaseHit(candidateState, 1, 600, DIAMOND_PICKAXE, filter);
            if (firstPad >= 0 && firstDrop > firstPad + 5) {
                startState = candidateState;
                dPad = firstPad;
                dDrop = firstDrop;
                break;
            }
        }
        assertTrue(startState >= 0, "Should find a state with both PAD and DROP hits");

        int exactTiePenalty = dDrop - dPad;
        int maxDrops = dDrop + 300;

        // 1. Exact tie: score(PAD) == dPad + exactTiePenalty == dDrop == score(DROP).
        // Tie-breaker MUST deterministically choose DROP_THEN_REFRESH (prePad=0 < 1).
        searcher = new AsyncEnchantSearcher(4);
        SearchRequest tieRequest = new SearchRequest(
            startState,
            null,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            filter,
            SearchMode.DROP_AND_PAD_COMBO,
            maxDrops,
            exactTiePenalty
        );

        for (int trial = 0; trial < 8; trial++) {
            SearchPlan plan = searcher.startSearch(tieRequest, null).get(5, TimeUnit.SECONDS).orElseThrow();
            assertEquals(SearchPlan.PlanKind.DROP_THEN_REFRESH, plan.kind(), "Tie must prefer no pre-pad");
            assertEquals(0, plan.prePadEnchants());
            assertEquals(dDrop, plan.dropsRequired());
        }

        // 2. Lower padPenalty by 1: score(PAD) == dDrop - 1 < dDrop == score(DROP).
        // PAD_AND_DROP MUST deterministically win.
        SearchRequest padWinsRequest = new SearchRequest(
            startState,
            null,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            filter,
            SearchMode.DROP_AND_PAD_COMBO,
            maxDrops,
            exactTiePenalty - 1
        );
        for (int trial = 0; trial < 8; trial++) {
            SearchPlan plan = searcher.startSearch(padWinsRequest, null).get(5, TimeUnit.SECONDS).orElseThrow();
            assertEquals(SearchPlan.PlanKind.PAD_AND_DROP, plan.kind(), "Strictly lower score must pick PAD_AND_DROP");
            assertEquals(1, plan.prePadEnchants());
            assertEquals(dPad, plan.dropsRequired());
        }
    }

    @Test
    void multiThreadedSearchMatchesSequentialExhaustiveOracleExactly() throws Exception {
        searcher = new AsyncEnchantSearcher(4);

        record Case(long state, EnchantableItemSnapshot item, SearchFilter filter, SearchMode mode, int maxDrops, int penalty) {}
        List<Case> cases = List.of(
            new Case(
                0xABCDEF123456L,
                DIAMOND_PICKAXE,
                new SearchFilter(Map.of("minecraft:fortune", 3, "minecraft:efficiency", 4), Set.of(), SearchFilter.ALL_SLOTS_MASK),
                SearchMode.DROP_AND_PAD_COMBO,
                1200,
                8
            ),
            new Case(
                0x0000DEADBEEFL,
                IRON_SWORD,
                new SearchFilter(Map.of("minecraft:sharpness", 4, "minecraft:looting", 3), Set.of("minecraft:knockback"), SearchFilter.ALL_SLOTS_MASK),
                SearchMode.DROP_AND_PAD_COMBO,
                1500,
                10
            ),
            new Case(
                0x9876543210ABL,
                BOOK,
                new SearchFilter(Map.of("minecraft:fortune", 3), Set.of(), 0b100),
                SearchMode.DROP_ONLY,
                1000,
                8
            )
        );

        for (Case c : cases) {
            SearchRequest req = new SearchRequest(
                c.state, null, 15, c.item, VANILLA_26_4_1_REGISTRY, c.filter, c.mode, c.maxDrops, c.penalty
            );
            Optional<SearchPlan> expected = sequentialOracleSearch(req);

            for (int run = 0; run < 3; run++) {
                Optional<SearchPlan> actual = searcher.startSearch(req, null).get(10, TimeUnit.SECONDS);
                assertEquals(expected.isPresent(), actual.isPresent());
                if (expected.isPresent()) {
                    SearchPlan e = expected.get();
                    SearchPlan a = actual.get();
                    assertEquals(e.kind(), a.kind());
                    assertEquals(e.prePadEnchants(), a.prePadEnchants());
                    assertEquals(e.dropsRequired(), a.dropsRequired());
                    assertEquals(e.needsFinalRefresh(), a.needsFinalRefresh());
                    assertEquals(e.targetSlot(), a.targetSlot());
                    assertEquals(e.targetXpSeed(), a.targetXpSeed());
                    assertEquals(e.matchedResult(), a.matchedResult());
                }
            }
        }
    }

    @Test
    void cancelCurrentAbortsLongSearchRapidlyAndReportsCancelledProgress() throws Exception {
        searcher = new AsyncEnchantSearcher(4);

        // Mutually exclusive requirement is impossible to satisfy, forcing full scan unless cancelled.
        SearchFilter impossibleFilter = new SearchFilter(
            Map.of("minecraft:fortune", 1, "minecraft:silk_touch", 1),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );

        SearchRequest hugeRequest = new SearchRequest(
            0x424242424242L,
            null,
            15,
            DIAMOND_PICKAXE,
            VANILLA_26_4_1_REGISTRY,
            impossibleFilter,
            SearchMode.DROP_AND_PAD_COMBO,
            500_000,
            8
        );

        List<SearchProgress> callbacks = new CopyOnWriteArrayList<>();
        CompletableFuture<Optional<SearchPlan>> future = searcher.startSearch(hugeRequest, callbacks::add);

        // Let workers start briefly, then cancel immediately.
        Thread.sleep(15);
        long cancelStartNanos = System.nanoTime();
        searcher.cancelCurrent();

        Optional<SearchPlan> result = future.get(2, TimeUnit.SECONDS);
        long cancelLatencyMillis = (System.nanoTime() - cancelStartNanos) / 1_000_000L;

        assertTrue(result.isEmpty(), "Cancelled search must complete with empty Optional");
        assertTrue(cancelLatencyMillis < 500, "Cancel must complete quickly, took " + cancelLatencyMillis + "ms");

        SearchProgress finalProgress = searcher.getProgress();
        assertFalse(finalProgress.running());
        assertTrue(finalProgress.cancelled());
        assertFalse(callbacks.isEmpty());
        assertTrue(callbacks.getLast().cancelled());
        assertFalse(callbacks.getLast().running());
    }

    private static int findFirstPhaseHit(
        long startState,
        int phaseOffset,
        int maxDrops,
        EnchantableItemSnapshot item,
        SearchFilter filter
    ) {
        for (int d = 0; d <= maxDrops; d++) {
            long s = LegacyLcg.advance(startState, 4L * d + phaseOffset);
            int xpSeed = (int) (s >>> 16);
            TableSimulationResult table = VanillaEnchantSimulator.simulateTable(
                xpSeed, 15, item, VANILLA_26_4_1_REGISTRY
            );
            for (int slot = 0; slot < 3; slot++) {
                if (filter.matches(table.slots()[slot])) {
                    return d;
                }
            }
        }
        return -1;
    }

    private static Optional<SearchPlan> sequentialOracleSearch(SearchRequest req) {
        if (req.currentXpSeed() != null) {
            TableSimulationResult cur = VanillaEnchantSimulator.simulateTable(
                req.currentXpSeed(), req.bookshelfCount(), req.targetItem(), req.registry()
            );
            for (int s = 0; s < 3; s++) {
                if (req.filter().matches(cur.slots()[s])) {
                    return Optional.of(new SearchPlan(
                        SearchPlan.PlanKind.CURRENT_TABLE, 0, 0, false, s, req.currentXpSeed(), cur.slots()[s], 0L
                    ));
                }
            }
        }

        SearchPlan best = null;
        long bestScore = Long.MAX_VALUE;

        for (int d = 0; d <= req.maxDrops(); d++) {
            // DROP_THEN_REFRESH
            long stateDrop = LegacyLcg.advance(req.startInternalState(), 4L * d + 1L);
            int seedDrop = (int) (stateDrop >>> 16);
            TableSimulationResult tableDrop = VanillaEnchantSimulator.simulateTable(
                seedDrop, req.bookshelfCount(), req.targetItem(), req.registry()
            );
            for (int s = 0; s < 3; s++) {
                if (req.filter().matches(tableDrop.slots()[s])) {
                    long score = d;
                    SearchPlan cand = new SearchPlan(
                        SearchPlan.PlanKind.DROP_THEN_REFRESH, 0, d, true, s, seedDrop, tableDrop.slots()[s], 0L
                    );
                    if (isBetter(cand, score, best, bestScore)) {
                        best = cand;
                        bestScore = score;
                    }
                    break;
                }
            }

            if (req.mode() == SearchMode.DROP_AND_PAD_COMBO) {
                long statePad = LegacyLcg.advance(req.startInternalState(), 4L * d + 2L);
                int seedPad = (int) (statePad >>> 16);
                TableSimulationResult tablePad = VanillaEnchantSimulator.simulateTable(
                    seedPad, req.bookshelfCount(), req.targetItem(), req.registry()
                );
                for (int s = 0; s < 3; s++) {
                    if (req.filter().matches(tablePad.slots()[s])) {
                        long score = (long) d + req.padPenaltyDrops();
                        SearchPlan cand = new SearchPlan(
                            SearchPlan.PlanKind.PAD_AND_DROP, 1, d, true, s, seedPad, tablePad.slots()[s], 0L
                        );
                        if (isBetter(cand, score, best, bestScore)) {
                            best = cand;
                            bestScore = score;
                        }
                        break;
                    }
                }
            }
        }

        return Optional.ofNullable(best);
    }

    private static boolean isBetter(SearchPlan cand, long candScore, SearchPlan best, long bestScore) {
        if (best == null) return true;
        if (candScore != bestScore) return candScore < bestScore;
        if (cand.prePadEnchants() != best.prePadEnchants()) return cand.prePadEnchants() < best.prePadEnchants();
        if (cand.dropsRequired() != best.dropsRequired()) return cand.dropsRequired() < best.dropsRequired();
        return cand.targetSlot() < best.targetSlot();
    }
}
