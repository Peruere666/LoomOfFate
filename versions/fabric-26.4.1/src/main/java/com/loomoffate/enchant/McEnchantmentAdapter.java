package com.loomoffate.enchant;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Bridges Minecraft 26.4.1 client runtime objects ({@link ClientLevel}, {@link ItemStack},
 * {@link EnchantingTableBlock}, {@link Minecraft}) into pure-Java immutable snapshots
 * consumed by {@link VanillaEnchantSimulator} and {@link AsyncEnchantSearcher}.
 */
public final class McEnchantmentAdapter {
    private static final int TABLE_SEARCH_RADIUS = 6;

    private McEnchantmentAdapter() {
    }

    /**
     * Captures the server-synchronized {@code EnchantmentTags.IN_ENCHANTING_TABLE} entries
     * in exact tag stream order, together with each holder's {@code Registry.asHolderIdMap()} ID
     * (matching {@code EnchantmentMenu} {@code enchantClue} IDs 100%).
     */
    public static EnchantmentRegistrySnapshot captureRegistry(ClientLevel level) {
        if (level == null) {
            return EnchantmentRegistrySnapshot.EMPTY;
        }
        Optional<Registry<Enchantment>> regOpt = level.registryAccess().lookup(Registries.ENCHANTMENT);
        if (regOpt.isEmpty()) {
            return EnchantmentRegistrySnapshot.EMPTY;
        }
        Registry<Enchantment> enchRegistry = regOpt.get();
        Optional<HolderSet.Named<Enchantment>> tagOpt = enchRegistry.get(EnchantmentTags.IN_ENCHANTING_TABLE);
        if (tagOpt.isEmpty()) {
            return EnchantmentRegistrySnapshot.EMPTY;
        }

        // Exact same HolderIdMap that EnchantmentMenu.lambda$slotsChanged$0 writes into enchantClue[].
        IdMap<Holder<Enchantment>> holderIdMap = enchRegistry.asHolderIdMap();

        List<EnchantmentDef> ordered = new ArrayList<>();
        Map<String, EnchantmentDef> byId = new LinkedHashMap<>();
        Map<Integer, EnchantmentDef> byRegistryId = new LinkedHashMap<>();

        List<Holder<Enchantment>> holders = tagOpt.get().stream().toList();
        for (Holder<Enchantment> holder : holders) {
            Enchantment ench = holder.value();
            String id = resolveEnchantmentId(holder, enchRegistry);
            String descriptionKey = extractDescriptionKey(ench.description());
            int registryId = holderIdMap.getId(holder);

            Enchantment.EnchantmentDefinition definition = ench.definition();
            Enchantment.Cost minCost = definition.minCost();
            Enchantment.Cost maxCost = definition.maxCost();

            Set<String> exclusiveIds = new LinkedHashSet<>();
            for (Holder<Enchantment> exclusiveHolder : ench.exclusiveSet()) {
                exclusiveIds.add(resolveEnchantmentId(exclusiveHolder, enchRegistry));
            }

            EnchantmentDef def = new EnchantmentDef(
                id,
                descriptionKey,
                registryId,
                ench.getMinLevel(),
                ench.getMaxLevel(),
                ench.getWeight(),
                minCost.base(),
                minCost.perLevelAboveFirst(),
                maxCost.base(),
                maxCost.perLevelAboveFirst(),
                exclusiveIds
            );
            ordered.add(def);
            byId.putIfAbsent(id, def);
            byRegistryId.putIfAbsent(registryId, def);
        }

        return new EnchantmentRegistrySnapshot(ordered, byId, byRegistryId);
    }

