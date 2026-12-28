package com.loomoffate.enchant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;

/**
 * Bridges Minecraft 1.12.2 Forge runtime objects into pure-Java immutable snapshots.
 */
public final class ForgeEnchantmentAdapter {
    private static final int TABLE_SEARCH_RADIUS = 6;

    private ForgeEnchantmentAdapter() {
    }

    public static EnchantmentRegistrySnapshot captureRegistry(World world) {
        if (world == null) {
            return EnchantmentRegistrySnapshot.EMPTY;
        }

        List<EnchantmentDef> ordered = new ArrayList<EnchantmentDef>();
        Map<String, EnchantmentDef> byId = new LinkedHashMap<String, EnchantmentDef>();
        Map<Integer, EnchantmentDef> byRegistryId = new LinkedHashMap<Integer, EnchantmentDef>();

        for (Enchantment ench : Enchantment.REGISTRY) {
            if (ench.isTreasureEnchantment()) {
                continue;
            }
            EnchantmentDef def = buildEnchantmentDef(ench);
            ordered.add(def);
            if (!byId.containsKey(def.id())) {
                byId.put(def.id(), def);
            }
            if (!byRegistryId.containsKey(Integer.valueOf(def.registryId()))) {
                byRegistryId.put(Integer.valueOf(def.registryId()), def);
            }
        }

        return new EnchantmentRegistrySnapshot(ordered, byId, byRegistryId);
    }

