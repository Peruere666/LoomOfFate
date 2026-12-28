package com.loomoffate.enchant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnchantmentTableBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Bridges Minecraft 1.20.1 client runtime objects into pure-Java immutable snapshots.
 */
public final class McEnchantmentAdapter {
    private static final int TABLE_SEARCH_RADIUS = 6;

    private McEnchantmentAdapter() {
    }

    public static EnchantmentRegistrySnapshot captureRegistry(ClientLevel level) {
        if (level == null) {
            return EnchantmentRegistrySnapshot.EMPTY;
        }

        List<EnchantmentDef> ordered = new ArrayList<>();
        Map<String, EnchantmentDef> byId = new LinkedHashMap<>();
        Map<Integer, EnchantmentDef> byRegistryId = new LinkedHashMap<>();

        for (Enchantment ench : BuiltInRegistries.ENCHANTMENT) {
            if (ench.isTreasureOnly() || !ench.isDiscoverable()) {
                continue;
            }
            EnchantmentDef def = buildEnchantmentDef(ench);
            ordered.add(def);
            byId.putIfAbsent(def.id(), def);
            byRegistryId.putIfAbsent(def.registryId(), def);
        }

        return new EnchantmentRegistrySnapshot(ordered, byId, byRegistryId);
    }

    public static EnchantableItemSnapshot captureItem(ItemStack stack, ClientLevel level) {
        if (stack == null || stack.isEmpty()) {
            return new EnchantableItemSnapshot("minecraft:air", 0, false, Set.of());
        }

        ResourceLocation itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemId = itemKey != null ? itemKey.toString() : "minecraft:air";
        boolean isBook = stack.is(Items.BOOK);

        if (!stack.isEnchantable()) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Set.of());
        }
        int enchValue = stack.getItem().getEnchantmentValue();
        if (enchValue <= 0) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Set.of());
        }

        Set<String> primaryIds = new LinkedHashSet<>();
        if (!isBook && level != null) {
            for (Enchantment ench : BuiltInRegistries.ENCHANTMENT) {
                if (!ench.isTreasureOnly() && ench.isDiscoverable() && ench.category.canEnchant(stack.getItem())) {
                    primaryIds.add(resolveEnchantmentId(ench));
                }
            }
        }

        return new EnchantableItemSnapshot(itemId, enchValue, isBook, primaryIds);
    }

    public static int countValidBookshelves(Level level, BlockPos tablePos) {
        if (level == null || tablePos == null) {
            return 0;
        }
        int count = 0;
        for (BlockPos offset : EnchantmentTableBlock.BOOKSHELF_OFFSETS) {
            if (EnchantmentTableBlock.isValidBookShelf(level, tablePos, offset)) {
                count++;
            }
        }
        return count;
    }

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

    public static List<EnchantmentDef> getLegalEnchantmentsForItem(
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        return VanillaEnchantSimulator.filterLegalDefinitions(item, registry);
    }

    public static List<Component> getAnvilOnlyEnchantmentNames(ItemStack stack, ClientLevel level) {
        if (stack == null || stack.isEmpty() || level == null || !stack.isEnchantable()) {
            return List.of();
        }
        boolean isBook = stack.is(Items.BOOK);
        List<Component> names = new ArrayList<>();
        for (Enchantment ench : BuiltInRegistries.ENCHANTMENT) {
            boolean inTable = !ench.isTreasureOnly() && ench.isDiscoverable();
            if (isBook) {
                if (!inTable) {
                    names.add(Component.translatable(ench.getDescriptionId()));
                }
            } else if (ench.canEnchant(stack) && !(inTable && ench.category.canEnchant(stack.getItem()))) {
                names.add(Component.translatable(ench.getDescriptionId()));
            }
        }
        return List.copyOf(names);
    }

    private static EnchantmentDef buildEnchantmentDef(Enchantment ench) {
        String id = resolveEnchantmentId(ench);
        String descriptionKey = ench.getDescriptionId();
        int registryId = BuiltInRegistries.ENCHANTMENT.getId(ench);
        int minLevel = ench.getMinLevel();
        int maxLevel = ench.getMaxLevel();
        int weight = ench.getRarity().getWeight();

        int count = Math.max(0, maxLevel - minLevel + 1);
        int[] explicitMinCosts = new int[count];
        int[] explicitMaxCosts = new int[count];
        for (int i = 0; i < count; i++) {
            int lvl = minLevel + i;
            explicitMinCosts[i] = ench.getMinCost(lvl);
            explicitMaxCosts[i] = ench.getMaxCost(lvl);
        }

        Set<String> exclusiveIds = new LinkedHashSet<>();
        for (Enchantment other : BuiltInRegistries.ENCHANTMENT) {
            if (other != ench && !ench.isCompatibleWith(other)) {
                exclusiveIds.add(resolveEnchantmentId(other));
            }
        }

        return new EnchantmentDef(
            id,
            descriptionKey,
            registryId,
            minLevel,
            maxLevel,
            weight,
            explicitMinCosts,
            explicitMaxCosts,
            exclusiveIds
        );
    }

    private static String resolveEnchantmentId(Enchantment ench) {
        ResourceLocation key = BuiltInRegistries.ENCHANTMENT.getKey(ench);
        return key != null ? key.toString() : ench.getDescriptionId();
    }
}
