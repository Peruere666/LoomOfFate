package com.loomoffate.enchant;

import java.util.Objects;

/**
 * A single predicted enchantment and its level, equivalent to vanilla {@code EnchantmentInstance}.
 */
public final class SimulatedEnchantment {
    private final EnchantmentDef enchantment;
    private final int level;

    public SimulatedEnchantment(EnchantmentDef enchantment, int level) {
        this.enchantment = Objects.requireNonNull(enchantment, "enchantment");
        this.level = level;
    }

    public EnchantmentDef enchantment() {
        return enchantment;
    }

    public int level() {
        return level;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SimulatedEnchantment)) {
            return false;
        }
        SimulatedEnchantment that = (SimulatedEnchantment) o;
        return level == that.level && enchantment.equals(that.enchantment);
    }

    @Override
    public int hashCode() {
        return Objects.hash(enchantment, level);
    }
}