    public static EnchantableItemSnapshot captureItem(ItemStack stack, World world) {
        if (stack == null || stack.isEmpty()) {
            return new EnchantableItemSnapshot("minecraft:air", 0, false, Collections.<String>emptySet());
        }

        ResourceLocation itemKey = Item.REGISTRY.getNameForObject(stack.getItem());
        String itemId = itemKey != null ? itemKey.toString() : "minecraft:air";
        boolean isBook = stack.getItem() == Items.BOOK;

        if (!stack.isItemEnchantable()) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Collections.<String>emptySet());
        }
        int enchValue = stack.getItem().getItemEnchantability(stack);
        if (enchValue <= 0) {
            return new EnchantableItemSnapshot(itemId, 0, isBook, Collections.<String>emptySet());
        }

        Set<String> primaryIds = new LinkedHashSet<String>();
        if (world != null) {
            for (Enchantment ench : Enchantment.REGISTRY) {
                if (ench.isTreasureEnchantment()) {
                    continue;
                }
                if (isBook) {
                    if (ench.canApplyAtEnchantingTable(stack) || ench.isAllowedOnBooks()) {
                        primaryIds.add(resolveEnchantmentId(ench));
                    }
                } else if (ench.canApplyAtEnchantingTable(stack)) {
                    primaryIds.add(resolveEnchantmentId(ench));
                }
            }
        }

        if (isBook) {
            return new EnchantableItemSnapshot(itemId, enchValue, true, primaryIds);
        }
        return new EnchantableItemSnapshot(itemId, enchValue, false, primaryIds);
    }

    /**
     * Exact 1:1 mirror of ContainerEnchantment#onCraftMatrixChanged bookshelf power calculation.
     */
    public static int countValidBookshelves(World world, BlockPos tablePos) {
        if (world == null || tablePos == null) {
            return 0;
        }
        float power = 0.0F;
        for (int j = -1; j <= 1; j++) {
            for (int k = -1; k <= 1; k++) {
                if ((j != 0 || k != 0)
                    && world.isAirBlock(tablePos.add(k, 0, j))
                    && world.isAirBlock(tablePos.add(k, 1, j))) {
                    power += ForgeHooks.getEnchantPower(world, tablePos.add(k * 2, 0, j * 2));
                    power += ForgeHooks.getEnchantPower(world, tablePos.add(k * 2, 1, j * 2));
                    if (k != 0 && j != 0) {
                        power += ForgeHooks.getEnchantPower(world, tablePos.add(k * 2, 0, j));
                        power += ForgeHooks.getEnchantPower(world, tablePos.add(k * 2, 1, j));
                        power += ForgeHooks.getEnchantPower(world, tablePos.add(k, 0, j * 2));
                        power += ForgeHooks.getEnchantPower(world, tablePos.add(k, 1, j * 2));
                    }
                }
            }
        }
        return (int) power;
    }

    public static BlockPos locateNearbyEnchantingTable(Minecraft mc) {
        if (mc == null || mc.world == null || mc.player == null) {
            return null;
        }

        RayTraceResult hit = mc.objectMouseOver;
        if (hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
            if (hitPos != null && mc.world.getBlockState(hitPos).getBlock() == Blocks.ENCHANTING_TABLE) {
                return hitPos.toImmutable();
            }
        }

        BlockPos center = mc.player.getPosition();
        double eyeX = mc.player.posX;
        double eyeY = mc.player.posY + mc.player.getEyeHeight();
        double eyeZ = mc.player.posZ;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos nearest = null;
        double nearestDistSqr = Double.MAX_VALUE;

        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        for (int dx = -TABLE_SEARCH_RADIUS; dx <= TABLE_SEARCH_RADIUS; dx++) {
            for (int dy = -TABLE_SEARCH_RADIUS; dy <= TABLE_SEARCH_RADIUS; dy++) {
                for (int dz = -TABLE_SEARCH_RADIUS; dz <= TABLE_SEARCH_RADIUS; dz++) {
                    cursor.setPos(cx + dx, cy + dy, cz + dz);
                    if (mc.world.getBlockState(cursor).getBlock() == Blocks.ENCHANTING_TABLE) {
                        double ddx = cursor.getX() + 0.5D - eyeX;
                        double ddy = cursor.getY() + 0.5D - eyeY;
                        double ddz = cursor.getZ() + 0.5D - eyeZ;
                        double distSqr = ddx * ddx + ddy * ddy + ddz * ddz;
                        if (distSqr < nearestDistSqr) {
                            nearestDistSqr = distSqr;
                            nearest = cursor.toImmutable();
                        }
                    }
                }
            }
        }

        return nearest;
    }

    public static List<EnchantmentDef> getLegalEnchantmentsForItem(
        EnchantableItemSnapshot item,
        EnchantmentRegistrySnapshot registry
    ) {
        if (item == null || !item.isEnchantable() || registry == null) {
            return Collections.emptyList();
        }
        if (item.isBook() && !item.primaryEnchantmentIds().isEmpty()) {
            List<EnchantmentDef> ordered = registry.inEnchantingTableOrder();
            List<EnchantmentDef> legal = new ArrayList<EnchantmentDef>(ordered.size());
            for (int i = 0; i < ordered.size(); i++) {
                EnchantmentDef def = ordered.get(i);
                if (item.primaryEnchantmentIds().contains(def.id())) {
                    legal.add(def);
                }
            }
            return Collections.unmodifiableList(legal);
        }
        return VanillaEnchantSimulator.filterLegalDefinitions(item, registry);
    }

    public static List<String> getAnvilOnlyEnchantmentNames(ItemStack stack, World world) {
        if (stack == null || stack.isEmpty() || world == null || !stack.isItemEnchantable()) {
            return Collections.emptyList();
        }
        boolean isBook = stack.getItem() == Items.BOOK;
        List<String> names = new ArrayList<String>();
        for (Enchantment ench : Enchantment.REGISTRY) {
            if (isBook) {
                if (ench.isTreasureEnchantment() || (!ench.canApplyAtEnchantingTable(stack) && !ench.isAllowedOnBooks())) {
                    names.add(I18n.format(ench.getName()));
                }
            } else {
                boolean inTable = !ench.isTreasureEnchantment() && ench.canApplyAtEnchantingTable(stack);
                if (ench.canApply(stack) && !inTable) {
                    names.add(I18n.format(ench.getName()));
                }
            }
        }
        return Collections.unmodifiableList(names);
    }

    private static EnchantmentDef buildEnchantmentDef(Enchantment ench) {
        String id = resolveEnchantmentId(ench);
        String descriptionKey = ench.getName();
        int registryId = Enchantment.getEnchantmentID(ench);
        int minLevel = ench.getMinLevel();
        int maxLevel = ench.getMaxLevel();
        int weight = ench.getRarity().getWeight();

        int count = Math.max(0, maxLevel - minLevel + 1);
        int[] explicitMinCosts = new int[count];
        int[] explicitMaxCosts = new int[count];
        for (int i = 0; i < count; i++) {
            int lvl = minLevel + i;
            explicitMinCosts[i] = ench.getMinEnchantability(lvl);
            explicitMaxCosts[i] = ench.getMaxEnchantability(lvl);
        }

        Set<String> exclusiveIds = new LinkedHashSet<String>();
        for (Enchantment other : Enchantment.REGISTRY) {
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
        ResourceLocation key = Enchantment.REGISTRY.getNameForObject(ench);
        return key != null ? key.toString() : ench.getName();
    }
}
