package com.loomoffate.gui;

import com.loomoffate.action.ActionStatusSnapshot;
import com.loomoffate.action.AutoDropExecutor;
import com.loomoffate.action.AutoSolveController;
import com.loomoffate.action.JunkItemWhitelist;
import com.loomoffate.action.TargetHighlightState;
import com.loomoffate.config.ConfigManager;
import com.loomoffate.config.LoomOfFateConfig;
import com.loomoffate.enchant.AsyncEnchantSearcher;
import com.loomoffate.enchant.EnchantableItemSnapshot;
import com.loomoffate.enchant.EnchantmentDef;
import com.loomoffate.enchant.EnchantmentRegistrySnapshot;
import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.ForgeEnchantmentAdapter;
import com.loomoffate.enchant.SearchFilter;
import com.loomoffate.enchant.SearchMode;
import com.loomoffate.enchant.SearchPlan;
import com.loomoffate.enchant.SearchProgress;
import com.loomoffate.enchant.SearchRequest;
import com.loomoffate.enchant.SimulatedEnchantment;
import com.loomoffate.enchant.TableSimulationResult;
import com.loomoffate.enchant.VanillaEnchantSimulator;
import com.loomoffate.rng.RngStatus;
import com.loomoffate.rng.ShadowRngManager;
import com.loomoffate.rng.XpSeedSolver;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiEnchantment;
import net.minecraft.client.resources.I18n;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;

/**
 * MC 1.12.2 Forge enchanting table GUI controller (0 Mixin, 0 reflection, Java 8).
 */
public final class LoomOfFateGuiController {
    private static final int[] MAX_DROP_PRESETS = {500, 2000, 5000, 20000};
    private static final int MISMATCH_DEBOUNCE_TICKS = 4;

    private final ConfigManager configManager;
    private final ShadowRngManager rngManager;
    private final AsyncEnchantSearcher searcher;
    private final AutoSolveController autoSolve;
    private final AutoDropExecutor autoDrop;
    private final TargetHighlightState highlightState;

    private LoomOfFateSidebarWidget activeSidebar;
    private int lastLeftPos;
    private int lastTopPos;
    private int lastImageWidth;
    private int lastImageHeight;

    private BlockPos cachedTablePos;
    private EnchantmentRegistrySnapshot cachedRegistry;
    private EnchantableItemSnapshot cachedItemSnapshot;
    private String lastItemId = "";
    private List<EnchantmentDef> legalEnchantments = Collections.emptyList();
    private List<String> anvilOnlyEnchantments = Collections.emptyList();
    private int cachedBookshelfCount;
    private int lastBookshelfCount = -1;
    private TableSimulationResult currentSimulation;
    private int[] lastCosts = new int[3];
    private int[] lastClues = {-1, -1, -1};
    private int[] lastClueLevels = {-1, -1, -1};
    private short lastMaskedShortSeed;
    private boolean hasCachedObservation;
    private boolean liftAttemptedForObservation;
    private int syncedMismatchTicks;

    private final Map<String, Integer> requiredMinLevels = new LinkedHashMap<String, Integer>();
    private final Set<String> excludedIds = new HashSet<String>();
    private int allowedSlotMask = 0b111;
    private VanillaEnchantSimulator.FilterDiagnostic currentDiagnostic;
    private int filterRevision;

    private boolean junkEditorOpen;

    private volatile SearchPlan latestSearchPlan;
    private volatile boolean searchCompletedWithoutMatch;
    private volatile String searchFailureKey;
    private volatile long searchGeneration;

    public static final class JunkListEntry {
        private final String itemId;
        private final ItemStack iconStack;
        private final String displayName;
        private final int inventoryCount;
        private final JunkItemWhitelist.JunkRuleState state;

        public JunkListEntry(
            String itemId,
            ItemStack iconStack,
            String displayName,
            int inventoryCount,
            JunkItemWhitelist.JunkRuleState state
        ) {
            this.itemId = itemId;
            this.iconStack = iconStack;
            this.displayName = displayName;
            this.inventoryCount = inventoryCount;
            this.state = state;
        }

        public String itemId() { return itemId; }
        public ItemStack iconStack() { return iconStack; }
        public String displayName() { return displayName; }
        public int inventoryCount() { return inventoryCount; }
        public JunkItemWhitelist.JunkRuleState state() { return state; }
    }

    public LoomOfFateGuiController(
        ConfigManager configManager,
        ShadowRngManager rngManager,
        AsyncEnchantSearcher searcher,
        AutoSolveController autoSolve,
        AutoDropExecutor autoDrop,
        TargetHighlightState highlightState
    ) {
        this.configManager = configManager;
        this.rngManager = rngManager;
        this.searcher = searcher;
        this.autoSolve = autoSolve;
        this.autoDrop = autoDrop;
        this.highlightState = highlightState;
    }

