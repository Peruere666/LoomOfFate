package com.loomoffate.enchant;

import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden cross-check tests for {@link VanillaEnchantSimulator} against Minecraft 26.4.1's
 * real {@link LegacyRandomSource} and {@link WeightedRandom} using authentic 26.4.1
 * {@code in_enchanting_table} enchantment definitions and exclusive sets.
 */
class VanillaEnchantSimulatorTest {

    static final EnchantmentRegistrySnapshot VANILLA_26_4_1_REGISTRY = buildVanilla2641Registry();

    static final EnchantableItemSnapshot DIAMOND_BOOTS = new EnchantableItemSnapshot(
        "minecraft:diamond_boots",
        10,
        false,
        Set.of(
            "minecraft:protection",
            "minecraft:fire_protection",
            "minecraft:blast_protection",
            "minecraft:projectile_protection",
            "minecraft:feather_falling",
            "minecraft:depth_strider",
            "minecraft:unbreaking"
        )
    );

    static final EnchantableItemSnapshot DIAMOND_CHESTPLATE = new EnchantableItemSnapshot(
        "minecraft:diamond_chestplate",
        10,
        false,
        Set.of(
            "minecraft:protection",
            "minecraft:fire_protection",
            "minecraft:blast_protection",
            "minecraft:projectile_protection",
            "minecraft:thorns",
            "minecraft:unbreaking"
        )
    );

    static final EnchantableItemSnapshot DIAMOND_SWORD = new EnchantableItemSnapshot(
        "minecraft:diamond_sword",
        10,
        false,
        Set.of(
            "minecraft:sharpness",
            "minecraft:smite",
            "minecraft:bane_of_arthropods",
            "minecraft:knockback",
            "minecraft:fire_aspect",
            "minecraft:looting",
            "minecraft:sweeping_edge",
            "minecraft:unbreaking"
        )
    );

    static final EnchantableItemSnapshot DIAMOND_PICKAXE = new EnchantableItemSnapshot(
        "minecraft:diamond_pickaxe",
        10,
        false,
        Set.of(
            "minecraft:efficiency",
            "minecraft:silk_touch",
            "minecraft:unbreaking",
            "minecraft:fortune"
        )
    );

    static final EnchantableItemSnapshot GOLDEN_PICKAXE = new EnchantableItemSnapshot(
        "minecraft:golden_pickaxe",
        22,
        false,
        Set.of(
            "minecraft:efficiency",
            "minecraft:silk_touch",
            "minecraft:unbreaking",
            "minecraft:fortune"
        )
    );

    static final EnchantableItemSnapshot IRON_SWORD = new EnchantableItemSnapshot(
        "minecraft:iron_sword",
        14,
        false,
        Set.of(
            "minecraft:sharpness",
            "minecraft:smite",
            "minecraft:bane_of_arthropods",
            "minecraft:knockback",
            "minecraft:fire_aspect",
            "minecraft:looting",
            "minecraft:sweeping_edge",
            "minecraft:unbreaking"
        )
    );

    static final EnchantableItemSnapshot BOW = new EnchantableItemSnapshot(
        "minecraft:bow",
        1,
        false,
        Set.of(
            "minecraft:unbreaking",
            "minecraft:power",
            "minecraft:punch",
            "minecraft:flame",
            "minecraft:infinity"
        )
    );

    static final EnchantableItemSnapshot BOOK = new EnchantableItemSnapshot(
        "minecraft:book",
        1,
        true,
        Set.of()
    );

    static final EnchantableItemSnapshot NON_ENCHANTABLE = new EnchantableItemSnapshot(
        "minecraft:cobblestone",
        0,
        false,
        Set.of()
    );

    @Test
    void diamondPickaxeMatchesVanillaOracleAcrossSeedsAndBookshelves() {
        int[] bookshelves = {0, 7, 15, 20};
        int[] seeds = sampleSeeds(80);
        for (int books : bookshelves) {
            for (int seed : seeds) {
                assertMatchesVanillaOracle(seed, books, DIAMOND_PICKAXE);
            }
        }
    }

    @Test
    void ironSwordMatchesVanillaOracleAcrossSeedsAndBookshelves() {
        int[] bookshelves = {0, 7, 15, 20};
        int[] seeds = sampleSeeds(80);
        for (int books : bookshelves) {
            for (int seed : seeds) {
                assertMatchesVanillaOracle(seed, books, IRON_SWORD);
            }
        }
    }

    @Test
    void bowMatchesVanillaOracleAcrossSeedsAndBookshelves() {
        int[] bookshelves = {0, 7, 15, 20};
        int[] seeds = sampleSeeds(80);
        for (int books : bookshelves) {
            for (int seed : seeds) {
                assertMatchesVanillaOracle(seed, books, BOW);
            }
        }
    }

