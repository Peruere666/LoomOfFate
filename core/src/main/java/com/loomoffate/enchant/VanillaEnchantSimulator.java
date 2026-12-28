package com.loomoffate.enchant;

import com.loomoffate.rng.LegacyLcg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Stateless, pure-Java reimplementation of vanilla Minecraft enchanting table generation
 * (1.12.2 through 26.4.1), including zero-false-positive real-time filter feasibility diagnostics.
 */
public final class VanillaEnchantSimulator {
    public static final int MAX_EFFECTIVE_BOOKSHELVES = 15;
    private static final int CONSERVATIVE_POWER_MARGIN = 2;

    public enum FilterFeasibility {
        FEASIBLE,
        IMPOSSIBLE_EXCLUSIVE,
        IMPOSSIBLE_LEVEL_RANGE,
        IMPOSSIBLE_BOOKSHELVES
    }

    public static final class FilterDiagnostic {
        private final FilterFeasibility status;
        private final boolean insufficientBookshelves;
        private final List<String> conflictEnchantIds;
        private final int firstMinPower;
        private final int firstMaxPower;
        private final int secondMinPower;
        private final int secondMaxPower;
        private final int maxReachableLevel;
        private final int requiredMinPower;

        public FilterDiagnostic(
            FilterFeasibility status,
            boolean insufficientBookshelves,
            List<String> conflictEnchantIds,
            int firstMinPower,
            int firstMaxPower,
            int secondMinPower,
            int secondMaxPower,
            int maxReachableLevel,
            int requiredMinPower
        ) {
            this.status = Objects.requireNonNull(status, "status");
            this.insufficientBookshelves = insufficientBookshelves;
            this.conflictEnchantIds = (conflictEnchantIds == null || conflictEnchantIds.isEmpty())
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(conflictEnchantIds));
            this.firstMinPower = firstMinPower;
            this.firstMaxPower = firstMaxPower;
            this.secondMinPower = secondMinPower;
            this.secondMaxPower = secondMaxPower;
            this.maxReachableLevel = maxReachableLevel;
            this.requiredMinPower = requiredMinPower;
        }

        public FilterFeasibility status() {
            return status;
        }

        public boolean insufficientBookshelves() {
            return insufficientBookshelves;
        }

        public List<String> conflictEnchantIds() {
            return conflictEnchantIds;
        }

        public int firstMinPower() {
            return firstMinPower;
        }

        public int firstMaxPower() {
            return firstMaxPower;
        }

        public int secondMinPower() {
            return secondMinPower;
        }

        public int secondMaxPower() {
            return secondMaxPower;
        }

        public int maxReachableLevel() {
            return maxReachableLevel;
        }

        public int requiredMinPower() {
            return requiredMinPower;
        }

        public boolean isFeasible() {
            return status == FilterFeasibility.FEASIBLE;
        }

        public boolean involvesEnchantment(String enchantId) {
            return enchantId != null && conflictEnchantIds.contains(enchantId);
        }