    public void onScreenInit(GuiEnchantment screen, int leftPos, int topPos, int imageWidth, int imageHeight) {
        this.lastLeftPos = leftPos;
        this.lastTopPos = topPos;
        this.lastImageWidth = imageWidth;
        this.lastImageHeight = imageHeight;
        Minecraft mc = safeMc();
        this.cachedTablePos = (mc != null && mc.world != null && mc.player != null)
            ? ForgeEnchantmentAdapter.locateNearbyEnchantingTable(mc)
            : null;
        this.hasCachedObservation = false;
        this.liftAttemptedForObservation = false;
        this.lastBookshelfCount = -1;
        this.syncedMismatchTicks = 0;
        this.junkEditorOpen = false;
        onScreenTick(screen);
    }

    public LoomOfFateSidebarWidget createSidebarWidget(
        GuiEnchantment screen,
        int leftPos,
        int topPos,
        int imageWidth,
        int imageHeight
    ) {
        this.lastLeftPos = leftPos;
        this.lastTopPos = topPos;
        this.lastImageWidth = imageWidth;
        this.lastImageHeight = imageHeight;
        LoomOfFateSidebarWidget widget = new LoomOfFateSidebarWidget(this, screen, leftPos, topPos, imageWidth, imageHeight);
        this.activeSidebar = widget;
        return widget;
    }

    public void onScreenTick(GuiEnchantment screen) {
        Minecraft mc = safeMc();
        if (screen == null || mc == null || mc.world == null || mc.player == null) {
            clearTableCache();
            return;
        }
        if (!(screen.inventorySlots instanceof ContainerEnchantment)) {
            clearTableCache();
            return;
        }
        final ContainerEnchantment container = (ContainerEnchantment) screen.inventorySlots;

        BlockPos tablePos = this.cachedTablePos;
        if (tablePos == null) {
            tablePos = ForgeEnchantmentAdapter.locateNearbyEnchantingTable(mc);
            this.cachedTablePos = tablePos;
        }
        int prevBookshelves = this.cachedBookshelfCount;
        final int bookshelves = tablePos != null
            ? ForgeEnchantmentAdapter.countValidBookshelves(mc.world, tablePos)
            : 0;
        this.cachedBookshelfCount = bookshelves;

        final EnchantmentRegistrySnapshot registry = ForgeEnchantmentAdapter.captureRegistry(mc.world);
        this.cachedRegistry = registry;

        ItemStack stack = container.tableInventory.getStackInSlot(0);
        boolean hasValidCost = container.enchantLevels[0] > 0
            || container.enchantLevels[1] > 0
            || container.enchantLevels[2] > 0;
        if (stack.isEmpty() || (!stack.isItemEnchantable() && !hasValidCost)) {
            boolean hadItem = this.cachedItemSnapshot != null;
            this.cachedItemSnapshot = null;
            this.legalEnchantments = Collections.emptyList();
            this.anvilOnlyEnchantments = Collections.emptyList();
            this.currentSimulation = null;
            this.hasCachedObservation = false;
            this.syncedMismatchTicks = 0;
            this.lastItemId = "";
            if (hadItem) {
                refreshFilterDiagnostic();
            }
            return;
        }

        final EnchantableItemSnapshot itemSnapshot = ForgeEnchantmentAdapter.captureItem(stack, mc.world);
        if (!itemSnapshot.itemId().equals(this.lastItemId)) {
            this.lastItemId = itemSnapshot.itemId();
            this.cachedItemSnapshot = itemSnapshot;
            this.legalEnchantments = ForgeEnchantmentAdapter.getLegalEnchantmentsForItem(itemSnapshot, registry);
            this.anvilOnlyEnchantments = ForgeEnchantmentAdapter.getAnvilOnlyEnchantmentNames(stack, mc.world);
            pruneFilterForCurrentItem();
            this.latestSearchPlan = null;
            this.searchCompletedWithoutMatch = false;
            this.searchFailureKey = null;
            this.hasCachedObservation = false;
            this.liftAttemptedForObservation = false;
            this.lastBookshelfCount = -1;
            this.syncedMismatchTicks = 0;
            refreshFilterDiagnostic();
            if (this.activeSidebar != null) {
                this.activeSidebar.resetScroll();
            }
        } else {
            this.cachedItemSnapshot = itemSnapshot;
            if (this.legalEnchantments.isEmpty()) {
                this.legalEnchantments = ForgeEnchantmentAdapter.getLegalEnchantmentsForItem(itemSnapshot, registry);
            }
            if (bookshelves != prevBookshelves) {
                refreshFilterDiagnostic();
            }
        }

        if (!hasValidCost) {
            this.currentSimulation = null;
            this.hasCachedObservation = false;
            this.liftAttemptedForObservation = false;
            this.lastBookshelfCount = -1;
            this.syncedMismatchTicks = 0;
            return;
        }

        // In 1.12.2 SPacketWindowProperty(id=3) sends (short)(xpSeed & -16).
        short maskedShortSeed = (short) container.xpSeed;
        boolean observationChanged = !this.hasCachedObservation
            || bookshelves != this.lastBookshelfCount
            || maskedShortSeed != this.lastMaskedShortSeed
            || !Arrays.equals(container.enchantLevels, this.lastCosts)
            || !Arrays.equals(container.enchantClue, this.lastClues)
            || !Arrays.equals(container.worldClue, this.lastClueLevels);

        if (observationChanged) {
            this.lastBookshelfCount = bookshelves;
            this.lastMaskedShortSeed = maskedShortSeed;
            System.arraycopy(container.enchantLevels, 0, this.lastCosts, 0, 3);
            System.arraycopy(container.enchantClue, 0, this.lastClues, 0, 3);
            System.arraycopy(container.worldClue, 0, this.lastClueLevels, 0, 3);
            this.hasCachedObservation = true;
            this.liftAttemptedForObservation = false;
            this.syncedMismatchTicks = 0;
        }

        boolean cluesReady = hasConsistentClues(container);
        Integer knownXpSeed = rngManager.getKnownCurrentXpSeed();
        boolean matchedKnown = false;

        if (knownXpSeed != null) {
            boolean shortMatches = rngManager.shortXpSeedMatches(knownXpSeed.intValue(), maskedShortSeed);
            TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(
                knownXpSeed.intValue(), bookshelves, itemSnapshot, registry
            );
            if (shortMatches && matchesObservedTable(sim, container)) {
                this.currentSimulation = sim;
                this.syncedMismatchTicks = 0;
                this.liftAttemptedForObservation = true;
                matchedKnown = true;
            } else if (rngManager.getStatus() == RngStatus.SYNCED && cluesReady) {
                this.syncedMismatchTicks++;
                if (this.syncedMismatchTicks >= MISMATCH_DEBOUNCE_TICKS) {
                    rngManager.markDesynced("loomoffate.status.detail.xpseed_mismatch");
                    this.syncedMismatchTicks = 0;
                }
            }
        }

        if (!matchedKnown && cluesReady && !this.liftAttemptedForObservation) {
            this.liftAttemptedForObservation = true;
            final int cost0 = container.enchantLevels[0];
            final int cost1 = container.enchantLevels[1];
            final int cost2 = container.enchantLevels[2];
            List<Integer> candidates = XpSeedSolver.liftMaskedLow4XpSeed(
                maskedShortSeed,
                container.enchantLevels,
                new IntPredicate() {
                    @Override
                    public boolean test(int cand) {
                        int[] fastCosts = VanillaEnchantSimulator.simulateCostsOnly(cand, bookshelves, itemSnapshot);
                        if (fastCosts[0] != cost0 || fastCosts[1] != cost1 || fastCosts[2] != cost2) {
                            return false;
                        }
                        TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(cand, bookshelves, itemSnapshot, registry);
                        return matchesObservedTable(sim, container);
                    }
                }
            );
            if (candidates.size() == 1) {
                int resolved = candidates.get(0).intValue();
                this.currentSimulation = VanillaEnchantSimulator.simulateTable(resolved, bookshelves, itemSnapshot, registry);
                if (rngManager.getStatus() != RngStatus.SYNCED || knownXpSeed == null || knownXpSeed.intValue() != resolved) {
                    rngManager.setKnownCurrentXpSeed(Integer.valueOf(resolved));
                }
            } else {
                this.currentSimulation = null;
            }
        }
    }

