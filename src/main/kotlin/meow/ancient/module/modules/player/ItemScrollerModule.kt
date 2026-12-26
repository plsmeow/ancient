package meow.ancient.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.client.listener.listeners.InputListener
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
        if (!isEnabled() || !mc.hasShiftDown() || !InputListener.isMouseButtonDown(InputConstants.MOUSE_BUTTON_LEFT)) {
            resetGesture()
            return
        }
        if (slot == null || visited[slot.index] || !slot.hasItem()) return
        val player = screen.storagePlayer(allowLeftDrag = true) ?: return
        val deposit = slot.container === player.inventory
        if (depositing != null && depositing != deposit) return
        if (!screen.menu.tryQuickMove(player, slot)) return
        visited.set(slot.index)
        depositing = deposit
        if (deposit) ChestStealerModule.onDeposit()
    }
}
