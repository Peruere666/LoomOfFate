package com.loomoffate.gui;

import com.loomoffate.enchant.EnchantmentSlotResult;
import com.loomoffate.enchant.SimulatedEnchantment;
import com.loomoffate.enchant.TableSimulationResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * 将附魔台按钮的原版单线索 Tooltip 增强为完整隐藏词条列表，
 * 全程复用原版 {@link Enchantment#getFullname(Holder, int)} 自动兼容中英文。
 */
public final class TooltipAugmenter {
    private TooltipAugmenter() {}

    public static Tooltip augment(
        Minecraft mc,
        EnchantmentMenu menu,
        int slotIndex,
        Component clue,
        Tooltip vanillaTooltip,
        TableSimulationResult simulation,
        boolean hasSyncedSeed,
        boolean showCurrentOnlyHint,
        boolean isTargetSlot
    ) {
        if (slotIndex < 0 || slotIndex > 2 || menu == null || mc == null || mc.player == null) {
            return vanillaTooltip;
        }

        EnchantmentSlotResult slotResult = null;
        if (simulation != null && simulation.slots() != null && slotIndex < simulation.slots().length) {
            EnchantmentSlotResult candidate = simulation.slots()[slotIndex];
            if (candidate != null && candidate.levelCost() > 0 && candidate.enchantments() != null && !candidate.enchantments().isEmpty()) {
                slotResult = candidate;
            }
        }

        if (slotResult == null && !isTargetSlot) {
            return vanillaTooltip;
        }

        List<Component> lines = new ArrayList<>();
        Component narration = CommonComponents.EMPTY;

        if (isTargetSlot) {
            lines.add(Component.translatable("loomoffate.tooltip.target_slot_badge")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        }

        if (clue != null && !clue.getString().isEmpty()) {
            lines.add(clue);
        }

        if (!mc.player.hasInfiniteMaterials()) {
            List<Component> reqLines = buildVanillaRequirementLines(mc, menu, slotIndex);
            if (!reqLines.isEmpty()) {
                if (!lines.isEmpty()) {
                    lines.add(CommonComponents.EMPTY);
                }
                lines.addAll(reqLines);
                narration = CommonComponents.joinLines(reqLines);
            }
        }

        if (slotResult != null) {
            lines.add(CommonComponents.EMPTY);
            lines.add(Component.translatable("loomoffate.tooltip.header")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));

            Registry<Enchantment> registry = null;
            if (mc.level != null) {
                registry = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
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

        return Tooltip.create(CommonComponents.joinLines(lines), narration);
    }

    /**
     * 与 26.4.1 原版 EnchantmentScreen.getTooltip 逐行对齐，保证零反射保留等级/青金石消耗提示。
     */
    private static List<Component> buildVanillaRequirementLines(Minecraft mc, EnchantmentMenu menu, int slotIndex) {
        List<Component> req = new ArrayList<>();
        int cost = menu.costs[slotIndex];
        if (cost <= 0) {
            return req;
        }
        int lapisOwned = menu.getGoldCount();
        int lapisNeeded = slotIndex + 1;

        if (mc.player.experienceLevel < cost) {
            req.add(Component.translatable("container.enchant.level.requirement", cost)
                .withStyle(ChatFormatting.RED));
        } else {
            Component lapisText = lapisNeeded == 1
                ? Component.translatable("container.enchant.lapis.one")
                : Component.translatable("container.enchant.lapis.many", lapisNeeded);
            req.add(lapisText.copy().withStyle(lapisOwned >= lapisNeeded ? ChatFormatting.GRAY : ChatFormatting.RED));

            Component levelText = lapisNeeded == 1
                ? Component.translatable("container.enchant.level.one")
                : Component.translatable("container.enchant.level.many", lapisNeeded);
            req.add(levelText.copy().withStyle(ChatFormatting.GRAY));
        }
        return req;
    }

    public static Component resolveFullEnchantmentName(Registry<Enchantment> registry, SimulatedEnchantment sim) {
        if (sim == null || sim.enchantment() == null) {
            return CommonComponents.EMPTY;
        }
        if (registry != null) {
            Optional<Holder.Reference<Enchantment>> byRegId = registry.get(sim.enchantment().registryId());
            if (byRegId.isPresent()) {
                return Enchantment.getFullname(byRegId.get(), sim.level());
            }
            Identifier id = Identifier.tryParse(sim.enchantment().id());
            if (id != null) {
                Optional<Holder.Reference<Enchantment>> byKey = registry.get(id);
                if (byKey.isPresent()) {
                    return Enchantment.getFullname(byKey.get(), sim.level());
                }
            }
        }
        // 兜底：使用原版翻译键拼装（无硬编码中英文附魔名）
        Component base = Component.translatable(sim.enchantment().descriptionKey());
        if (sim.level() == 1 && sim.enchantment().maxLevel() == 1) {
            return base;
        }
        return base.copy()
            .append(CommonComponents.SPACE)
            .append(Component.translatable("enchantment.level." + sim.level()));
    }
}