    public List<String> augmentSlotTooltipLines(GuiEnchantment screen, int slotIndex, List<String> vanillaLines) {
        Minecraft mc = safeMc();
        if (screen == null || mc == null) {
            return vanillaLines;
        }
        boolean hasSyncedSeed = rngManager.getStatus() == RngStatus.SYNCED;
        boolean showFull = configManager.get().showFullTooltipOnCurrent || hasSyncedSeed;
        TableSimulationResult simToUse = showFull ? this.currentSimulation : null;

        int targetSlot = getHighlightedSlot();
        boolean isTargetSlot = targetSlot >= 0 && targetSlot == slotIndex;

        return TooltipAugmenter.augmentLines(
            mc,
            slotIndex,
            vanillaLines,
            simToUse,
            hasSyncedSeed,
            configManager.get().showFullTooltipOnCurrent,
            isTargetSlot
        );
    }

    public void renderSlotHighlight(GuiEnchantment screen) {
        if (screen == null) {
            return;
        }
        int targetSlot = getHighlightedSlot();
        if (targetSlot < 0 || targetSlot > 2) {
            return;
        }
        SearchPlan active = highlightState.getActivePlan();
        boolean isCurrentHit = active != null && active.kind() == SearchPlan.PlanKind.CURRENT_TABLE;
        // Drawn inside GuiContainerEvent.DrawForeground where origin is already (guiLeft, guiTop).
        SlotHighlightRenderer.render(0, 0, targetSlot, isCurrentHit);
    }

    public boolean isPointInsideSidebar(double mouseX, double mouseY) {
        return activeSidebar != null && activeSidebar.containsPoint((int) mouseX, (int) mouseY);
    }

    public RngStatus getRngStatus() {
        return rngManager.getStatus();
    }

