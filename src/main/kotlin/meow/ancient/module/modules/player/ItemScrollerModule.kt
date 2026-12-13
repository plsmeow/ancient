package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.inventory.Slot
import java.util.BitSet

object ItemScrollerModule : Module("ItemScroller", PLAYER) {
    private val visited = BitSet()
    private var depositing: Boolean? = null

    override fun onDisable() = resetGesture()

    fun resetGesture() {
        visited.clear()
        depositing = null
    }

    fun onHover(screen: AbstractContainerScreen<*>, slot: Slot?) {
        if (!isEnabled()) return
        if (!mc.hasShiftDown()) return resetGesture()
        if (slot == null || visited[slot.index] || !slot.hasItem()) return
        val player = screen.storagePlayer() ?: return
        val deposit = slot.container === player.inventory
        if (depositing != null && depositing != deposit) return
        visited.set(slot.index)
        if (!screen.menu.tryQuickMove(player, slot)) return
        depositing = deposit
        if (deposit) ChestStealerModule.onDeposit()
    }
}