    @Test
    void bookMatchesVanillaOracleAndExercisesMultiEnchantRemovalBranch() {
        int[] bookshelves = {0, 7, 15, 20};
        int[] seeds = sampleSeeds(120);
        int removalBranchTriggered = 0;

        for (int books : bookshelves) {
            for (int seed : seeds) {
                OracleResult oracle = simulateWithMcLegacyRandom(seed, books, BOOK, VANILLA_26_4_1_REGISTRY);
                TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(
                    seed, books, BOOK, VANILLA_26_4_1_REGISTRY
                );
                assertTableEqualsOracle(sim, oracle, seed, books, BOOK.itemId());
                if (oracle.bookRemovalCount > 0) {
                    removalBranchTriggered += oracle.bookRemovalCount;
                }
            }
        }

        assertTrue(
            removalBranchTriggered > 50,
            "Book multi-enchantment removal branch must be exercised extensively, triggered=" + removalBranchTriggered
        );
    }

    @Test
    void goldenPickaxeHighEnchantabilityMatchesVanillaOracle() {
        for (int seed : sampleSeeds(60)) {
            assertMatchesVanillaOracle(seed, 15, GOLDEN_PICKAXE);
        }
    }

    @Test
    void xpSeedIntegerMaxValueOverflowMatches32BitIntAdditionSemantics() {
        int[] overflowSeeds = {
            Integer.MAX_VALUE,
            Integer.MAX_VALUE - 1,
            Integer.MAX_VALUE - 2,
            Integer.MIN_VALUE,
            -1,
            0
        };
        EnchantableItemSnapshot[] items = {DIAMOND_PICKAXE, IRON_SWORD, BOW, BOOK};

        for (EnchantableItemSnapshot item : items) {
            for (int seed : overflowSeeds) {
                assertMatchesVanillaOracle(seed, 15, item);
            }
        }

        // Explicitly confirm that (long)(Integer.MAX_VALUE + 1) != (long)Integer.MAX_VALUE + 1L
        // yields a distinct LegacyRandomSource initial seed, validating why int-overflow matters.
        LegacyRandomSource overflowRng = new LegacyRandomSource((long) (Integer.MAX_VALUE + 1));
        LegacyRandomSource wrongLongRng = new LegacyRandomSource((long) Integer.MAX_VALUE + 1L);
        assertNotEquals(overflowRng.nextInt(), wrongLongRng.nextInt());
    }

    @Test
    void bookshelvesClampedAt15AndLowCostClampedToZero() {
        int zeroCostSlotObserved = 0;
        for (int seed : sampleSeeds(100)) {
            TableSimulationResult at15 = VanillaEnchantSimulator.simulateTable(
                seed, 15, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
            );
            TableSimulationResult at20 = VanillaEnchantSimulator.simulateTable(
                seed, 20, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
            );
            TableSimulationResult at32 = VanillaEnchantSimulator.simulateTable(
                seed, 32, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
            );

            assertEquals(15, at15.bookshelfCount());
            assertEquals(15, at20.bookshelfCount());
            assertEquals(15, at32.bookshelfCount());
            assertArrayEquals(at15.slots(), at20.slots());
            assertArrayEquals(at15.slots(), at32.slots());

            TableSimulationResult at0 = VanillaEnchantSimulator.simulateTable(
                seed, 0, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
            );
            assertEquals(0, at0.bookshelfCount());
            for (int slot = 0; slot < 3; slot++) {
                EnchantmentSlotResult sr = at0.slots()[slot];
                if (sr.levelCost() == 0) {
                    zeroCostSlotObserved++;
                    assertTrue(sr.enchantments().isEmpty());
                    assertNull(sr.clue());
                    assertFalse(sr.isAvailable());
                    assertEquals(-1, sr.clueRegistryId());
                    assertEquals(-1, sr.clueLevel());
                } else {
                    assertTrue(sr.levelCost() >= slot + 1);
                }
            }
        }
        assertTrue(zeroCostSlotObserved > 0, "Bookshelf=0 should trigger cost < slot + 1 -> 0 on some seeds");
    }