    public String getStatusDetailKey() {
        String key = rngManager.getStatusDetailKey();
        return (key == null || key.isEmpty()) ? "loomoffate.status.detail.none" : key;
    }

    public int getSafeJunkCount() {
        Minecraft mc = safeMc();
        if (mc == null || mc.player == null) {
            return 0;
        }
        return JunkItemWhitelist.countAvailableInventoryJunk(mc.player.inventory, configManager.get());
    }

    public boolean isJunkEditorOpen() {
        return junkEditorOpen;
    }

    public void setJunkEditorOpen(boolean open) {
        this.junkEditorOpen = open;
    }

    public void toggleJunkEditor() {
        this.junkEditorOpen = !this.junkEditorOpen;
    }

    public boolean hasCustomJunkRules() {
        LoomOfFateConfig cfg = configManager.get();
        return (cfg.extraJunkItemIds != null && !cfg.extraJunkItemIds.isEmpty())
            || (cfg.protectedItemIds != null && !cfg.protectedItemIds.isEmpty());
    }

    public int getCustomExtraJunkCount() {
        LoomOfFateConfig cfg = configManager.get();
        return cfg.extraJunkItemIds == null ? 0 : cfg.extraJunkItemIds.size();
    }

    public int getProtectedJunkCount() {
        LoomOfFateConfig cfg = configManager.get();
        return cfg.protectedItemIds == null ? 0 : cfg.protectedItemIds.size();
    }

    public boolean toggleJunkItemAllowed(String itemId) {
        LoomOfFateConfig cfg = configManager.get();
        boolean allowed = JunkItemWhitelist.toggleItemAllowed(itemId, cfg);
        configManager.save();
        return allowed;
    }

    public void resetJunkWhitelistDefaults() {
        JunkItemWhitelist.resetCustomRules(configManager.get());
        configManager.save();
    }

    public List<JunkListEntry> buildJunkEditorEntries() {
        LoomOfFateConfig cfg = configManager.get();
        Map<String, Integer> invCounts = new LinkedHashMap<String, Integer>();
        Minecraft mc = safeMc();
        if (mc != null && mc.player != null) {
            InventoryPlayer inv = mc.player.inventory;
            for (int slot = 0; slot < JunkItemWhitelist.MAIN_INVENTORY_SIZE; slot++) {
                ItemStack stack = inv.getStackInSlot(slot);
                if (stack.isEmpty() || JunkItemWhitelist.hasProtectedMetadata(stack)) {
                    continue;
                }
                ResourceLocation key = Item.REGISTRY.getNameForObject(stack.getItem());
                String itemId = key != null ? key.toString() : "";
                if (!itemId.isEmpty()) {
                    Integer prev = invCounts.get(itemId);
                    invCounts.put(itemId, Integer.valueOf((prev == null ? 0 : prev.intValue()) + stack.getCount()));
                }
            }
        }

        Set<String> orderedIds = new LinkedHashSet<String>();
        orderedIds.addAll(invCounts.keySet());
        if (cfg.extraJunkItemIds != null) {
            orderedIds.addAll(cfg.extraJunkItemIds);
        }
        if (cfg.protectedItemIds != null) {
            orderedIds.addAll(cfg.protectedItemIds);
        }
        orderedIds.addAll(JunkItemWhitelist.getOrderedDefaultJunkItemIds());

        List<JunkListEntry> entries = new ArrayList<JunkListEntry>(orderedIds.size());
        for (String itemId : orderedIds) {
            String normalized = LoomOfFateConfig.normalizeItemId(itemId);
            if (normalized.isEmpty()) {
                continue;
            }
            Item item = Item.REGISTRY.getObject(new ResourceLocation(normalized));
            ItemStack iconStack = item != null ? new ItemStack(item) : ItemStack.EMPTY;
            String displayName = !iconStack.isEmpty() ? iconStack.getDisplayName() : normalized;
            Integer countObj = invCounts.get(normalized);
            int count = countObj == null ? 0 : countObj.intValue();
            JunkItemWhitelist.JunkRuleState state = JunkItemWhitelist.getRuleState(normalized, cfg);
            entries.add(new JunkListEntry(normalized, iconStack, displayName, count, state));
        }
        return entries;
    }

    public List<EnchantmentDef> getLegalEnchantments() {
        return legalEnchantments;
    }

    public List<String> getAnvilOnlyEnchantments() {
        return anvilOnlyEnchantments;
    }

    public int getFilterRevision() {
        return filterRevision;
    }

    public int getCachedBookshelfCount() {
        return cachedBookshelfCount;
    }

    public VanillaEnchantSimulator.FilterDiagnostic getCurrentDiagnostic() {
        return currentDiagnostic;
    }

    public boolean isCurrentFilterImpossible() {
        return currentDiagnostic != null && !currentDiagnostic.isFeasible();
    }

    public boolean isEnchantmentInConflict(String enchantId) {
        return enchantId != null
            && currentDiagnostic != null
            && !currentDiagnostic.isFeasible()
            && currentDiagnostic.involvesEnchantment(enchantId);
    }

