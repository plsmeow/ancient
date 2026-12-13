package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.InventoryAutomation
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.projectile.FishingHook
import net.minecraft.world.item.Items
import sweetie.evaware.flora.api.Commando

object AutoFishModule : Module("AutoFish", PLAYER) {
    private val recastDelay by number("Recast Delay", 10.0, 1.0, 60.0, 1.0, 0, unit = "t")
    private var reeledHook: FishingHook? = null
    private var recastHand = InteractionHand.MAIN_HAND
    private var recastTick = 0

    private fun reset() {
        reeledHook = null
    }

    override fun onDisable() = reset()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player ?: return reset()
        val hook = player.fishing
        val pending = reeledHook
        val hand = if (hook != null) {
            if (hook === pending && hook.biting) return
            reset()
            if (!hook.biting || hook.isRemoved || hook.playerOwner !== player) return
            when {
                player.mainHandItem.`is`(Items.FISHING_ROD) -> InteractionHand.MAIN_HAND
                player.offhandItem.`is`(Items.FISHING_ROD) -> InteractionHand.OFF_HAND
                else -> return
            }
        } else {
            if (pending == null) return
            if (pending.playerOwner !== player || !player.getItemInHand(recastHand).`is`(Items.FISHING_ROD)
                || mc.options.keyUse.isDown || !player.isAlive || player.isSpectator) return reset()
            if (player.tickCount < recastTick) return
            recastHand
        }

        val gameMode = mc.gameMode ?: return
        if (!InventoryAutomation.available() || InventoryAutomation.busy() || player.isHandsBusy || gameMode.isDestroying) return
        val rod = player.getItemInHand(hand)
        if (player.cooldowns.isOnCooldown(rod)) return
        val animation = rod.interactAnimation
        val result = gameMode.useItem(player, hand)
        if (result !is InteractionResult.Success) return
        if (result.swingSource() == InteractionResult.SwingSource.PREDICTED) player.swing(hand, animation, false)
        player.itemUsed(hand)

        reeledHook = hook
        if (hook != null) {
            recastHand = hand
            recastTick = player.tickCount + recastDelay.toInt()
        }
    }
}
