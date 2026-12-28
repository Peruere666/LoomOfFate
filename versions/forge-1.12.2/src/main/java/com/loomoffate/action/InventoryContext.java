package com.loomoffate.action;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

/** 同时确认关屏和菜单切换。菜单实例相同也就保证了容器 ID 一致。 */
final class InventoryContext {
    private InventoryContext() {}

    static boolean isReady(Minecraft mc, EntityPlayerSP player) {
        return mc.player == player && mc.currentScreen == null && player.openContainer == player.inventoryContainer;
    }
}