    public VanillaEnchantSimulator.FilterDiagnostic previewCandidateDiagnostic(String enchantId, int candidateMinLevel) {
        if (enchantId == null || cachedItemSnapshot == null || cachedRegistry == null) {
            return null;
        }
        return VanillaEnchantSimulator.previewRequirementCompatibility(
            cachedBookshelfCount,
            cachedItemSnapshot,
            cachedRegistry,
            buildCurrentFilter(),
            enchantId,
            Math.max(1, candidateMinLevel)
        );
    }

    public String getEnchantmentDisplayNameById(String enchantId) {
        if (enchantId == null) {
            return "";
        }
        if (cachedRegistry != null) {
            EnchantmentDef def = cachedRegistry.byId().get(enchantId);
            if (def != null) {
                return getEnchantmentDisplayName(def);
            }
        }
        return enchantId;
    }

    public String buildDiagnosticSummary(VanillaEnchantSimulator.FilterDiagnostic diag) {
        if (diag == null || diag.isFeasible()) {
            return "";
        }
        List<String> ids = diag.conflictEnchantIds();
        String first = (ids != null && !ids.isEmpty()) ? getEnchantmentDisplayNameById(ids.get(0)) : "?";
        String second = (ids != null && ids.size() > 1) ? getEnchantmentDisplayNameById(ids.get(1)) : "?";

        switch (diag.status()) {
            case IMPOSSIBLE_EXCLUSIVE:
                return safeFormat("loomoffate.diag.exclusive_short", first, second);
            case IMPOSSIBLE_LEVEL_RANGE:
                if (ids != null && ids.size() > 1 && diag.secondMaxPower() > 0) {
                    return safeFormat("loomoffate.diag.range_short", first, second);
                }
                return safeFormat("loomoffate.diag.power_cap_short", first);
            case IMPOSSIBLE_BOOKSHELVES:
                return safeFormat("loomoffate.diag.bookshelf_short", first);
            default:
                return "";
        }
    }

    public List<String> buildDiagnosticTooltip(VanillaEnchantSimulator.FilterDiagnostic diag) {
        if (diag == null || diag.isFeasible()) {
            return Collections.emptyList();
        }
        List<String> ids = diag.conflictEnchantIds();
        String first = (ids != null && !ids.isEmpty()) ? getEnchantmentDisplayNameById(ids.get(0)) : "?";
        String second = (ids != null && ids.size() > 1) ? getEnchantmentDisplayNameById(ids.get(1)) : "?";
        List<String> tip = new ArrayList<String>();

        switch (diag.status()) {
            case IMPOSSIBLE_EXCLUSIVE:
                tip.add(TextFormatting.RED + "" + TextFormatting.BOLD + safeFormat("loomoffate.diag.exclusive_short", first, second));
                tip.add(TextFormatting.GRAY + safeFormat("loomoffate.diag.exclusive_detail", first, second));
                tip.add(TextFormatting.YELLOW + safeFormat("loomoffate.diag.tip_exclusive"));
                break;
            case IMPOSSIBLE_LEVEL_RANGE:
                if (ids != null && ids.size() > 1 && diag.secondMaxPower() > 0) {
                    tip.add(TextFormatting.RED + "" + TextFormatting.BOLD + safeFormat("loomoffate.diag.range_short", first, second));
                    tip.add(TextFormatting.GRAY + safeFormat(
                        "loomoffate.diag.range_detail",
                        first, Integer.valueOf(diag.firstMinPower()), Integer.valueOf(diag.firstMaxPower()),
                        second, Integer.valueOf(diag.secondMinPower()), Integer.valueOf(diag.secondMaxPower())
                    ));
                    tip.add(TextFormatting.YELLOW + safeFormat("loomoffate.diag.tip_range"));
                } else {
                    tip.add(TextFormatting.RED + "" + TextFormatting.BOLD + safeFormat("loomoffate.diag.power_cap_short", first));
                    tip.add(TextFormatting.GRAY + safeFormat(
                        "loomoffate.diag.power_cap_detail",
                        first, Integer.valueOf(diag.firstMinPower()), Integer.valueOf(diag.firstMaxPower()),
                        Integer.valueOf(diag.maxReachableLevel())
                    ));
                    tip.add(TextFormatting.YELLOW + safeFormat("loomoffate.diag.tip_power_cap"));
                }
                break;
            case IMPOSSIBLE_BOOKSHELVES:
                tip.add(TextFormatting.GOLD + "" + TextFormatting.BOLD + safeFormat("loomoffate.diag.bookshelf_short", first));
                tip.add(TextFormatting.GRAY + safeFormat(
                    "loomoffate.diag.bookshelf_detail",
                    first, Integer.valueOf(diag.requiredMinPower()), Integer.valueOf(diag.maxReachableLevel())
                ));
                tip.add(TextFormatting.YELLOW + safeFormat("loomoffate.diag.tip_bookshelf"));
                break;
            default:
                break;
        }
        return tip;
    }