    @Test
    void mutuallyExclusiveEnchantmentsNeverCoexistInSameSlot() {
        Set<String> damageExclusive = Set.of(
            "minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods",
            "minecraft:impaling", "minecraft:density", "minecraft:breach"
        );
        Set<String> armorExclusive = Set.of(
            "minecraft:protection", "minecraft:fire_protection",
            "minecraft:blast_protection", "minecraft:projectile_protection"
        );

        EnchantableItemSnapshot[] items = {DIAMOND_PICKAXE, GOLDEN_PICKAXE, IRON_SWORD, BOOK};
        int multiEnchantSlotsChecked = 0;

        for (EnchantableItemSnapshot item : items) {
            for (int i = 0; i < 300; i++) {
                int seed = i * 7919 - 123456;
                TableSimulationResult table = VanillaEnchantSimulator.simulateTable(
                    seed, 15, item, VANILLA_26_4_1_REGISTRY
                );
                for (EnchantmentSlotResult slot : table.slots()) {
                    List<SimulatedEnchantment> list = slot.enchantments();
                    if (list.size() > 1) {
                        multiEnchantSlotsChecked++;
                    }
                    int damageCount = 0;
                    int armorCount = 0;
                    boolean hasSilk = false;
                    boolean hasFortune = false;
                    boolean hasMultishot = false;
                    boolean hasPiercing = false;

                    for (int a = 0; a < list.size(); a++) {
                        EnchantmentDef defA = list.get(a).enchantment();
                        if (damageExclusive.contains(defA.id())) damageCount++;
                        if (armorExclusive.contains(defA.id())) armorCount++;
                        if ("minecraft:silk_touch".equals(defA.id())) hasSilk = true;
                        if ("minecraft:fortune".equals(defA.id())) hasFortune = true;
                        if ("minecraft:multishot".equals(defA.id())) hasMultishot = true;
                        if ("minecraft:piercing".equals(defA.id())) hasPiercing = true;

                        for (int b = a + 1; b < list.size(); b++) {
                            EnchantmentDef defB = list.get(b).enchantment();
                            assertTrue(
                                defA.isCompatibleWith(defB),
                                "Incompatible pair " + defA.id() + " and " + defB.id() + " appeared together"
                            );
                        }
                    }

                    assertFalse(hasSilk && hasFortune, "Silk Touch and Fortune must be mutually exclusive");
                    assertFalse(hasMultishot && hasPiercing, "Multishot and Piercing must be mutually exclusive");
                    assertTrue(damageCount <= 1, "At most one damage enchantment may appear");
                    assertTrue(armorCount <= 1, "At most one armor protection enchantment may appear");
                }
            }
        }

        assertTrue(multiEnchantSlotsChecked > 200, "Must test plenty of multi-enchantment slots");
    }

    @Test
    void nonEnchantableItemAndEmptyRegistryHandledSafely() {
        int[] costs = VanillaEnchantSimulator.simulateCostsOnly(12345, 15, NON_ENCHANTABLE);
        assertArrayEquals(new int[] {0, 0, 0}, costs);

        TableSimulationResult table = VanillaEnchantSimulator.simulateTable(
            12345, 15, NON_ENCHANTABLE, VANILLA_26_4_1_REGISTRY
        );
        for (int i = 0; i < 3; i++) {
            assertEquals(0, table.slots()[i].levelCost());
            assertTrue(table.slots()[i].enchantments().isEmpty());
            assertNull(table.slots()[i].clue());
        }

        TableSimulationResult emptyRegTable = VanillaEnchantSimulator.simulateTable(
            12345, 15, DIAMOND_PICKAXE, EnchantmentRegistrySnapshot.EMPTY
        );
        int[] expectedCosts = VanillaEnchantSimulator.simulateCostsOnly(12345, 15, DIAMOND_PICKAXE);
        for (int i = 0; i < 3; i++) {
            assertEquals(expectedCosts[i], emptyRegTable.slots()[i].levelCost());
            assertTrue(emptyRegTable.slots()[i].enchantments().isEmpty());
            assertNull(emptyRegTable.slots()[i].clue());
        }
    }

    @Test
    void matchesObservedAndLegalEnchantmentOrdering() {
        TableSimulationResult table = VanillaEnchantSimulator.simulateTable(
            424242, 15, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
        );
        int[] obsCosts = {table.slots()[0].levelCost(), table.slots()[1].levelCost(), table.slots()[2].levelCost()};
        int[] obsClueIds = {table.slots()[0].clueRegistryId(), table.slots()[1].clueRegistryId(), table.slots()[2].clueRegistryId()};
        int[] obsClueLvls = {table.slots()[0].clueLevel(), table.slots()[1].clueLevel(), table.slots()[2].clueLevel()};

        assertTrue(table.matchesObserved(obsCosts, obsClueIds, obsClueLvls));
        int[] wrongCosts = {obsCosts[0] + 1, obsCosts[1], obsCosts[2]};
        assertFalse(table.matchesObserved(wrongCosts, obsClueIds, obsClueLvls));

        List<EnchantmentDef> pickaxeLegals = McEnchantmentAdapter.getLegalEnchantmentsForItem(
            DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY
        );
        assertEquals(
            List.of("minecraft:efficiency", "minecraft:silk_touch", "minecraft:unbreaking", "minecraft:fortune"),
            pickaxeLegals.stream().map(EnchantmentDef::id).toList()
        );

        List<EnchantmentDef> bookLegals = McEnchantmentAdapter.getLegalEnchantmentsForItem(
            BOOK, VANILLA_26_4_1_REGISTRY
        );
        assertEquals(36, bookLegals.size());
        assertEquals(VANILLA_26_4_1_REGISTRY.inEnchantingTableOrder(), bookLegals);
        assertTrue(McEnchantmentAdapter.getLegalEnchantmentsForItem(NON_ENCHANTABLE, VANILLA_26_4_1_REGISTRY).isEmpty());
    }