        public static FilterDiagnostic feasible(int maxReachableLevel, int requiredMinPower) {
            return new FilterDiagnostic(
                FilterFeasibility.FEASIBLE,
                false,
                Collections.<String>emptyList(),
                0, 0, 0, 0,
                maxReachableLevel,
                requiredMinPower
            );
        }
    }

    private static final class RequiredPowerEntry {
        final EnchantmentDef def;
        final int minLevel;
        final int minPower;
        final int maxPower;

        RequiredPowerEntry(EnchantmentDef def, int minLevel, int minPower, int maxPower) {
            this.def = def;
            this.minLevel = minLevel;
            this.minPower = minPower;
            this.maxPower = maxPower;
        }

        boolean acceptsPower(int modifiedLevel) {
            for (int k = minLevel; k <= def.maxLevel(); k++) {
                if (modifiedLevel >= def.getMinCost(k) && modifiedLevel <= def.getMaxCost(k)) {
                    return true;
                }
            }
            return false;
        }
    }

    private VanillaEnchantSimulator() {
    }

    public static FilterFeasibility diagnoseFilterFeasibility(
        int bookshelfCount,
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry,
        SearchFilter filter
    ) {
        return diagnoseFilterDetailed(bookshelfCount, item, registry, filter).status();
    }

    public static FilterDiagnostic diagnoseFilterDetailed(
        int bookshelfCount,
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry,
        SearchFilter filter
    ) {
        if (item == null || !item.isEnchantable() || registry == null) {
            return FilterDiagnostic.feasible(0, 0);
        }

        int allowedMask = filter == null ? SearchFilter.ALL_SLOTS_MASK : filter.allowedSlotMask();
        int maxReachableLevel = computeMaxReachableLevel(bookshelfCount, allowedMask, item);

        if (filter == null || filter.requiredMinLevels().isEmpty()) {
            return FilterDiagnostic.feasible(maxReachableLevel, 0);
        }

        List<EnchantmentDef> legalDefs = filterLegalDefinitions(item, registry);
        Map<String, EnchantmentDef> legalById = new LinkedHashMap<String, EnchantmentDef>(legalDefs.size() * 2);
        for (EnchantmentDef def : legalDefs) {
            legalById.put(def.id(), def);
        }

        List<String> illegalIds = new ArrayList<String>();
        for (Map.Entry<String, Integer> entry : filter.requiredMinLevels().entrySet()) {
            String reqId = entry.getKey();
            int rawMinLevel = entry.getValue().intValue();
            EnchantmentDef def = legalById.get(reqId);
            if (def == null || rawMinLevel > def.maxLevel()) {
                illegalIds.add(reqId);
            }
        }
        if (!illegalIds.isEmpty()) {
            Collections.sort(illegalIds, new Comparator<String>() {
                @Override
                public int compare(String a, String b) {
                    return a.compareTo(b);
                }
            });
            return new FilterDiagnostic(
                FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE,
                false,
                illegalIds,
                0, 0, 0, 0,
                maxReachableLevel,
                0
            );
        }

        List<RequiredPowerEntry> required = new ArrayList<RequiredPowerEntry>(filter.requiredMinLevels().size());
        int globalMaxPower = 0;
        for (EnchantmentDef def : legalDefs) {
            Integer rawMinLevelObj = filter.requiredMinLevels().get(def.id());
            if (rawMinLevelObj == null) {
                continue;
            }
            int effectiveMinLevel = Math.max(rawMinLevelObj.intValue(), def.minLevel());
            int minPower = Integer.MAX_VALUE;
            int maxPower = Integer.MIN_VALUE;
            for (int k = effectiveMinLevel; k <= def.maxLevel(); k++) {
                minPower = Math.min(minPower, def.getMinCost(k));
                maxPower = Math.max(maxPower, def.getMaxCost(k));
            }
            if (maxPower < 1) {
                return new FilterDiagnostic(
                    FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE,
                    false,
                    Collections.singletonList(def.id()),
                    minPower, maxPower, 0, 0,
                    maxReachableLevel,
                    0
                );
            }
            globalMaxPower = Math.max(globalMaxPower, maxPower);
            required.add(new RequiredPowerEntry(def, effectiveMinLevel, minPower, maxPower));
        }

        Set<String> exclusiveConflictIds = new LinkedHashSet<String>();
        RequiredPowerEntry firstExclA = null;
        RequiredPowerEntry firstExclB = null;
        for (int i = 0; i < required.size(); i++) {
            RequiredPowerEntry reqA = required.get(i);
            for (int j = i + 1; j < required.size(); j++) {
                RequiredPowerEntry reqB = required.get(j);
                if (!reqA.def.id().equals(reqB.def.id()) && !reqA.def.isCompatibleWith(reqB.def)) {
                    if (firstExclA == null) {
                        firstExclA = reqA;
                        firstExclB = reqB;
                    }
                    exclusiveConflictIds.add(reqA.def.id());
                    exclusiveConflictIds.add(reqB.def.id());
                }
            }
        }
        if (firstExclA != null) {
            return new FilterDiagnostic(
                FilterFeasibility.IMPOSSIBLE_EXCLUSIVE,
                false,
                new ArrayList<String>(exclusiveConflictIds),
                firstExclA.minPower, firstExclA.maxPower,
                firstExclB.minPower, firstExclB.maxPower,
                maxReachableLevel,
                0
            );
        }

        int searchUpper = Math.max(maxReachableLevel, globalMaxPower);
        int firstGlobalValidPower = -1;
        for (int lvl = 1; lvl <= searchUpper; lvl++) {
            if (allAcceptPower(required, lvl)) {
                firstGlobalValidPower = lvl;
                break;
            }
        }

        if (firstGlobalValidPower < 0) {
            Set<String> disjointIds = new LinkedHashSet<String>();
            RequiredPowerEntry firstDisjointA = null;
            RequiredPowerEntry firstDisjointB = null;
            for (int i = 0; i < required.size(); i++) {
                RequiredPowerEntry reqA = required.get(i);
                for (int j = i + 1; j < required.size(); j++) {
                    RequiredPowerEntry reqB = required.get(j);
                    if (!hasPowerOverlap(reqA, reqB)) {
                        if (firstDisjointA == null) {
                            firstDisjointA = reqA;
                            firstDisjointB = reqB;
                        }
                        disjointIds.add(reqA.def.id());
                        disjointIds.add(reqB.def.id());
                    }
                }
            }
            if (firstDisjointA == null) {
                for (RequiredPowerEntry req : required) {
                    disjointIds.add(req.def.id());
                }
                firstDisjointA = required.get(0);
                firstDisjointB = required.size() > 1 ? required.get(1) : null;
            }
            return new FilterDiagnostic(
                FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE,
                false,
                new ArrayList<String>(disjointIds),
                firstDisjointA.minPower, firstDisjointA.maxPower,
                firstDisjointB != null ? firstDisjointB.minPower : 0,
                firstDisjointB != null ? firstDisjointB.maxPower : 0,
                maxReachableLevel,
                0
            );
        }

        if (firstGlobalValidPower <= maxReachableLevel) {
            return FilterDiagnostic.feasible(maxReachableLevel, firstGlobalValidPower);
        }

        int maxReachableFullTable = computeMaxReachableLevel(
            MAX_EFFECTIVE_BOOKSHELVES,
            SearchFilter.ALL_SLOTS_MASK,
            item
        );
        boolean insufficientBookshelves = firstGlobalValidPower <= maxReachableFullTable;
        FilterFeasibility status = insufficientBookshelves
            ? FilterFeasibility.IMPOSSIBLE_BOOKSHELVES
            : FilterFeasibility.IMPOSSIBLE_LEVEL_RANGE;

        Set<String> bottleneckIds = new LinkedHashSet<String>();
        RequiredPowerEntry primaryBottleneck = null;
        for (RequiredPowerEntry req : required) {
            if (req.minPower > maxReachableLevel) {
                bottleneckIds.add(req.def.id());
                if (primaryBottleneck == null || req.minPower > primaryBottleneck.minPower) {
                    primaryBottleneck = req;
                }
            }
        }
        if (primaryBottleneck == null) {
            for (RequiredPowerEntry req : required) {
                bottleneckIds.add(req.def.id());
                if (primaryBottleneck == null || req.minPower > primaryBottleneck.minPower) {
                    primaryBottleneck = req;
                }
            }
        }

        return new FilterDiagnostic(
            status,
            insufficientBookshelves,
            new ArrayList<String>(bottleneckIds),
            primaryBottleneck.minPower, primaryBottleneck.maxPower,
            0, 0,
            maxReachableLevel,
            firstGlobalValidPower
        );
    }

    public static FilterDiagnostic previewRequirementCompatibility(
        int bookshelfCount,
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry,
        SearchFilter currentFilter,
        String candidateId,
        int candidateMinLevel
    ) {
        if (candidateId == null || candidateId.isEmpty() || candidateMinLevel <= 0) {
            return diagnoseFilterDetailed(bookshelfCount, item, registry, currentFilter);
        }

        Map<String, Integer> mergedRequired = new LinkedHashMap<String, Integer>();
        Set<String> mergedExcluded = new LinkedHashSet<String>();
        int allowedSlotMask = SearchFilter.ALL_SLOTS_MASK;
        if (currentFilter != null) {
            mergedRequired.putAll(currentFilter.requiredMinLevels());
            mergedExcluded.addAll(currentFilter.excludedIds());
            allowedSlotMask = currentFilter.allowedSlotMask();
        }
        mergedExcluded.remove(candidateId);
        mergedRequired.put(candidateId, Integer.valueOf(candidateMinLevel));

        SearchFilter previewFilter = new SearchFilter(mergedRequired, mergedExcluded, allowedSlotMask);
        return diagnoseFilterDetailed(bookshelfCount, item, registry, previewFilter);
    }

    private static int computeMaxReachableLevel(
        int bookshelfCount,
        int allowedSlotMask,
        EnchantableItemSnapshot item
    ) {
        int clampedBookshelves = clampBookshelves(bookshelfCount);
        int baseMax = 8 + (clampedBookshelves >> 1) + clampedBookshelves;
        int maxCost = 0;
        if ((allowedSlotMask & (1 << 0)) != 0) {
            maxCost = Math.max(maxCost, Math.max(baseMax / 3, 1));
        }
        if ((allowedSlotMask & (1 << 1)) != 0) {
            maxCost = Math.max(maxCost, baseMax * 2 / 3 + 1);
        }
        if ((allowedSlotMask & (1 << 2)) != 0) {
            maxCost = Math.max(maxCost, Math.max(baseMax, clampedBookshelves * 2));
        }
        if (maxCost <= 0) {
            return 0;
        }
        int maxRawLevel = maxCost + 1 + 2 * (item.enchantability() / 4);
        return Math.round(maxRawLevel * 1.15f) + CONSERVATIVE_POWER_MARGIN;
    }

    private static boolean allAcceptPower(List<RequiredPowerEntry> required, int modifiedLevel) {
        for (int i = 0; i < required.size(); i++) {
            if (!required.get(i).acceptsPower(modifiedLevel)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasPowerOverlap(RequiredPowerEntry a, RequiredPowerEntry b) {
        int lo = Math.max(1, Math.max(a.minPower, b.minPower));
        int hi = Math.min(a.maxPower, b.maxPower);
        for (int lvl = lo; lvl <= hi; lvl++) {
            if (a.acceptsPower(lvl) && b.acceptsPower(lvl)) {
                return true;
            }
        }
        return false;
    }

    public static TableSimulationResult simulateTable(
        int xpSeed,
        int bookshelfCount,
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        int clampedBookshelves = clampBookshelves(bookshelfCount);
        EnchantmentSlotResult[] slots = new EnchantmentSlotResult[3];

        if (item == null || !item.isEnchantable()) {
            for (int slot = 0; slot < 3; slot++) {
                slots[slot] = new EnchantmentSlotResult(slot, 0, Collections.<SimulatedEnchantment>emptyList(), null);
            }
            return new TableSimulationResult(xpSeed, clampedBookshelves, slots);
        }

        LegacyLcg rng = new LegacyLcg(0L);
        int[] costs = new int[3];
        simulateCostsInto(rng, xpSeed, clampedBookshelves, costs);

        List<EnchantmentDef> legalDefs = filterLegalDefinitions(item, registry);
        List<SimulatedEnchantment> available = new ArrayList<SimulatedEnchantment>(legalDefs.size());
        List<SimulatedEnchantment> result = new ArrayList<SimulatedEnchantment>(8);

        for (int slot = 0; slot < 3; slot++) {
            int cost = costs[slot];
            if (cost <= 0) {
                slots[slot] = new EnchantmentSlotResult(slot, 0, Collections.<SimulatedEnchantment>emptyList(), null);
                continue;
            }
            simulateSlotRaw(rng, xpSeed, slot, cost, item, legalDefs, available, result);
            SimulatedEnchantment clue = null;
            if (!result.isEmpty()) {
                clue = result.get(rng.nextInt(result.size()));
            }
            slots[slot] = new EnchantmentSlotResult(slot, cost, result, clue);
        }

        return new TableSimulationResult(xpSeed, clampedBookshelves, slots);
    }

    public static int[] simulateCostsOnly(int xpSeed, int bookshelfCount, EnchantableItemSnapshot item) {
        int[] costs = new int[3];
        if (item == null || !item.isEnchantable()) {
            return costs;
        }
        LegacyLcg rng = new LegacyLcg(0L);
        simulateCostsInto(rng, xpSeed, clampBookshelves(bookshelfCount), costs);
        return costs;
    }

    public static int clampBookshelves(int bookshelfCount) {
        if (bookshelfCount < 0) {
            return 0;
        }
        if (bookshelfCount > MAX_EFFECTIVE_BOOKSHELVES) {
            return MAX_EFFECTIVE_BOOKSHELVES;
        }
        return bookshelfCount;
    }

    public static List<EnchantmentDef> filterLegalDefinitions(
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        if (item == null || !item.isEnchantable() || registry == null) {
            return Collections.emptyList();
        }
        List<EnchantmentDef> ordered = registry.inEnchantingTableOrder();
        if (ordered.isEmpty()) {
            return Collections.emptyList();
        }
        if (item.isBook()) {
            return ordered;
        }
        List<EnchantmentDef> legal = new ArrayList<EnchantmentDef>(ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            EnchantmentDef def = ordered.get(i);
            if (item.primaryEnchantmentIds().contains(def.id())) {
                legal.add(def);
            }
        }
        return Collections.unmodifiableList(legal);
    }

    static EnchantmentSlotResult findFirstMatchingSlot(
        int xpSeed,
        int clampedBookshelves,
        EnchantableItemSnapshot item,
        List<EnchantmentDef> legalDefs,
        SearchFilter filter,
        LegacyLcg scratchRng,
        int[] scratchCosts,
        List<SimulatedEnchantment> scratchAvailable,
        List<SimulatedEnchantment> scratchResult
    ) {
        if (item == null || !item.isEnchantable() || legalDefs.isEmpty()) {
            return null;
        }
        int allowedMask = filter.allowedSlotMask();
        if (allowedMask == 0) {
            return null;
        }

        simulateCostsInto(scratchRng, xpSeed, clampedBookshelves, scratchCosts);

        for (int slot = 0; slot < 3; slot++) {
            if ((allowedMask & (1 << slot)) == 0) {
                continue;
            }
            int cost = scratchCosts[slot];
            if (cost <= 0) {
                continue;
            }
            simulateSlotRaw(scratchRng, xpSeed, slot, cost, item, legalDefs, scratchAvailable, scratchResult);
            if (matchesScratch(filter, scratchResult)) {
                SimulatedEnchantment clue = scratchResult.get(scratchRng.nextInt(scratchResult.size()));
                return new EnchantmentSlotResult(slot, cost, scratchResult, clue);
            }
        }
        return null;
    }

    private static boolean matchesScratch(SearchFilter filter, List<SimulatedEnchantment> enchantments) {
        if (enchantments.isEmpty()) {
            return false;
        }
        Set<String> excludedIds = filter.excludedIds();
        if (!excludedIds.isEmpty()) {
            for (int i = 0; i < enchantments.size(); i++) {
                if (excludedIds.contains(enchantments.get(i).enchantment().id())) {
                    return false;
                }
            }
        }
        Map<String, Integer> required = filter.requiredMinLevels();
        if (!required.isEmpty()) {
            for (Map.Entry<String, Integer> req : required.entrySet()) {
                String reqId = req.getKey();
                int minLvl = req.getValue().intValue();
                boolean found = false;
                for (int i = 0; i < enchantments.size(); i++) {
                    SimulatedEnchantment se = enchantments.get(i);
                    if (se.enchantment().id().equals(reqId) && se.level() >= minLvl) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void simulateCostsInto(LegacyLcg rng, int xpSeed, int clampedBookshelves, int[] outCosts) {
        rng.setSeed((long) xpSeed);
        for (int slot = 0; slot < 3; slot++) {
            int base = rng.nextInt(8) + 1 + (clampedBookshelves >> 1) + rng.nextInt(clampedBookshelves + 1);
            int cost;
            if (slot == 0) {
                cost = Math.max(base / 3, 1);
            } else if (slot == 1) {
                cost = base * 2 / 3 + 1;
            } else {
                cost = Math.max(base, clampedBookshelves * 2);
            }
            if (cost < slot + 1) {
                cost = 0;
            }
            outCosts[slot] = cost;
        }
    }

    private static void simulateSlotRaw(
        LegacyLcg rng,
        int xpSeed,
        int slot,
        int cost,
        EnchantableItemSnapshot item,
        List<EnchantmentDef> legalDefs,
        List<SimulatedEnchantment> available,
        List<SimulatedEnchantment> result
    ) {
        result.clear();
        if (cost <= 0 || !item.isEnchantable() || legalDefs.isEmpty()) {
            return;
        }

        rng.setSeed((long) (xpSeed + slot));

        int enchVal = item.enchantability();
        int bonusBound = enchVal / 4 + 1;
        int level = cost + 1 + rng.nextInt(bonusBound) + rng.nextInt(bonusBound);
        float delta = (rng.nextFloat() + rng.nextFloat() - 1.0f) * 0.15f;
        int rounded = Math.round((float) level + (float) level * delta);
        level = rounded < 1 ? 1 : rounded;

        available.clear();
        for (int i = 0; i < legalDefs.size(); i++) {
            EnchantmentDef def = legalDefs.get(i);
            for (int lvl = def.maxLevel(); lvl >= def.minLevel(); lvl--) {
                if (level >= def.getMinCost(lvl) && level <= def.getMaxCost(lvl)) {
                    available.add(new SimulatedEnchantment(def, lvl));
                    break;
                }
            }
        }

        if (!available.isEmpty()) {
            SimulatedEnchantment first = pickWeightedRandom(rng, available);
            if (first != null) {
                result.add(first);
            }
            while (rng.nextInt(50) <= level) {
                if (!result.isEmpty()) {
                    EnchantmentDef lastDef = result.get(result.size() - 1).enchantment();
                    filterCompatibleInPlace(available, lastDef);
                }
                if (available.isEmpty()) {
                    break;
                }
                SimulatedEnchantment next = pickWeightedRandom(rng, available);
                if (next != null) {
                    result.add(next);
                }
                level /= 2;
            }
        }

        if (item.isBook() && result.size() > 1) {
            result.remove(rng.nextInt(result.size()));
        }
    }

    private static void filterCompatibleInPlace(List<SimulatedEnchantment> available, EnchantmentDef lastDef) {
        int write = 0;
        int size = available.size();
        for (int i = 0; i < size; i++) {
            SimulatedEnchantment candidate = available.get(i);
            if (lastDef.isCompatibleWith(candidate.enchantment())) {
                available.set(write++, candidate);
            }
        }
        for (int i = size - 1; i >= write; i--) {
            available.remove(i);
        }
    }

    private static SimulatedEnchantment pickWeightedRandom(LegacyLcg rng, List<SimulatedEnchantment> items) {
        long totalWeightLong = 0L;
        for (int i = 0; i < items.size(); i++) {
            totalWeightLong += items.get(i).enchantment().weight();
        }
        if (totalWeightLong > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Sum of weights must be <= 2147483647");
        }
        int totalWeight = (int) totalWeightLong;
        if (totalWeight < 0) {
            throw new IllegalArgumentException("Negative total weight in getRandomItem");
        }
        if (totalWeight == 0) {
            return null;
        }
        int pick = rng.nextInt(totalWeight);
        for (int i = 0; i < items.size(); i++) {
            SimulatedEnchantment item = items.get(i);
            pick -= item.enchantment().weight();
            if (pick < 0) {
                return item;
            }
        }
        return null;
    }
}