    void setContextForTesting(int bookshelfCount, EnchantableItemSnapshot item, EnchantmentRegistrySnapshot registry) {
        this.cachedBookshelfCount = bookshelfCount;
        this.cachedItemSnapshot = item;
        this.cachedRegistry = registry;
        this.legalEnchantments = (item != null && registry != null)
            ? ForgeEnchantmentAdapter.getLegalEnchantmentsForItem(item, registry)
            : Collections.<EnchantmentDef>emptyList();
        refreshFilterDiagnostic();
    }

    public boolean hasEnchantableItem() {
        return cachedItemSnapshot != null;
    }

    public String getEnchantmentDisplayName(EnchantmentDef def) {
        if (def == null) {
            return "";
        }
        if (safeMc() != null) {
            Enchantment ench = Enchantment.getEnchantmentByID(def.registryId());
            if (ench != null) {
                return safeFormat(ench.getName());
            }
            return safeFormat(def.descriptionKey());
        }
        return def.descriptionKey();
    }

    public int getRequiredLevel(String enchantId) {
        Integer v = requiredMinLevels.get(enchantId);
        return v == null ? 0 : v.intValue();
    }

    public boolean isExcluded(String enchantId) {
        return excludedIds.contains(enchantId);
    }

    public boolean isFilterEmpty() {
        return requiredMinLevels.isEmpty() && excludedIds.isEmpty();
    }

    public boolean isSlotAllowed(int slot) {
        return (allowedSlotMask & (1 << slot)) != 0;
    }

    public boolean isPadComboEnabled() {
        return configManager.get().enablePadEnchantCombo;
    }

    public int getMaxDrops() {
        return configManager.get().defaultMaxDrops;
    }

    public boolean isSidebarExpanded() {
        return configManager.get().sidebarExpanded;
    }

    public SearchProgress getSearchProgress() {
        return searcher.getProgress();
    }

    public boolean isSearching() {
        return searcher.getProgress().running();
    }

    public SearchPlan getLatestSearchPlan() {
        return latestSearchPlan;
    }

    public SearchPlan getActiveHighlightPlan() {
        return highlightState.getActivePlan();
    }

    public SearchPlan getActionablePlan() {
        return this.latestSearchPlan != null ? this.latestSearchPlan : highlightState.getActivePlan();
    }

    public int getActiveRemainingPrePads() {
        return highlightState.getRemainingPrePads();
    }

    public int getActiveRemainingDrops() {
        return highlightState.getRemainingDrops();
    }

    public boolean isActiveNeedsFinalRefresh() {
        return highlightState.isNeedsFinalRefresh();
    }

    public boolean isSearchCompletedWithoutMatch() {
        return searchCompletedWithoutMatch;
    }

    public String getSearchFailureKey() {
        return searchFailureKey;
    }

    public ActionStatusSnapshot getSolveStatus() {
        return autoSolve.getStatus();
    }

    public ActionStatusSnapshot getDropStatus() {
        return autoDrop.getStatus();
    }

    public boolean isSolveRunning() {
        return autoSolve.isRunning();
    }

    public boolean isDropRunning() {
        return autoDrop.isRunning();
    }

    public boolean canSearch() {
        return rngManager.getStatus() == RngStatus.SYNCED
            && rngManager.getInternalState().isPresent()
            && cachedItemSnapshot != null
            && cachedRegistry != null
            && !isFilterEmpty()
            && !isCurrentFilterImpossible()
            && !isSolveRunning()
            && !isDropRunning();
    }

    public boolean canStartAutoDrop() {
        if (rngManager.getStatus() != RngStatus.SYNCED || isSolveRunning() || isSearching()) {
            return false;
        }
        SearchPlan active = highlightState.getActivePlan();
        SearchPlan actionable = getActionablePlan();
        if (actionable == null) {
            return false;
        }
        if (active != null && active.equals(actionable)) {
            return highlightState.getRemainingDrops() > 0;
        }
        return actionable.dropsRequired() > 0;
    }

    public int getActionableRemainingDrops() {
        SearchPlan active = highlightState.getActivePlan();
        SearchPlan actionable = getActionablePlan();
        if (active != null && active.equals(actionable)) {
            return highlightState.getRemainingDrops();
        }
        return actionable != null ? actionable.dropsRequired() : 0;
    }

    public boolean isResumingPartialDrops() {
        SearchPlan active = highlightState.getActivePlan();
        if (active == null || highlightState.getRemainingPrePads() != 0) {
            return false;
        }
        int remaining = highlightState.getRemainingDrops();
        return remaining > 0 && remaining < active.dropsRequired();
    }

    static boolean isMultiBatchExpected(int safeJunkCount, int remainingDrops) {
        return remainingDrops > 0 && safeJunkCount > 0 && safeJunkCount < remainingDrops;
    }

    public boolean isMultiBatchDropExpected() {
        return isMultiBatchExpected(getSafeJunkCount(), getActionableRemainingDrops());
    }

