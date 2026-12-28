package com.loomoffate.action;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** 同时确认关屏和菜单切换。菜单实例相同也就保证了容器 ID 一致。 */
final class InventoryContext {
    private InventoryContext() {}

    static boolean isReady(Minecraft mc, LocalPlayer player) {
        return mc.player == player && mc.gui.screen() == null && player.containerMenu == player.inventoryMenu;
    }
}
