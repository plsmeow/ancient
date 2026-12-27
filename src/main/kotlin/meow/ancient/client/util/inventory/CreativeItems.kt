package meow.ancient.client.util.inventory

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack

object CreativeItems {
    fun held(): ItemStack? {
        val stack = mc.player?.mainHandItem
        if (stack != null && !stack.isEmpty) return stack
        ChatUtil.error("Hold an item in your main hand.")
        return null
    }

    fun canEdit(): Boolean {
        if (mc.player?.isCreative == true && mc.gameMode != null) return true
        ChatUtil.error("Creative mode is required.")
        return false
    }

    fun replaceHeld(stack: ItemStack): Boolean {
        if (!canEdit()) return false
        val player = mc.player ?: return false
        return apply(mapOf(player.inventory.selectedSlot to stack))
    }

    fun give(stack: ItemStack, count: Int = stack.count): Boolean {
        if (!canEdit()) return false
        val inventory = mc.player?.inventory ?: return false
        if (stack.isEmpty || count < 1) {
            ChatUtil.error("Invalid item or count.")
            return false
        }
        val updates = linkedMapOf<Int, ItemStack>()
        var remaining = count
        val slots = 0 until Inventory.INVENTORY_SIZE
        for (slot in slots) {
            val current = inventory.getItem(slot)
            if (current.isEmpty || !ItemStack.isSameItemSameComponents(current, stack)) continue
            val added = minOf(remaining, current.maxStackSize - current.count)
            if (added <= 0) continue
            updates[slot] = current.copyWithCount(current.count + added)
            remaining -= added
            if (remaining == 0) return apply(updates)
        }
        for (offset in slots) {
            val slot = (inventory.selectedSlot + offset) % Inventory.INVENTORY_SIZE
            if (!inventory.getItem(slot).isEmpty) continue
            val added = minOf(remaining, stack.maxStackSize)
            updates[slot] = stack.copyWithCount(added)
            remaining -= added
            if (remaining == 0) return apply(updates)
        }
        ChatUtil.error("Not enough inventory space.")
        return false
    }

    private fun apply(updates: Map<Int, ItemStack>): Boolean {
        val player = mc.player ?: return false
        val gameMode = mc.gameMode ?: return false
        if (!player.connection.isFeatureEnabled(updates.values.first().item.requiredFeatures())) {
            ChatUtil.error("This item is disabled in the current world.")
            return false
        }
        for ((slot, stack) in updates) {
            val menuSlot = if (Inventory.isHotbarSlot(slot)) InventoryMenu.USE_ROW_SLOT_START + slot else slot
            gameMode.handleCreativeModeItemAdd(stack, menuSlot)
            player.inventory.setItem(slot, stack)
        }
        return true
    }
}