    public int getHighlightedSlot() {
        Integer xpSeed = currentSimulation != null
            ? Integer.valueOf(currentSimulation.xpSeed())
            : rngManager.getKnownCurrentXpSeed();
        if (xpSeed == null) {
            return -1;
        }
        return highlightState.getHighlightedSlotOrNegativeOne(xpSeed.intValue());
    }

    public String formatSimulatedEnchantment(SimulatedEnchantment sim) {
        return TooltipAugmenter.resolveFullEnchantmentName(sim);
    }

    public void toggleSidebarExpanded() {
        LoomOfFateConfig cfg = configManager.get();
        cfg.sidebarExpanded = !cfg.sidebarExpanded;
        configManager.save();
    }

    public void cycleRequiredLevel(String enchantId, int maxLevel, int delta) {
        if (enchantId == null) {
            return;
        }
        int safeMax = Math.max(1, maxLevel);
        int cur = getRequiredLevel(enchantId);
        int next = cur + delta;
        if (next > safeMax) {
            next = 0;
        } else if (next < 0) {
            next = safeMax;
        }
        if (next == 0) {
            requiredMinLevels.remove(enchantId);
        } else {
            excludedIds.remove(enchantId);
            requiredMinLevels.put(enchantId, Integer.valueOf(next));
        }
        invalidateSearchResult();
    }

    public void toggleExcluded(String enchantId) {
        if (enchantId == null) {
            return;
        }
        if (excludedIds.contains(enchantId)) {
            excludedIds.remove(enchantId);
        } else {
            requiredMinLevels.remove(enchantId);
            excludedIds.add(enchantId);
        }
        invalidateSearchResult();
    }

    public void clearFilter() {
        requiredMinLevels.clear();
        excludedIds.clear();
        allowedSlotMask = 0b111;
        invalidateSearchResult();
    }

    public void toggleSlotAllowed(int slot) {
        if (slot < 0 || slot > 2) {
            return;
        }
        int bit = 1 << slot;
        int next = allowedSlotMask ^ bit;
        if (next != 0) {
            allowedSlotMask = next;
            invalidateSearchResult();
        }
    }

    public void togglePadCombo() {
        LoomOfFateConfig cfg = configManager.get();
        cfg.enablePadEnchantCombo = !cfg.enablePadEnchantCombo;
        configManager.save();
        invalidateSearchResult();
    }

    public void cycleMaxDrops() {
        LoomOfFateConfig cfg = configManager.get();
        int cur = cfg.defaultMaxDrops;
        int next = MAX_DROP_PRESETS[0];
        for (int i = 0; i < MAX_DROP_PRESETS.length; i++) {
            if (cur < MAX_DROP_PRESETS[i]) {
                next = MAX_DROP_PRESETS[i];
                break;
            }
        }
        cfg.defaultMaxDrops = next;
        configManager.save();
    }

    public void triggerSolveOrCancel() {
        Minecraft mc = safeMc();
        if (mc == null) {
            return;
        }
        if (autoSolve.isRunning()) {
            autoSolve.cancel(mc, "loomoffate.action.abort.user_cancel");
            return;
        }
        searcher.cancelCurrent();
        autoDrop.cancel(mc, "loomoffate.action.abort.user_cancel");
        autoSolve.startAutoSolve(mc);
    }

    public void triggerSearchOrCancel() {
        if (isSearching()) {
            searcher.cancelCurrent();
            return;
        }
        if (!canSearch()) {
            return;
        }
        OptionalLong stateOpt = rngManager.getInternalState();
        if (!stateOpt.isPresent()) {
            return;
        }

        LoomOfFateConfig cfg = configManager.get();
        SearchFilter filter = buildCurrentFilter();
        SearchMode mode = cfg.enablePadEnchantCombo ? SearchMode.DROP_AND_PAD_COMBO : SearchMode.DROP_ONLY;
        Integer curXp = currentSimulation != null
            ? Integer.valueOf(currentSimulation.xpSeed())
            : rngManager.getKnownCurrentXpSeed();

        SearchRequest request = new SearchRequest(
            stateOpt.getAsLong(),
            curXp,
            cachedBookshelfCount,
            cachedItemSnapshot,
            cachedRegistry,
            filter,
            mode,
            cfg.defaultMaxDrops,
            cfg.padEnchantPenaltyDrops
        );

        this.latestSearchPlan = null;
        this.searchCompletedWithoutMatch = false;
        this.searchFailureKey = null;
        highlightState.clear();

        VanillaEnchantSimulator.FilterDiagnostic diag = VanillaEnchantSimulator.diagnoseFilterDetailed(
            cachedBookshelfCount,
            cachedItemSnapshot,
            cachedRegistry,
            filter
        );
        this.currentDiagnostic = diag;
        if (!diag.isFeasible()) {
            this.searchCompletedWithoutMatch = true;
            switch (diag.status()) {
                case IMPOSSIBLE_EXCLUSIVE:
                    this.searchFailureKey = "loomoffate.plan.impossible_exclusive";
                    break;
                case IMPOSSIBLE_LEVEL_RANGE:
                    this.searchFailureKey = "loomoffate.plan.impossible_level_range";
                    break;
                case IMPOSSIBLE_BOOKSHELVES:
                    this.searchFailureKey = "loomoffate.plan.impossible_bookshelves";
                    break;
                default:
                    this.searchFailureKey = "loomoffate.plan.not_found";
                    break;
            }
            return;
        }

        final long gen = ++this.searchGeneration;

        searcher.startSearch(request, new Consumer<SearchProgress>() {
            @Override
            public void accept(SearchProgress progress) {
            }
        }).thenAccept(new Consumer<java.util.Optional<SearchPlan>>() {
            @Override
            public void accept(java.util.Optional<SearchPlan> planOpt) {
                if (gen != LoomOfFateGuiController.this.searchGeneration) {
                    return;
                }
                if (planOpt.isPresent()) {
                    SearchPlan plan = planOpt.get();
                    LoomOfFateGuiController.this.latestSearchPlan = plan;
                    LoomOfFateGuiController.this.searchCompletedWithoutMatch = false;
                    LoomOfFateGuiController.this.searchFailureKey = null;
                    highlightState.setActivePlan(plan);
                } else if (!searcher.getProgress().cancelled()) {
                    LoomOfFateGuiController.this.latestSearchPlan = null;
                    LoomOfFateGuiController.this.searchCompletedWithoutMatch = true;
                    LoomOfFateGuiController.this.searchFailureKey = "loomoffate.plan.not_found";
                    highlightState.clear();
                }
            }
        });
    }

