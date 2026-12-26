package com.loomoffate.enchant;

import java.util.Objects;

/**
 * A single predicted enchantment and its level, equivalent to vanilla {@code EnchantmentInstance}.
 */
public record SimulatedEnchantment(EnchantmentDef enchantment, int level) {
    public SimulatedEnchantment {
        Objects.requireNonNull(enchantment, "enchantment");
    }
}
