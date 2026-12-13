package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

object ChestStealerModule : Module("ChestStealer", PLAYER) {
    private val delay by number("Delay", 100.0, 0.0, 1000.0, 50.0, 0, unit = "ms")
    private val autoClose by boolean("Auto Close", true)
    private var next = 0L
    private var deposited = false

    override fun onDisable() = resetContainer()

    fun resetContainer() {
        next = 0L
        deposited = false
    }

    internal fun onDeposit() {
        if (isEnabled()) deposited = true
    }

    fun onContainerTick(screen: AbstractContainerScreen<*>) {
        if (!isEnabled() || deposited || ItemScrollerModule.isEnabled() && mc.hasShiftDown()) return
        val now = System.nanoTime()
        if (now < next) return
        val player = screen.storagePlayer() ?: return
        val menu = screen.menu
        if (menu.stateId == 0) return
        for (index in 0 until menu.storageSize) {
            if (!menu.tryQuickMove(player, menu.slots[index])) continue
            next = now + (delay * 1e6).toLong()
            return
        }
        if (autoClose) screen.onClose()
    }
}