    public void triggerAutoDropOrCancel() {
        Minecraft mc = safeMc();
        if (mc == null) {
            return;
        }
        if (autoDrop.isRunning()) {
            autoDrop.cancel(mc, "loomoffate.action.abort.user_cancel");
            return;
        }
        SearchPlan plan = getActionablePlan();
        if (plan != null && canStartAutoDrop()) {
            autoDrop.startDropPlan(mc, plan);
        }
    }

    private SearchFilter buildCurrentFilter() {
        return new SearchFilter(
            Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(requiredMinLevels)),
            Collections.unmodifiableSet(new HashSet<String>(excludedIds)),
            allowedSlotMask
        );
    }

    private void refreshFilterDiagnostic() {
        this.filterRevision++;
        if (isFilterEmpty() || cachedItemSnapshot == null || cachedRegistry == null) {
            this.currentDiagnostic = null;
            return;
        }
        this.currentDiagnostic = VanillaEnchantSimulator.diagnoseFilterDetailed(
            cachedBookshelfCount,
            cachedItemSnapshot,
            cachedRegistry,
            buildCurrentFilter()
        );
    }

    private void invalidateSearchResult() {
        searcher.cancelCurrent();
        this.searchGeneration++;
        this.latestSearchPlan = null;
        this.searchCompletedWithoutMatch = false;
        this.searchFailureKey = null;
        if (!autoDrop.isRunning()) {
            highlightState.clear();
        }
        refreshFilterDiagnostic();
    }

    private void pruneFilterForCurrentItem() {
        Set<String> legalIds = new HashSet<String>();
        for (int i = 0; i < legalEnchantments.size(); i++) {
            legalIds.add(legalEnchantments.get(i).id());
        }
        requiredMinLevels.keySet().retainAll(legalIds);
        excludedIds.retainAll(legalIds);
    }

    private void clearTableCache() {
        this.cachedTablePos = null;
        this.cachedItemSnapshot = null;
        this.legalEnchantments = Collections.emptyList();
        this.anvilOnlyEnchantments = Collections.emptyList();
        this.currentSimulation = null;
        this.currentDiagnostic = null;
        this.filterRevision++;
        this.hasCachedObservation = false;
        this.liftAttemptedForObservation = false;
        this.lastBookshelfCount = -1;
        this.syncedMismatchTicks = 0;
        this.lastItemId = "";
    }

    private static boolean hasConsistentClues(ContainerEnchantment container) {
        for (int i = 0; i < 3; i++) {
            if (container.enchantLevels[i] > 0 && (container.enchantClue[i] < 0 || container.worldClue[i] < 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesObservedTable(TableSimulationResult sim, ContainerEnchantment container) {
        if (sim == null || sim.slots() == null || sim.slots().length < 3) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            EnchantmentSlotResult slot = sim.slots()[i];
            if (slot.levelCost() != container.enchantLevels[i]) {
                return false;
            }
            if (container.enchantLevels[i] <= 0) {
                continue;
            }
            SimulatedEnchantment clue = slot.clue();
            if (clue == null) {
                if (container.enchantClue[i] != -1 || container.worldClue[i] != -1) {
                    return false;
                }
            } else {
                if (clue.enchantment().registryId() != container.enchantClue[i]
                    || clue.level() != container.worldClue[i]) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Minecraft safeMc() {
        try {
            return Minecraft.getMinecraft();
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String safeFormat(String key, Object... args) {
        try {
            return I18n.format(key, args);
        } catch (Throwable ignored) {
            return key;
        }
    }
}
