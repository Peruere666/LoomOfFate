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
import com.loomoffate.enchant.McEnchantmentAdapter;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * 桥接 {@link EnchantmentScreen} 与核心服务（RNG 影子状态、模拟器、异步搜索、自动求解、自动丢物与目标高亮）。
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

    // 当前附魔台屏幕与侧边栏实例
    private LoomOfFateSidebarWidget activeSidebar;
    private int lastLeftPos;
    private int lastTopPos;
    private int lastImageWidth;
    private int lastImageHeight;

    // 当前物品与附魔台模拟缓存
    private Optional<BlockPos> cachedTablePos = Optional.empty();
    private EnchantmentRegistrySnapshot cachedRegistry;
    private EnchantableItemSnapshot cachedItemSnapshot;
    private String lastItemId = "";
    private List<EnchantmentDef> legalEnchantments = List.of();
    private List<Component> anvilOnlyEnchantments = List.of();
    private int cachedBookshelfCount;
    private int lastBookshelfCount = -1;
    private TableSimulationResult currentSimulation;
    private int[] lastCosts = new int[3];
    private int[] lastClues = {-1, -1, -1};
    private int[] lastClueLevels = {-1, -1, -1};
    private short lastRawShortSeed;
    private boolean hasCachedObservation;
    private boolean liftAttemptedForObservation;
    private int syncedMismatchTicks;

    // 可视化筛选状态（跨重开附魔台保留）
    private final Map<String, Integer> requiredMinLevels = new LinkedHashMap<>();
    private final Set<String> excludedIds = new HashSet<>();
    private int allowedSlotMask = 0b111;
    private VanillaEnchantSimulator.FilterDiagnostic currentDiagnostic;
    private int filterRevision;

    // 侧边栏内嵌安全杂物管理面板开关
    private boolean junkEditorOpen;

    // 搜索结果状态
    private volatile SearchPlan latestSearchPlan;
    private volatile boolean searchCompletedWithoutMatch;
    private volatile String searchFailureKey;
    private volatile long searchGeneration;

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

    public void onScreenInit(EnchantmentScreen screen, int leftPos, int topPos, int imageWidth, int imageHeight) {
        this.lastLeftPos = leftPos;
        this.lastTopPos = topPos;
        this.lastImageWidth = imageWidth;
        this.lastImageHeight = imageHeight;
        Minecraft mc = Minecraft.getInstance();
        this.cachedTablePos = (mc != null && mc.level != null && mc.player != null)
            ? McEnchantmentAdapter.locateNearbyEnchantingTable(mc)
            : Optional.empty();
        this.hasCachedObservation = false;
        this.liftAttemptedForObservation = false;
        this.lastBookshelfCount = -1;
        this.syncedMismatchTicks = 0;
        this.junkEditorOpen = false;
        onScreenTick(screen);
    }

    public LoomOfFateSidebarWidget createSidebarWidget(
        EnchantmentScreen screen,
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

    public void onScreenTick(EnchantmentScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (screen == null || mc == null || mc.level == null || mc.player == null) {
            clearTableCache();
            return;
        }

        EnchantmentMenu menu = screen.getMenu();
        if (menu == null) {
            clearTableCache();
            return;
        }

        // 1. 优先复用打开界面时锁定的附魔台坐标（避免实体遮挡准星导致漂移到邻近附魔台）
        Optional<BlockPos> tablePosOpt = this.cachedTablePos;
        if (tablePosOpt.isEmpty()) {
            tablePosOpt = McEnchantmentAdapter.locateNearbyEnchantingTable(mc);
            this.cachedTablePos = tablePosOpt;
        }
        int prevBookshelves = this.cachedBookshelfCount;
        int bookshelves = tablePosOpt
            .map(pos -> McEnchantmentAdapter.countValidBookshelves(mc.level, pos))
            .orElse(0);
        this.cachedBookshelfCount = bookshelves;

        // 2. 捕获注册表快照
        EnchantmentRegistrySnapshot registry = McEnchantmentAdapter.captureRegistry(mc.level);
        this.cachedRegistry = registry;

        // 3. 检查槽位 0 物品
        ItemStack stack = menu.getSlot(0).getItem();
        boolean hasValidCost = menu.costs[0] > 0 || menu.costs[1] > 0 || menu.costs[2] > 0;
        if (stack.isEmpty() || (!stack.isEnchantable() && !hasValidCost)) {
            boolean hadItem = this.cachedItemSnapshot != null;
            this.cachedItemSnapshot = null;
            this.legalEnchantments = List.of();
            this.anvilOnlyEnchantments = List.of();
            this.currentSimulation = null;
            this.hasCachedObservation = false;
            this.syncedMismatchTicks = 0;
            this.lastItemId = "";
            if (hadItem) {
                refreshFilterDiagnostic();
            }
            return;
        }

        EnchantableItemSnapshot itemSnapshot = McEnchantmentAdapter.captureItem(stack, mc.level);
        if (!itemSnapshot.itemId().equals(this.lastItemId)) {
            this.lastItemId = itemSnapshot.itemId();
            this.cachedItemSnapshot = itemSnapshot;
            this.legalEnchantments = McEnchantmentAdapter.getLegalEnchantmentsForItem(itemSnapshot, registry);
            this.anvilOnlyEnchantments = McEnchantmentAdapter.getAnvilOnlyEnchantmentNames(stack, mc.level);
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
                this.legalEnchantments = McEnchantmentAdapter.getLegalEnchantmentsForItem(itemSnapshot, registry);
            }
            if (bookshelves != prevBookshelves) {
                refreshFilterDiagnostic();
            }
        }

        // 若还没有任何可用槽位消耗，等待服务端 DataSlot 包
        if (!hasValidCost) {
            this.currentSimulation = null;
            this.hasCachedObservation = false;
            this.liftAttemptedForObservation = false;
            this.lastBookshelfCount = -1;
            this.syncedMismatchTicks = 0;
            return;
        }

        short rawShortSeed = (short) menu.getEnchantmentSeed();
        boolean observationChanged = !this.hasCachedObservation
            || bookshelves != this.lastBookshelfCount
            || rawShortSeed != this.lastRawShortSeed
            || !Arrays.equals(menu.costs, this.lastCosts)
            || !Arrays.equals(menu.enchantClue, this.lastClues)
            || !Arrays.equals(menu.levelClue, this.lastClueLevels);

        if (observationChanged) {
            this.lastBookshelfCount = bookshelves;
            this.lastRawShortSeed = rawShortSeed;
            System.arraycopy(menu.costs, 0, this.lastCosts, 0, 3);
            System.arraycopy(menu.enchantClue, 0, this.lastClues, 0, 3);
            System.arraycopy(menu.levelClue, 0, this.lastClueLevels, 0, 3);
            this.hasCachedObservation = true;
            this.liftAttemptedForObservation = false;
            this.syncedMismatchTicks = 0;
        }

        // 4. 校验已同步的 32-bit xpSeed 或按观测去重执行 16→32 位抬升（先 costs 粗筛再全表终筛）
        boolean cluesReady = hasConsistentClues(menu);
        Integer knownXpSeed = rngManager.getKnownCurrentXpSeed();
        boolean matchedKnown = false;

        if (knownXpSeed != null) {
            boolean shortMatches = ((short) knownXpSeed.intValue()) == rawShortSeed;
            TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(knownXpSeed, bookshelves, itemSnapshot, registry);
            if (shortMatches && matchesObservedTable(sim, menu)) {
                this.currentSimulation = sim;
                this.syncedMismatchTicks = 0;
                this.liftAttemptedForObservation = true;
                matchedKnown = true;
            } else if (rngManager.getStatus() == RngStatus.SYNCED && cluesReady) {
                // 等待数 tick 防抖，避免逐个到达的 DataSlot 分包触发误报失步
                this.syncedMismatchTicks++;
                if (this.syncedMismatchTicks >= MISMATCH_DEBOUNCE_TICKS) {
                    rngManager.markDesynced("loomoffate.status.detail.xpseed_mismatch");
                    this.syncedMismatchTicks = 0;
                }
            }
        }

        if (!matchedKnown && cluesReady && !this.liftAttemptedForObservation) {
            this.liftAttemptedForObservation = true;
            int cost0 = menu.costs[0];
            int cost1 = menu.costs[1];
            int cost2 = menu.costs[2];
            List<Integer> candidates = XpSeedSolver.liftShortXpSeed(
                rawShortSeed,
                menu.costs,
                menu.enchantClue,
                menu.levelClue,
                cand -> {
                    int[] fastCosts = VanillaEnchantSimulator.simulateCostsOnly(cand, bookshelves, itemSnapshot);
                    if (fastCosts[0] != cost0 || fastCosts[1] != cost1 || fastCosts[2] != cost2) {
                        return false;
                    }
                    TableSimulationResult sim = VanillaEnchantSimulator.simulateTable(cand, bookshelves, itemSnapshot, registry);
                    return matchesObservedTable(sim, menu);
                }
            );
            if (candidates.size() == 1) {
                int resolved = candidates.get(0);
                this.currentSimulation = VanillaEnchantSimulator.simulateTable(resolved, bookshelves, itemSnapshot, registry);
                // 仅在非 SYNCED 或已失配重解时更新 knownCurrentXpSeed
                if (rngManager.getStatus() != RngStatus.SYNCED || knownXpSeed == null || knownXpSeed != resolved) {
                    rngManager.setKnownCurrentXpSeed(resolved);
                }
            } else {
                this.currentSimulation = null;
            }
        }
    }

    public Tooltip augmentSlotTooltip(EnchantmentScreen screen, int slotIndex, Component clue, Tooltip vanillaTooltip) {
        Minecraft mc = Minecraft.getInstance();
        if (screen == null || mc == null) {
            return vanillaTooltip;
        }
        EnchantmentMenu menu = screen.getMenu();
        boolean hasSyncedSeed = rngManager.getStatus() == RngStatus.SYNCED;
        boolean showFull = configManager.get().showFullTooltipOnCurrent || hasSyncedSeed;
        TableSimulationResult simToUse = showFull ? this.currentSimulation : null;

        int targetSlot = getHighlightedSlot();
        boolean isTargetSlot = targetSlot >= 0 && targetSlot == slotIndex;

        return TooltipAugmenter.augment(
            mc,
            menu,
            slotIndex,
            clue,
            vanillaTooltip,
            simToUse,
            hasSyncedSeed,
            configManager.get().showFullTooltipOnCurrent,
            isTargetSlot
        );
    }

    public void renderSlotHighlight(EnchantmentScreen screen, GuiGraphicsExtractor graphics) {
        if (screen == null || graphics == null) {
            return;
        }
        int targetSlot = getHighlightedSlot();
        if (targetSlot < 0 || targetSlot > 2) {
            return;
        }
        SearchPlan active = highlightState.getActivePlan();
        boolean isCurrentHit = active != null && active.kind() == SearchPlan.PlanKind.CURRENT_TABLE;
        SlotHighlightRenderer.render(graphics, this.lastLeftPos, this.lastTopPos, targetSlot, isCurrentHit);
    }

    public boolean isPointInsideSidebar(double mouseX, double mouseY) {
        return activeSidebar != null && activeSidebar.containsPoint(mouseX, mouseY);
    }

    // ---------- 供侧边栏调用的状态查询 ----------

    public RngStatus getRngStatus() {
        return rngManager.getStatus();
    }

    public String getStatusDetailKey() {
        String key = rngManager.getStatusDetailKey();
        return (key == null || key.isEmpty()) ? "loomoffate.status.detail.none" : key;
    }

    public int getSafeJunkCount() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return 0;
        }
        return JunkItemWhitelist.countAvailableInventoryJunk(mc.player.getInventory(), configManager.get());
    }

    public record JunkListEntry(
        String itemId,
        ItemStack iconStack,
        Component displayName,
        int inventoryCount,
        JunkItemWhitelist.JunkRuleState state
    ) {}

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
        Map<String, Integer> invCounts = new LinkedHashMap<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            var inv = mc.player.getInventory();
            for (int slot = 0; slot < JunkItemWhitelist.MAIN_INVENTORY_SIZE; slot++) {
                ItemStack stack = inv.getItem(slot);
                if (stack.isEmpty() || JunkItemWhitelist.hasProtectedMetadata(stack)) {
                    continue;
                }
                Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
                String itemId = key != null ? key.toString() : "";
                if (!itemId.isEmpty()) {
                    invCounts.merge(itemId, stack.getCount(), Integer::sum);
                }
            }
        }

        Set<String> orderedIds = new java.util.LinkedHashSet<>();
        // 1. 当前背包里的普通物品优先展示，方便一键把刚挖的杂物加/删
        orderedIds.addAll(invCounts.keySet());
        // 2. 用户自定义与手动屏蔽项（即使当前包里没有也保留可删改）
        if (cfg.extraJunkItemIds != null) {
            orderedIds.addAll(cfg.extraJunkItemIds);
        }
        if (cfg.protectedItemIds != null) {
            orderedIds.addAll(cfg.protectedItemIds);
        }
        // 3. 其余默认 24 种杂物
        orderedIds.addAll(JunkItemWhitelist.getOrderedDefaultJunkItemIds());

        List<JunkListEntry> entries = new java.util.ArrayList<>(orderedIds.size());
        for (String itemId : orderedIds) {
            String normalized = LoomOfFateConfig.normalizeItemId(itemId);
            if (normalized.isEmpty()) {
                continue;
            }
            Identifier ident = Identifier.tryParse(normalized);
            Item item = ident != null ? BuiltInRegistries.ITEM.getValue(ident) : Items.AIR;
            ItemStack iconStack = (item != null && item != Items.AIR) ? item.getDefaultInstance() : ItemStack.EMPTY;
            Component displayName = !iconStack.isEmpty() ? iconStack.getHoverName() : Component.literal(normalized);
            int count = invCounts.getOrDefault(normalized, 0);
            JunkItemWhitelist.JunkRuleState state = JunkItemWhitelist.getRuleState(normalized, cfg);
            entries.add(new JunkListEntry(normalized, iconStack, displayName, count, state));
        }
        return entries;
    }

    public List<EnchantmentDef> getLegalEnchantments() {
        return legalEnchantments;
    }

    public List<Component> getAnvilOnlyEnchantments() {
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

    public Component getEnchantmentDisplayNameById(String enchantId) {
        if (enchantId == null) {
            return Component.empty();
        }
        if (cachedRegistry != null) {
            EnchantmentDef def = cachedRegistry.byId().get(enchantId);
            if (def != null) {
                return getEnchantmentDisplayName(def);
            }
        }
        return Component.literal(enchantId);
    }

    public Component buildDiagnosticSummary(VanillaEnchantSimulator.FilterDiagnostic diag) {
        if (diag == null || diag.isFeasible()) {
            return Component.empty();
        }
        List<String> ids = diag.conflictEnchantIds();
        String first = ids != null && !ids.isEmpty() ? getEnchantmentDisplayNameById(ids.get(0)).getString() : "?";
        String second = ids != null && ids.size() > 1 ? getEnchantmentDisplayNameById(ids.get(1)).getString() : "?";

        return switch (diag.status()) {
            case IMPOSSIBLE_EXCLUSIVE -> Component.translatable("loomoffate.diag.exclusive_short", first, second);
            case IMPOSSIBLE_LEVEL_RANGE -> {
                if (ids != null && ids.size() > 1 && diag.secondMaxPower() > 0) {
                    yield Component.translatable("loomoffate.diag.range_short", first, second);
                }
                yield Component.translatable("loomoffate.diag.power_cap_short", first);
            }
            case IMPOSSIBLE_BOOKSHELVES -> Component.translatable("loomoffate.diag.bookshelf_short", first);
            case FEASIBLE -> Component.empty();
        };
    }

    public List<Component> buildDiagnosticTooltip(VanillaEnchantSimulator.FilterDiagnostic diag) {
        if (diag == null || diag.isFeasible()) {
            return List.of();
        }
        List<String> ids = diag.conflictEnchantIds();
        String first = ids != null && !ids.isEmpty() ? getEnchantmentDisplayNameById(ids.get(0)).getString() : "?";
        String second = ids != null && ids.size() > 1 ? getEnchantmentDisplayNameById(ids.get(1)).getString() : "?";

        return switch (diag.status()) {
            case IMPOSSIBLE_EXCLUSIVE -> List.of(
                Component.translatable("loomoffate.diag.exclusive_short", first, second).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD),
                Component.translatable("loomoffate.diag.exclusive_detail", first, second).withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.translatable("loomoffate.diag.tip_exclusive").withStyle(net.minecraft.ChatFormatting.YELLOW)
            );
            case IMPOSSIBLE_LEVEL_RANGE -> {
                if (ids != null && ids.size() > 1 && diag.secondMaxPower() > 0) {
                    yield List.of(
                        Component.translatable("loomoffate.diag.range_short", first, second).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD),
                        Component.translatable(
                            "loomoffate.diag.range_detail",
                            first, diag.firstMinPower(), diag.firstMaxPower(),
                            second, diag.secondMinPower(), diag.secondMaxPower()
                        ).withStyle(net.minecraft.ChatFormatting.GRAY),
                        Component.translatable("loomoffate.diag.tip_range").withStyle(net.minecraft.ChatFormatting.YELLOW)
                    );
                }
                yield List.of(
                    Component.translatable("loomoffate.diag.power_cap_short", first).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD),
                    Component.translatable(
                        "loomoffate.diag.power_cap_detail",
                        first, diag.firstMinPower(), diag.firstMaxPower(), diag.maxReachableLevel()
                    ).withStyle(net.minecraft.ChatFormatting.GRAY),
                    Component.translatable("loomoffate.diag.tip_power_cap").withStyle(net.minecraft.ChatFormatting.YELLOW)
                );
            }
            case IMPOSSIBLE_BOOKSHELVES -> List.of(
                Component.translatable("loomoffate.diag.bookshelf_short", first).withStyle(net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.BOLD),
                Component.translatable(
                    "loomoffate.diag.bookshelf_detail",
                    first, diag.requiredMinPower(), diag.maxReachableLevel()
                ).withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.translatable("loomoffate.diag.tip_bookshelf").withStyle(net.minecraft.ChatFormatting.YELLOW)
            );
            case FEASIBLE -> List.of();
        };
    }

    /**
     * 供同包单元测试无头注入模拟上下文，无需启动 Minecraft 客户端。
     */
    void setContextForTesting(int bookshelfCount, EnchantableItemSnapshot item, EnchantmentRegistrySnapshot registry) {
        this.cachedBookshelfCount = bookshelfCount;
        this.cachedItemSnapshot = item;
        this.cachedRegistry = registry;
        this.legalEnchantments = (item != null && registry != null)
            ? McEnchantmentAdapter.getLegalEnchantmentsForItem(item, registry)
            : List.of();
        refreshFilterDiagnostic();
    }

    public boolean hasEnchantableItem() {
        return cachedItemSnapshot != null;
    }

    public Component getEnchantmentDisplayName(EnchantmentDef def) {
        if (def == null) {
            return Component.empty();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null) {
            Registry<Enchantment> registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            var holderOpt = registry.get(def.registryId());
            if (holderOpt.isPresent()) {
                return holderOpt.get().value().description();
            }
        }
        return Component.translatable(def.descriptionKey());
    }

    public int getRequiredLevel(String enchantId) {
        return requiredMinLevels.getOrDefault(enchantId, 0);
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
        return highlightState.getHighlightedSlotOrNegativeOne(xpSeed);
    }

    public Component formatSimulatedEnchantment(SimulatedEnchantment sim) {
        Minecraft mc = Minecraft.getInstance();
        Registry<Enchantment> registry = (mc != null && mc.level != null)
            ? mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            : null;
        return TooltipAugmenter.resolveFullEnchantmentName(registry, sim);
    }

    // ---------- 供侧边栏调用的交互操作 ----------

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
        int cur = requiredMinLevels.getOrDefault(enchantId, 0);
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
            requiredMinLevels.put(enchantId, next);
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
        // 至少保留 1 个允许槽位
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
        Minecraft mc = Minecraft.getInstance();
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
        if (stateOpt.isEmpty()) {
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
            this.searchFailureKey = switch (diag.status()) {
                case IMPOSSIBLE_EXCLUSIVE -> "loomoffate.plan.impossible_exclusive";
                case IMPOSSIBLE_LEVEL_RANGE -> "loomoffate.plan.impossible_level_range";
                case IMPOSSIBLE_BOOKSHELVES -> "loomoffate.plan.impossible_bookshelves";
                case FEASIBLE -> "loomoffate.plan.not_found";
            };
            return;
        }

        long gen = ++this.searchGeneration;

        searcher.startSearch(request, progress -> {
            // 进度直接由侧边栏通过 getSearchProgress() 实时拉取渲染
        }).thenAccept(planOpt -> {
            if (gen != this.searchGeneration) {
                return;
            }
            if (planOpt.isPresent()) {
                SearchPlan plan = planOpt.get();
                this.latestSearchPlan = plan;
                this.searchCompletedWithoutMatch = false;
                this.searchFailureKey = null;
                highlightState.setActivePlan(plan);
            } else if (!searcher.getProgress().cancelled()) {
                this.latestSearchPlan = null;
                this.searchCompletedWithoutMatch = true;
                this.searchFailureKey = "loomoffate.plan.not_found";
                highlightState.clear();
            }
        });
    }

    public void triggerAutoDropOrCancel() {
        Minecraft mc = Minecraft.getInstance();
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

    // ---------- 内部辅助 ----------

    private SearchFilter buildCurrentFilter() {
        return new SearchFilter(
            Map.copyOf(requiredMinLevels),
            Set.copyOf(excludedIds),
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
        Set<String> legalIds = new HashSet<>();
        for (EnchantmentDef def : legalEnchantments) {
            legalIds.add(def.id());
        }
        requiredMinLevels.keySet().removeIf(id -> !legalIds.contains(id));
        excludedIds.removeIf(id -> !legalIds.contains(id));
    }

    private void clearTableCache() {
        this.cachedTablePos = Optional.empty();
        this.cachedItemSnapshot = null;
        this.legalEnchantments = List.of();
        this.anvilOnlyEnchantments = List.of();
        this.currentSimulation = null;
        this.currentDiagnostic = null;
        this.filterRevision++;
        this.hasCachedObservation = false;
        this.liftAttemptedForObservation = false;
        this.lastBookshelfCount = -1;
        this.syncedMismatchTicks = 0;
        this.lastItemId = "";
    }

    private static boolean hasConsistentClues(EnchantmentMenu menu) {
        for (int i = 0; i < 3; i++) {
            if (menu.costs[i] > 0 && (menu.enchantClue[i] < 0 || menu.levelClue[i] < 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesObservedTable(TableSimulationResult sim, EnchantmentMenu menu) {
        if (sim == null || sim.slots() == null || sim.slots().length < 3) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            EnchantmentSlotResult slot = sim.slots()[i];
            if (slot.levelCost() != menu.costs[i]) {
                return false;
            }
            if (menu.costs[i] <= 0) {
                continue;
            }
            SimulatedEnchantment clue = slot.clue();
            if (clue == null) {
                if (menu.enchantClue[i] != -1 || menu.levelClue[i] != -1) {
                    return false;
                }
            } else {
                if (clue.enchantment().registryId() != menu.enchantClue[i]
                    || clue.level() != menu.levelClue[i]) {
                    return false;
                }
            }
        }
        return true;
    }
}