    @Test
    void diagnoseFilterFeasibilityDetectsImpossibleLevelRangesAndExclusives() {
        SearchFilter prot4AndFeather3 = new SearchFilter(
            Map.of("minecraft:protection", 4, "minecraft:feather_falling", 3),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertEquals(
            VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE,
            VanillaEnchantSimulator.diagnoseFilterFeasibility(
                15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4AndFeather3
            )
        );

        SearchFilter prot3AndFeather4 = new SearchFilter(
            Map.of("minecraft:protection", 3, "minecraft:feather_falling", 4),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertEquals(
            VanillaEnchantSimulator.FilterFeasibility.FEASIBLE,
            VanillaEnchantSimulator.diagnoseFilterFeasibility(
                15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot3AndFeather4
            )
        );

        SearchFilter fortuneAndSilk = new SearchFilter(
            Map.of("minecraft:fortune", 1, "minecraft:silk_touch", 1),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );
        assertEquals(
            VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE,
            VanillaEnchantSimulator.diagnoseFilterFeasibility(
                15, DIAMOND_PICKAXE, VANILLA_26_4_1_REGISTRY, fortuneAndSilk
            )
        );
    }

    @Test
    void diagnoseFilterDetailedReportsExactConflictsAndDistinguishesBookshelves() {
        // 1. Disjoint power intervals: Protection IV [34,45] vs Feather Falling III+ [17,29]
        Map<String, Integer> prot4Feather3Map = new LinkedHashMap<>();
        prot4Feather3Map.put("minecraft:protection", 4);
        prot4Feather3Map.put("minecraft:feather_falling", 3);
        VanillaEnchantSimulator.FilterDiagnostic disjoint = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY,
            new SearchFilter(prot4Feather3Map, Set.of(), SearchFilter.ALL_SLOTS_MASK)
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, disjoint.status());
        assertFalse(disjoint.isFeasible());
        assertFalse(disjoint.insufficientBookshelves());
        assertEquals(List.of("minecraft:protection", "minecraft:feather_falling"), disjoint.conflictEnchantIds());
        assertEquals(34, disjoint.firstMinPower());
        assertEquals(45, disjoint.firstMaxPower());
        assertEquals(17, disjoint.secondMinPower());
        assertEquals(29, disjoint.secondMaxPower());
        assertEquals(42, disjoint.maxReachableLevel());
        assertTrue(disjoint.involvesEnchantment("minecraft:protection"));
        assertTrue(disjoint.involvesEnchantment("minecraft:feather_falling"));
        assertFalse(disjoint.involvesEnchantment("minecraft:unbreaking"));

        // Even Feather Falling I [5,29] cannot coexist with Protection IV [34,45],
        // and conflict ordering must remain deterministic regardless of input Map order.
        Map<String, Integer> reversedOrder = new LinkedHashMap<>();
        reversedOrder.put("minecraft:feather_falling", 1);
        reversedOrder.put("minecraft:protection", 4);
        VanillaEnchantSimulator.FilterDiagnostic prot4Feather1 = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY,
            new SearchFilter(reversedOrder, Set.of(), SearchFilter.ALL_SLOTS_MASK)
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, prot4Feather1.status());
        assertFalse(prot4Feather1.insufficientBookshelves());
        assertEquals(List.of("minecraft:protection", "minecraft:feather_falling"), prot4Feather1.conflictEnchantIds());
        assertEquals(34, prot4Feather1.firstMinPower());
        assertEquals(45, prot4Feather1.firstMaxPower());
        assertEquals(5, prot4Feather1.secondMinPower());
        assertEquals(29, prot4Feather1.secondMaxPower());

        // 2. Mutual exclusivity (including 3-way armor protection conflict)
        Map<String, Integer> threeProt = new LinkedHashMap<>();
        threeProt.put("minecraft:protection", 1);
        threeProt.put("minecraft:fire_protection", 1);
        threeProt.put("minecraft:blast_protection", 1);
        VanillaEnchantSimulator.FilterDiagnostic excl = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY,
            new SearchFilter(threeProt, Set.of(), SearchFilter.ALL_SLOTS_MASK)
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE, excl.status());
        assertFalse(excl.insufficientBookshelves());
        assertEquals(
            List.of("minecraft:protection", "minecraft:fire_protection", "minecraft:blast_protection"),
            excl.conflictEnchantIds()
        );

        // 3. Insufficient bookshelves: Protection IV [34,45] on Diamond Boots at 5 bookshelves (maxReachable=25)
        SearchFilter prot4Only = new SearchFilter(
            Map.of("minecraft:protection", 4), Set.of(), SearchFilter.ALL_SLOTS_MASK
        );
        VanillaEnchantSimulator.FilterDiagnostic lowBooks = VanillaEnchantSimulator.diagnoseFilterDetailed(
            5, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Only
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES, lowBooks.status());
        assertTrue(lowBooks.insufficientBookshelves());
        assertEquals(List.of("minecraft:protection"), lowBooks.conflictEnchantIds());
        assertEquals(34, lowBooks.requiredMinPower());
        assertEquals(25, lowBooks.maxReachableLevel());