    /**
     * Captures an item placed in the enchanting table input slot into a pure-Java snapshot.
     */
    public static EnchantableItemSnapshot captureItem(ItemStack stack, ClientLevel level) {
        if (stack == null || stack.isEmpty()) {
            return new EnchantableItemSnapshot("minecraft:air", 0, false, Set.of());
        }

        Identifier itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemId = itemKey != null ? itemKey.toString() : "minecraft:air";
        boolean isBook = stack.is(Items.BOOK);

        if (!stack.isEnchantable()) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Set.of());
        }
        Enchantable enchantable = stack.get(DataComponents.ENCHANTABLE);
        if (enchantable == null || enchantable.value() <= 0) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Set.of());
        }

        Set<String> primaryIds = new LinkedHashSet<>();
        if (!isBook && level != null) {
            Optional<Registry<Enchantment>> regOpt = level.registryAccess().lookup(Registries.ENCHANTMENT);
            if (regOpt.isPresent()) {
                Registry<Enchantment> enchRegistry = regOpt.get();
                Optional<HolderSet.Named<Enchantment>> tagOpt = enchRegistry.get(EnchantmentTags.IN_ENCHANTING_TABLE);
                if (tagOpt.isPresent()) {
                    for (Holder<Enchantment> holder : tagOpt.get()) {
                        if (holder.value().isPrimaryItem(stack)) {
                            primaryIds.add(resolveEnchantmentId(holder, enchRegistry));
                        }
                    }
                }
            }
        }

        return new EnchantableItemSnapshot(itemId, enchantable.value(), isBook, primaryIds);
    }

    /**
     * Counts all valid bookshelves around {@code tablePos} using vanilla 26.4.1
     * {@link EnchantingTableBlock#BOOKSHELF_OFFSETS} and
     * {@link EnchantingTableBlock#isValidBookShelf(Level, BlockPos, BlockPos)}.
     */
    public static int countValidBookshelves(Level level, BlockPos tablePos) {
        if (level == null || tablePos == null) {
            return 0;
        }
        int count = 0;
        for (BlockPos offset : EnchantingTableBlock.BOOKSHELF_OFFSETS) {
            if (EnchantingTableBlock.isValidBookShelf(level, tablePos, offset)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Locates the enchanting table currently being used by the client, compensating for
     * client-side {@code EnchantmentMenu} holding {@code ContainerLevelAccess.NULL}.
     *
     * <p>Checks {@code mc.hitResult} first (if it is a {@link BlockHitResult} pointing at
     * {@link Blocks#ENCHANTING_TABLE}); otherwise scans {@code [-6..+6]} around the player
     * for the nearest {@link Blocks#ENCHANTING_TABLE}.
     */
    public static Optional<BlockPos> locateNearbyEnchantingTable(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            return Optional.empty();
        }

        HitResult hitResult = mc.hitResult;
        if (hitResult != null && hitResult.getType() == HitResult.Type.BLOCK && hitResult instanceof BlockHitResult blockHit) {
            BlockPos hitPos = blockHit.getBlockPos();
            if (mc.level.getBlockState(hitPos).is(Blocks.ENCHANTING_TABLE)) {
                return Optional.of(hitPos.immutable());
            }
        }

        BlockPos center = mc.player.blockPosition();
        Vec3 eyePos = mc.player.getEyePosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos nearest = null;
        double nearestDistSqr = Double.MAX_VALUE;

        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        for (int dx = -TABLE_SEARCH_RADIUS; dx <= TABLE_SEARCH_RADIUS; dx++) {
            for (int dy = -TABLE_SEARCH_RADIUS; dy <= TABLE_SEARCH_RADIUS; dy++) {
                for (int dz = -TABLE_SEARCH_RADIUS; dz <= TABLE_SEARCH_RADIUS; dz++) {
                    cursor.set(cx + dx, cy + dy, cz + dz);
                    if (mc.level.getBlockState(cursor).is(Blocks.ENCHANTING_TABLE)) {
                        double distSqr = cursor.distToCenterSqr(eyePos.x(), eyePos.y(), eyePos.z());
                        if (distSqr < nearestDistSqr) {
                            nearestDistSqr = distSqr;
                            nearest = cursor.immutable();
                        }
                    }
                }
            }
        }

        return Optional.ofNullable(nearest);
    }

    /**
     * Returns all enchanting-table enchantments legal for {@code item}, preserving the exact
     * {@code EnchantmentTags.IN_ENCHANTING_TABLE} ordering.
     */
    public static List<EnchantmentDef> getLegalEnchantmentsForItem(
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        return VanillaEnchantSimulator.filterLegalDefinitions(item, registry);
    }

    /**
     * Returns localized display names (without level suffix) of enchantments that apply to
     * {@code stack} via anvil/treasure/curses but CANNOT be rolled directly on a vanilla 26.4.1
     * enchanting table (e.g. Thorns, Frost Walker, Soul Speed, Mending, Curses on Boots).
     *
     * <p>Follows exact vanilla 26.4.1 rules:
     * <ul>
     *   <li>For {@link Items#BOOK}: all registered enchantments not in {@link EnchantmentTags#IN_ENCHANTING_TABLE}
     *       (treasure and curse enchantments).</li>
     *   <li>For non-book enchantable items: all registered enchantments where
     *       {@code enchantment.isSupportedItem(stack)} is true, excluding those directly rollable on
     *       an enchanting table ({@code holder.is(IN_ENCHANTING_TABLE) && enchantment.isPrimaryItem(stack)}).</li>
     * </ul>
     */
    public static List<Component> getAnvilOnlyEnchantmentNames(ItemStack stack, ClientLevel level) {
        if (stack == null || stack.isEmpty() || level == null || !stack.isEnchantable()) {
            return List.of();
        }
        Optional<Registry<Enchantment>> regOpt = level.registryAccess().lookup(Registries.ENCHANTMENT);
        if (regOpt.isEmpty()) {
            return List.of();
        }
        List<Holder<Enchantment>> anvilOnlyHolders = collectAnvilOnlyHolders(stack, regOpt.get());
        if (anvilOnlyHolders.isEmpty()) {
            return List.of();
        }
        List<Component> names = new ArrayList<>(anvilOnlyHolders.size());
        for (Holder<Enchantment> holder : anvilOnlyHolders) {
            names.add(holder.value().description().copy());
        }
        return List.copyOf(names);
    }

    /**
     * Structured counterpart to {@link #getAnvilOnlyEnchantmentNames(ItemStack, ClientLevel)}
     * returning {@link EnchantmentDef} records for anvil-only / treasure enchantments applicable
     * to {@code stack}.
     */
    public static List<EnchantmentDef> getAnvilOnlyEnchantmentsForItem(
        ItemStack stack,
        ClientLevel level,
        EnchantmentRegistrySnapshot registry
    ) {
        if (stack == null || stack.isEmpty() || level == null || !stack.isEnchantable()) {
            return List.of();
        }
        Optional<Registry<Enchantment>> regOpt = level.registryAccess().lookup(Registries.ENCHANTMENT);
        if (regOpt.isEmpty()) {
            return List.of();
        }
        Registry<Enchantment> enchRegistry = regOpt.get();
        List<Holder<Enchantment>> anvilOnlyHolders = collectAnvilOnlyHolders(stack, enchRegistry);
        if (anvilOnlyHolders.isEmpty()) {
            return List.of();
        }

        IdMap<Holder<Enchantment>> holderIdMap = enchRegistry.asHolderIdMap();
        List<EnchantmentDef> result = new ArrayList<>(anvilOnlyHolders.size());
        for (Holder<Enchantment> holder : anvilOnlyHolders) {
            String id = resolveEnchantmentId(holder, enchRegistry);
            EnchantmentDef existing = registry != null ? registry.byId().get(id) : null;
            if (existing != null) {
                result.add(existing);
            } else {
                result.add(buildEnchantmentDef(holder, enchRegistry, holderIdMap));
            }
        }
        return List.copyOf(result);
    }

    private static List<Holder<Enchantment>> collectAnvilOnlyHolders(
        ItemStack stack,
        Registry<Enchantment> enchRegistry
    ) {
        boolean isBook = stack.is(Items.BOOK);
        List<Holder<Enchantment>> orderedAll = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();

        // Prefer vanilla TOOLTIP_ORDER for clean, predictable presentation, then append any remaining entries.
        Optional<HolderSet.Named<Enchantment>> tooltipOrderOpt = enchRegistry.get(EnchantmentTags.TOOLTIP_ORDER);
        if (tooltipOrderOpt.isPresent()) {
            for (Holder<Enchantment> holder : tooltipOrderOpt.get()) {
                String id = resolveEnchantmentId(holder, enchRegistry);
                if (seenIds.add(id)) {
                    orderedAll.add(holder);
                }
            }
        }
        for (Holder.Reference<Enchantment> holder : enchRegistry.holders()) {
            String id = resolveEnchantmentId(holder, enchRegistry);
            if (seenIds.add(id)) {
                orderedAll.add(holder);
            }
        }

        List<Holder<Enchantment>> anvilOnly = new ArrayList<>();
        for (Holder<Enchantment> holder : orderedAll) {
            Enchantment ench = holder.value();
            boolean inTable = holder.is(EnchantmentTags.IN_ENCHANTING_TABLE);
            if (isBook) {
                if (!inTable) {
                    anvilOnly.add(holder);
                }
            } else if (ench.isSupportedItem(stack) && !(inTable && ench.isPrimaryItem(stack))) {
                anvilOnly.add(holder);
            }
        }
        return anvilOnly;
    }

    private static EnchantmentDef buildEnchantmentDef(
        Holder<Enchantment> holder,
        Registry<Enchantment> enchRegistry,
        IdMap<Holder<Enchantment>> holderIdMap
    ) {
        Enchantment ench = holder.value();
        String id = resolveEnchantmentId(holder, enchRegistry);
        String descriptionKey = extractDescriptionKey(ench.description());
        int registryId = holderIdMap.getId(holder);

        Enchantment.EnchantmentDefinition definition = ench.definition();
        Enchantment.Cost minCost = definition.minCost();
        Enchantment.Cost maxCost = definition.maxCost();

        Set<String> exclusiveIds = new LinkedHashSet<>();
        for (Holder<Enchantment> exclusiveHolder : ench.exclusiveSet()) {
            exclusiveIds.add(resolveEnchantmentId(exclusiveHolder, enchRegistry));
        }

        return new EnchantmentDef(
            id,
            descriptionKey,
            registryId,
            ench.getMinLevel(),
            ench.getMaxLevel(),
            ench.getWeight(),
            minCost.base(),
            minCost.perLevelAboveFirst(),
            maxCost.base(),
            maxCost.perLevelAboveFirst(),
            exclusiveIds
        );
    }

    private static String resolveEnchantmentId(Holder<Enchantment> holder, Registry<Enchantment> registry) {
        return holder.unwrapKey()
            .map(key -> key.identifier().toString())
            .orElseGet(() -> {
                Identifier key = registry.getKey(holder.value());
                return key != null ? key.toString() : holder.getRegisteredName();
            });
    }

    private static String extractDescriptionKey(Component description) {
        if (description == null) {
            return "";
        }
        if (description.getContents() instanceof TranslatableContents translatable) {
            return translatable.getKey();
        }
        return description.getString();
    }
}
