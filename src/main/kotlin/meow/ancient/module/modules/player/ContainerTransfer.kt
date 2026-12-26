package meow.ancient.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.mc
import meow.ancient.client.listener.listeners.InputListener
import meow.ancient.client.util.inventory.InventoryAutomation
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.DispenserMenu
import net.minecraft.world.inventory.HopperMenu
import net.minecraft.world.inventory.ShulkerBoxMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

internal fun AbstractContainerScreen<*>.storagePlayer(allowLeftDrag: Boolean = false): LocalPlayer? {
    val player = mc.player ?: return null
    val menu = menu
    if (menu !is ChestMenu && menu !is ShulkerBoxMenu && menu !is HopperMenu && menu !is DispenserMenu) return null
    if (mc.gui.screen() !== this || player.containerMenu !== menu || !mc.isWindowActive || mc.gameMode == null) return null
    if (!player.isAlive || player.isSpectator || !player.connection.connection.isConnected || InventoryAutomation.busy()) return null
    if (!menu.carried.isEmpty || (!allowLeftDrag && InputListener.isMouseButtonDown(InputConstants.MOUSE_BUTTON_LEFT)) ||
        InputListener.isMouseButtonDown(InputConstants.MOUSE_BUTTON_RIGHT)) return null
    return player
}

internal val AbstractContainerMenu.storageSize: Int
    get() = slots.size - Inventory.INVENTORY_SIZE

internal fun AbstractContainerMenu.tryQuickMove(player: LocalPlayer, source: Slot): Boolean {
    if (!source.hasItem() || !source.isActive || source.isFake || !source.mayPickup(player)) return false
    val stack = source.item
    val deposit = source.container === player.inventory
    val first = if (deposit) 0 else storageSize
    val end = if (deposit) storageSize else slots.size
    for (index in first until end) {
        val target = slots[index]
        if (!target.isActive || !target.mayPlace(stack)) continue
        val existing = target.item
        if (!existing.isEmpty && (existing.count >= target.getMaxStackSize(stack)
                || !ItemStack.isSameItemSameComponents(existing, stack))) continue
        mc.gameMode?.handleContainerInput(containerId, source.index, 0, ContainerInput.QUICK_MOVE, player)
        return true
    }
    return false
}
