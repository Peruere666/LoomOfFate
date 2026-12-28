package com.loomoffate.gui;

import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.SimulatedEnchantment;
import com.loomoffate.enchant.TableSimulationResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * 增强附魔台原版 Tooltip 文本列表，追加全部隐藏词条与目标槽位徽章。
 */
public final class TooltipAugmenter {
    private TooltipAugmenter() {}

    public static List<Component> augmentLines(
        Minecraft mc,
        int slotIndex,
        List<Component> vanillaLines,
        TableSimulationResult simulation,
        boolean hasSyncedSeed,
        boolean showCurrentOnlyHint,
        boolean isTargetSlot
    ) {
        if (slotIndex < 0 || slotIndex > 2 || mc == null || mc.player == null) {
            return vanillaLines;
        }

        EnchantmentSlotResult slotResult = null;
        if (simulation != null && simulation.slots() != null && slotIndex < simulation.slots().length) {
            EnchantmentSlotResult candidate = simulation.slots()[slotIndex];
            if (candidate != null && candidate.levelCost() > 0 && candidate.enchantments() != null && !candidate.enchantments().isEmpty()) {
                slotResult = candidate;
            }
        }

        if (slotResult == null && !isTargetSlot) {
            return vanillaLines;
        }

        List<Component> lines = new ArrayList<>();
        if (isTargetSlot) {
            lines.add(Component.translatable("loomoffate.tooltip.target_slot_badge")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        }

        if (vanillaLines != null && !vanillaLines.isEmpty()) {
            lines.addAll(vanillaLines);
        }

        if (slotResult != null) {
            lines.add(CommonComponents.EMPTY);
            lines.add(Component.translatable("loomoffate.tooltip.header")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));

            Registry<Enchantment> registry = null;
            if (mc.level != null) {
                registry = mc.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            }

            for (SimulatedEnchantment sim : slotResult.enchantments()) {
                Component line = resolveFullEnchantmentName(registry, sim);
                lines.add(Component.literal(" • ").withStyle(ChatFormatting.DARK_AQUA)
                    .append(line.copy().withStyle(ChatFormatting.WHITE)));
            }

            if (!hasSyncedSeed && showCurrentOnlyHint) {
                lines.add(Component.translatable("loomoffate.tooltip.current_only_hint")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        }

        return lines;
    }

    public static Component resolveFullEnchantmentName(Registry<Enchantment> registry, SimulatedEnchantment sim) {
        if (sim == null || sim.enchantment() == null) {
            return CommonComponents.EMPTY;
        }
        if (registry != null) {
            Optional<Holder.Reference<Enchantment>> byRegId = registry.getHolder(sim.enchantment().registryId());
            if (byRegId.isPresent()) {
                return Enchantment.getFullname(byRegId.get(), sim.level());
            }
            ResourceLocation id = ResourceLocation.tryParse(sim.enchantment().id());
            if (id != null) {
                Optional<Holder.Reference<Enchantment>> byKey = registry.getHolder(id);
                if (byKey.isPresent()) {
                    return Enchantment.getFullname(byKey.get(), sim.level());
                }
            }
        }
        Component base = Component.translatable(sim.enchantment().descriptionKey());
        if (sim.level() == 1 && sim.enchantment().maxLevel() == 1) {
            return base;
        }
        return base.copy()
            .append(CommonComponents.SPACE)
            .append(Component.translatable("enchantment.level." + sim.level()));
    }
}