        // 4. Slot mask restriction: 15 bookshelves but Slot 1 only -> insufficient slot power cap
        SearchFilter prot4Slot0Only = new SearchFilter(
            Map.of("minecraft:protection", 4), Set.of(), 0b001
        );
        VanillaEnchantSimulator.FilterDiagnostic lowSlot = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Slot0Only
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES, lowSlot.status());
        assertTrue(lowSlot.insufficientBookshelves());
        assertEquals(34, lowSlot.requiredMinPower());
        assertTrue(lowSlot.maxReachableLevel() < 34);

        // 5. Power V [41,56] on Bow (enchantability=1, maxReachableFull=38) is unreachable even at 15 bookshelves
        SearchFilter power5 = new SearchFilter(Map.of("minecraft:power", 5), Set.of(), SearchFilter.ALL_SLOTS_MASK);
        VanillaEnchantSimulator.FilterDiagnostic bowPower5At15 = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, BOW, VANILLA_26_4_1_REGISTRY, power5
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, bowPower5At15.status());
        assertFalse(bowPower5At15.insufficientBookshelves());
        assertEquals(41, bowPower5At15.requiredMinPower());
        assertEquals(38, bowPower5At15.maxReachableLevel());

        // Even at 0 bookshelves, Bow Power V must NOT mislead the user into blaming bookshelves
        VanillaEnchantSimulator.FilterDiagnostic bowPower5At0 = VanillaEnchantSimulator.diagnoseFilterDetailed(
            0, BOW, VANILLA_26_4_1_REGISTRY, power5
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, bowPower5At0.status());
        assertFalse(bowPower5At0.insufficientBookshelves());

        // 6. Sharpness V [45,65] on Diamond Sword (maxReachableFull=42) -> IMPOSSIBLE_LEVEL_RANGE
        VanillaEnchantSimulator.FilterDiagnostic sharp5Diamond = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_SWORD, VANILLA_26_4_1_REGISTRY,
            new SearchFilter(Map.of("minecraft:sharpness", 5), Set.of(), SearchFilter.ALL_SLOTS_MASK)
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, sharp5Diamond.status());
        assertFalse(sharp5Diamond.insufficientBookshelves());
        assertEquals(45, sharp5Diamond.requiredMinPower());

        // 7. Thorns is non-primary on Boots (anvil-only), primary on Chestplate
        SearchFilter thorns1 = new SearchFilter(Map.of("minecraft:thorns", 1), Set.of(), SearchFilter.ALL_SLOTS_MASK);
        VanillaEnchantSimulator.FilterDiagnostic thornsBoots = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, thorns1
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, thornsBoots.status());
        assertEquals(List.of("minecraft:thorns"), thornsBoots.conflictEnchantIds());

        VanillaEnchantSimulator.FilterDiagnostic thornsChest = VanillaEnchantSimulator.diagnoseFilterDetailed(
            15, DIAMOND_CHESTPLATE, VANILLA_26_4_1_REGISTRY, thorns1
        );
        assertTrue(thornsChest.isFeasible());
    }

    @Test
    void previewRequirementCompatibilityPredictsRowConflictsBeforeSelection() {
        SearchFilter prot4Selected = new SearchFilter(
            Map.of("minecraft:protection", 4), Set.of(), SearchFilter.ALL_SLOTS_MASK
        );

        // Hovering Feather Falling I while Protection IV is selected -> immediate interval conflict
        VanillaEnchantSimulator.FilterDiagnostic previewFeather = VanillaEnchantSimulator.previewRequirementCompatibility(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Selected, "minecraft:feather_falling", 1
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE, previewFeather.status());
        assertTrue(previewFeather.involvesEnchantment("minecraft:feather_falling"));
        assertTrue(previewFeather.involvesEnchantment("minecraft:protection"));

        // Hovering Fire Protection I while Protection IV is selected -> immediate exclusivity conflict
        VanillaEnchantSimulator.FilterDiagnostic previewFireProt = VanillaEnchantSimulator.previewRequirementCompatibility(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Selected, "minecraft:fire_protection", 1
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_EXCLUSIVE, previewFireProt.status());
        assertTrue(previewFireProt.involvesEnchantment("minecraft:fire_protection"));

        // Hovering Depth Strider III or Unbreaking III -> compatible
        assertTrue(VanillaEnchantSimulator.previewRequirementCompatibility(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Selected, "minecraft:depth_strider", 3
        ).isFeasible());
        assertTrue(VanillaEnchantSimulator.previewRequirementCompatibility(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, prot4Selected, "minecraft:unbreaking", 3
        ).isFeasible());

        // When current filter already has an unrelated conflict, previewing Unbreaking does not blame Unbreaking
        SearchFilter alreadyExclusive = new SearchFilter(
            Map.of("minecraft:protection", 4, "minecraft:fire_protection", 1),
            Set.of(),
            SearchFilter.ALL_SLOTS_MASK
        );
        VanillaEnchantSimulator.FilterDiagnostic previewUnbreaking = VanillaEnchantSimulator.previewRequirementCompatibility(
            15, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, alreadyExclusive, "minecraft:unbreaking", 1
        );
        assertFalse(previewUnbreaking.isFeasible());
        assertFalse(previewUnbreaking.involvesEnchantment("minecraft:unbreaking"));

        // Previewing Protection IV at 0 bookshelves -> IMPOSSIBLE_BOOKSHELVES
        VanillaEnchantSimulator.FilterDiagnostic previewLowBooks = VanillaEnchantSimulator.previewRequirementCompatibility(
            0, DIAMOND_BOOTS, VANILLA_26_4_1_REGISTRY, SearchFilter.empty(), "minecraft:protection", 4
        );
        assertEquals(VanillaEnchantSimulator.FilterFeasibility.IMPOSSIBLE_BOOKSHELVES, previewLowBooks.status());
        assertTrue(previewLowBooks.insufficientBookshelves());
        assertTrue(previewLowBooks.involvesEnchantment("minecraft:protection"));
    }

    @Test
    void diagnoseFilterDetailedHasZeroFalsePositivesAcrossThousandsOfRealRolls() {
        EnchantableItemSnapshot[] items = {
            DIAMOND_BOOTS, DIAMOND_CHESTPLATE, DIAMOND_PICKAXE,
            GOLDEN_PICKAXE, DIAMOND_SWORD, IRON_SWORD, BOW, BOOK
        };
        int[] bookshelves = {0, 5, 10, 15};
        int[] seeds = sampleSeeds(150);
        int verifiedSlots = 0;

        for (EnchantableItemSnapshot item : items) {
            for (int books : bookshelves) {
                for (int seed : seeds) {
                    TableSimulationResult table = VanillaEnchantSimulator.simulateTable(
                        seed, books, item, VANILLA_26_4_1_REGISTRY
                    );
                    for (int slot = 0; slot < 3; slot++) {
                        EnchantmentSlotResult sr = table.slots()[slot];
                        if (!sr.isAvailable()) {
                            continue;
                        }
                        Map<String, Integer> req = new LinkedHashMap<>();
                        for (SimulatedEnchantment se : sr.enchantments()) {
                            req.put(se.enchantment().id(), se.level());
                        }
                        SearchFilter filter = new SearchFilter(req, Set.of(), 1 << slot);
                        VanillaEnchantSimulator.FilterDiagnostic diag = VanillaEnchantSimulator.diagnoseFilterDetailed(
                            books, item, VANILLA_26_4_1_REGISTRY, filter
                        );
                        assertTrue(
                            diag.isFeasible(),
                            "FALSE POSITIVE detected! item=" + item.itemId()
                                + " books=" + books + " slot=" + slot + " req=" + req + " diag=" + diag
                        );
                        verifiedSlots++;
                    }
                }
            }
        }

        assertTrue(verifiedSlots > 10_000, "Must validate >10,000 real rolled slots, got " + verifiedSlots);
    }

    @Test
    void anvilOnlyAdapterMethodsHandleNullSafely() {
        assertTrue(McEnchantmentAdapter.getAnvilOnlyEnchantmentNames(null, null).isEmpty());
        assertTrue(McEnchantmentAdapter.getAnvilOnlyEnchantmentsForItem(null, null, VANILLA_26_4_1_REGISTRY).isEmpty());
    }

    private static void assertMatchesVanillaOracle(int xpSeed, int bookshelfCount, EnchantableItemSnapshot item) {
        OracleResult oracle = simulateWithMcLegacyRandom(xpSeed, bookshelfCount, item, VANILLA_26_4_1_REGISTRY);
        TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(
            xpSeed, bookshelfCount, item, VANILLA_26_4_1_REGISTRY
        );
        assertTableEqualsOracle(sim, oracle, xpSeed, bookshelfCount, item.itemId());

        int[] fastCosts = VanillaEnchantSimulator.simulateCostsOnly(xpSeed, bookshelfCount, item);
        assertArrayEquals(oracle.costs, fastCosts, "simulateCostsOnly mismatch for seed=" + xpSeed);
    }

    private static void assertTableEqualsOracle(
        TableSimulationResult sim,
        OracleResult oracle,
        int xpSeed,
        int bookshelfCount,
        String itemId
    ) {
        String ctx = "item=" + itemId + " seed=" + xpSeed + " books=" + bookshelfCount;
        for (int slot = 0; slot < 3; slot++) {
            EnchantmentSlotResult actual = sim.slots()[slot];
            assertEquals(slot, actual.slot(), ctx);
            assertEquals(oracle.costs[slot], actual.levelCost(), "cost mismatch at slot " + slot + " " + ctx);
            assertEquals(oracle.slotLists.get(slot), actual.enchantments(), "list mismatch at slot " + slot + " " + ctx);
            assertEquals(oracle.clueIds[slot], actual.clueRegistryId(), "clueId mismatch at slot " + slot + " " + ctx);
            assertEquals(oracle.clueLevels[slot], actual.clueLevel(), "clueLevel mismatch at slot " + slot + " " + ctx);
            if (oracle.clues[slot] == null) {
                assertNull(actual.clue(), ctx);
            } else {
                assertNotNull(actual.clue(), ctx);
                assertEquals(oracle.clues[slot], actual.clue(), ctx);
            }
        }
    }

    /**
     * Independent reference implementation directly using Minecraft 26.4.1's
     * {@link LegacyRandomSource} and {@link WeightedRandom}.
     */
    private static OracleResult simulateWithMcLegacyRandom(
        int xpSeed,
        int bookshelfCount,
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        int[] costs = new int[3];
        int[] clueIds = {-1, -1, -1};
        int[] clueLevels = {-1, -1, -1};
        SimulatedEnchantment[] clues = new SimulatedEnchantment[3];
        List<List<SimulatedEnchantment>> slotLists = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        int bookRemovalCount = 0;

        if (!item.isEnchantable()) {
            return new OracleResult(costs, slotLists, clues, clueIds, clueLevels, 0);
        }

        int books = Math.max(0, Math.min(bookshelfCount, 15));
        RandomSource random = new LegacyRandomSource(0L);
        random.setSeed((long) xpSeed);

        for (int slot = 0; slot < 3; slot++) {
            int base = random.nextInt(8) + 1 + (books >> 1) + random.nextInt(books + 1);
            int cost = switch (slot) {
                case 0 -> Math.max(base / 3, 1);
                case 1 -> base * 2 / 3 + 1;
                default -> Math.max(base, books * 2);
            };
            costs[slot] = cost < slot + 1 ? 0 : cost;
        }

        for (int slot = 0; slot < 3; slot++) {
            if (costs[slot] <= 0) {
                continue;
            }
            random.setSeed((long) (xpSeed + slot));
            int enchVal = item.enchantability();
            int level = costs[slot] + 1 + random.nextInt(enchVal / 4 + 1) + random.nextInt(enchVal / 4 + 1);
            float delta = (random.nextFloat() + random.nextFloat() - 1.0f) * 0.15f;
            level = Math.clamp((long) Math.round((float) level + (float) level * delta), 1, Integer.MAX_VALUE);

            List<SimulatedEnchantment> available = new ArrayList<>();
            for (EnchantmentDef def : registry.inEnchantingTableOrder()) {
                if (item.isBook() || item.primaryEnchantmentIds().contains(def.id())) {
                    for (int lvl = def.maxLevel(); lvl >= def.minLevel(); lvl--) {
                        if (level >= def.getMinCost(lvl) && level <= def.getMaxCost(lvl)) {
                            available.add(new SimulatedEnchantment(def, lvl));
                            break;
                        }
                    }
                }
            }

            List<SimulatedEnchantment> picked = new ArrayList<>();
            if (!available.isEmpty()) {
                WeightedRandom.getRandomItem(random, available, se -> se.enchantment().weight()).ifPresent(picked::add);
                while (random.nextInt(50) <= level) {
                    if (!picked.isEmpty()) {
                        SimulatedEnchantment last = picked.getLast();
                        available.removeIf(cand -> !last.enchantment().isCompatibleWith(cand.enchantment()));
                    }
                    if (available.isEmpty()) {
                        break;
                    }
                    WeightedRandom.getRandomItem(random, available, se -> se.enchantment().weight()).ifPresent(picked::add);
                    level /= 2;
                }
            }

            if (item.isBook() && picked.size() > 1) {
                picked.remove(random.nextInt(picked.size()));
                bookRemovalCount++;
            }

            slotLists.get(slot).addAll(picked);
            if (!picked.isEmpty()) {
                SimulatedEnchantment clue = picked.get(random.nextInt(picked.size()));
                clues[slot] = clue;
                clueIds[slot] = clue.enchantment().registryId();
                clueLevels[slot] = clue.level();
            }
        }

        return new OracleResult(costs, slotLists, clues, clueIds, clueLevels, bookRemovalCount);
    }

    private record OracleResult(
        int[] costs,
        List<List<SimulatedEnchantment>> slotLists,
        SimulatedEnchantment[] clues,
        int[] clueIds,
        int[] clueLevels,
        int bookRemovalCount
    ) {
    }

    private static int[] sampleSeeds(int count) {
        int[] seeds = new int[count];
        int x = 0x13579BDF;
        for (int i = 0; i < count; i++) {
            // Deterministic Weyl-step spread across positive, negative, and boundary ints.
            x = x * 1664525 + 1013904223;
            seeds[i] = x;
        }
        seeds[0] = 0;
        seeds[1] = 1;
        seeds[2] = -1;
        seeds[3] = Integer.MAX_VALUE;
        seeds[4] = Integer.MIN_VALUE;
        return seeds;
    }

    /**
     * Exact MC 26.4.1 {@code data/minecraft/tags/enchantment/non_treasure.json} ordering
     * and {@code data/minecraft/enchantment/*.json} definitions.
     */
    static EnchantmentRegistrySnapshot buildVanilla2641Registry() {
        Set<String> armorExcl = Set.of(
            "minecraft:protection", "minecraft:blast_protection",
            "minecraft:fire_protection", "minecraft:projectile_protection"
        );
        Set<String> bootsExcl = Set.of("minecraft:frost_walker", "minecraft:depth_strider");
        Set<String> damageExcl = Set.of(
            "minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods",
            "minecraft:impaling", "minecraft:density", "minecraft:breach"
        );
        Set<String> miningExcl = Set.of("minecraft:fortune", "minecraft:silk_touch");
        Set<String> bowExcl = Set.of("minecraft:infinity", "minecraft:mending");
        Set<String> riptideExcl = Set.of("minecraft:loyalty", "minecraft:channeling");
        Set<String> crossbowExcl = Set.of("minecraft:multishot", "minecraft:piercing");

        List<EnchantmentDef> defs = new ArrayList<>();
        int regId = 0;
        defs.add(def("protection", regId++, 4, 10, 1, 11, 12, 11, armorExcl));
        defs.add(def("fire_protection", regId++, 4, 5, 10, 8, 18, 8, armorExcl));
        defs.add(def("feather_falling", regId++, 4, 5, 5, 6, 11, 6, Set.of()));
        defs.add(def("blast_protection", regId++, 4, 2, 5, 8, 13, 8, armorExcl));
        defs.add(def("projectile_protection", regId++, 4, 5, 3, 6, 9, 6, armorExcl));
        defs.add(def("respiration", regId++, 3, 2, 10, 10, 40, 10, Set.of()));
        defs.add(def("aqua_affinity", regId++, 1, 2, 1, 0, 41, 0, Set.of()));
        defs.add(def("thorns", regId++, 3, 1, 10, 20, 60, 20, Set.of()));
        defs.add(def("depth_strider", regId++, 3, 2, 10, 10, 25, 10, bootsExcl));
        defs.add(def("sharpness", regId++, 5, 10, 1, 11, 21, 11, damageExcl));
        defs.add(def("smite", regId++, 5, 5, 5, 8, 25, 8, damageExcl));
        defs.add(def("bane_of_arthropods", regId++, 5, 5, 5, 8, 25, 8, damageExcl));
        defs.add(def("knockback", regId++, 2, 5, 5, 20, 55, 20, Set.of()));
        defs.add(def("fire_aspect", regId++, 2, 2, 10, 20, 60, 20, Set.of()));
        defs.add(def("looting", regId++, 3, 2, 15, 9, 65, 9, Set.of()));
        defs.add(def("sweeping_edge", regId++, 3, 2, 5, 9, 20, 9, Set.of()));
        defs.add(def("efficiency", regId++, 5, 10, 1, 10, 51, 10, Set.of()));
        defs.add(def("silk_touch", regId++, 1, 1, 15, 0, 65, 0, miningExcl));
        defs.add(def("unbreaking", regId++, 3, 5, 5, 8, 55, 8, Set.of()));
        defs.add(def("fortune", regId++, 3, 2, 15, 9, 65, 9, miningExcl));
        defs.add(def("power", regId++, 5, 10, 1, 10, 16, 10, Set.of()));
        defs.add(def("punch", regId++, 2, 2, 12, 20, 37, 20, Set.of()));
        defs.add(def("flame", regId++, 1, 2, 20, 0, 50, 0, Set.of()));
        defs.add(def("infinity", regId++, 1, 1, 20, 0, 50, 0, bowExcl));
        defs.add(def("luck_of_the_sea", regId++, 3, 2, 15, 9, 65, 9, Set.of()));
        defs.add(def("lure", regId++, 3, 2, 15, 9, 65, 9, Set.of()));
        defs.add(def("loyalty", regId++, 3, 5, 12, 7, 50, 0, Set.of()));
        defs.add(def("impaling", regId++, 5, 2, 1, 8, 21, 8, damageExcl));
        defs.add(def("riptide", regId++, 3, 2, 17, 7, 50, 0, riptideExcl));
        defs.add(def("channeling", regId++, 1, 1, 25, 0, 50, 0, Set.of()));
        defs.add(def("multishot", regId++, 1, 2, 20, 0, 50, 0, crossbowExcl));
        defs.add(def("quick_charge", regId++, 3, 5, 12, 20, 50, 0, Set.of()));
        defs.add(def("piercing", regId++, 4, 10, 1, 10, 50, 0, crossbowExcl));
        defs.add(def("density", regId++, 5, 5, 5, 8, 25, 8, damageExcl));
        defs.add(def("breach", regId++, 4, 2, 15, 9, 65, 9, damageExcl));
        defs.add(def("lunge", regId++, 3, 5, 5, 8, 25, 8, Set.of()));

        Map<String, EnchantmentDef> byId = new LinkedHashMap<>();
        Map<Integer, EnchantmentDef> byRegId = new LinkedHashMap<>();
        for (EnchantmentDef d : defs) {
            byId.put(d.id(), d);
            byRegId.put(d.registryId(), d);
        }
        return new EnchantmentRegistrySnapshot(defs, byId, byRegId);
    }

    private static EnchantmentDef def(
        String path,
        int registryId,
        int maxLevel,
        int weight,
        int minBase,
        int minPerLevel,
        int maxBase,
        int maxPerLevel,
        Set<String> exclusiveIds
    ) {
        return new EnchantmentDef(
            "minecraft:" + path,
            "enchantment.minecraft." + path,
            registryId,
            1,
            maxLevel,
            weight,
            minBase,
            minPerLevel,
            maxBase,
            maxPerLevel,
            exclusiveIds
        );
    }
}
