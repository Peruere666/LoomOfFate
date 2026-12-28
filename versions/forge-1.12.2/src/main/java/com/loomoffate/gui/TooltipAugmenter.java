package com.loomoffate.gui;

import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.SimulatedEnchantment;
import com.loomoffate.enchant.TableSimulationResult;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.util.text.TextFormatting;

/**
 * Augments MC 1.12.2 enchanting table hover tooltips (List<String>) with full hidden enchantments and target badge.
 */
public final class TooltipAugmenter {
    private TooltipAugmenter() {
    }

    public static List<String> augmentLines(
        Minecraft mc,
        int slotIndex,
        List<String> vanillaLines,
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
            if (candidate != null && candidate.levelCost() > 0
                && candidate.enchantments() != null && !candidate.enchantments().isEmpty()) {
                slotResult = candidate;
            }
        }

        if (slotResult == null && !isTargetSlot) {
            return vanillaLines;
        }

        List<String> lines = new ArrayList<String>();
        if (isTargetSlot) {
            lines.add(TextFormatting.GOLD + "" + TextFormatting.BOLD + I18n.format("loomoffate.tooltip.target_slot_badge"));
        }

        if (vanillaLines != null && !vanillaLines.isEmpty()) {
            lines.addAll(vanillaLines);
        }

        if (slotResult != null) {
            lines.add("");
            lines.add(TextFormatting.AQUA + "" + TextFormatting.BOLD + I18n.format("loomoffate.tooltip.header"));

            for (int i = 0; i < slotResult.enchantments().size(); i++) {
                SimulatedEnchantment sim = slotResult.enchantments().get(i);
                String name = resolveFullEnchantmentName(sim);
                lines.add(TextFormatting.DARK_AQUA + " \u2022 " + TextFormatting.WHITE + name);
            }

            if (!hasSyncedSeed && showCurrentOnlyHint) {
                lines.add(TextFormatting.GRAY + "" + TextFormatting.ITALIC
                    + I18n.format("loomoffate.tooltip.current_only_hint"));
            }
        }

        return lines;
    }

    public static String resolveFullEnchantmentName(SimulatedEnchantment sim) {
        if (sim == null || sim.enchantment() == null) {
            return "";
        }
        Enchantment ench = Enchantment.getEnchantmentByID(sim.enchantment().registryId());
        if (ench == null && sim.enchantment().id() != null) {
            ench = Enchantment.getEnchantmentByLocation(sim.enchantment().id());
        }
        if (ench != null) {
            return ench.getTranslatedName(sim.level());
        }
        String base = I18n.format(sim.enchantment().descriptionKey());
        if (sim.level() == 1 && sim.enchantment().maxLevel() == 1) {
            return base;
        }
        return base + " " + I18n.format("enchantment.level." + sim.level());
    }
}
