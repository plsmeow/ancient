package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.combat.ServerCritState
import meow.ancient.module.modules.combat.HitAuraModule.SprintResetMode
import meow.ancient.module.modules.movement.InventoryMoveModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket

class SprintResetProcessor {
    private var owner: LocalPlayer? = null
    private var mode = SprintResetMode.OFF
    private var restoreSprint = false
    private var releaseOnUpdate = false

    fun isResettingSprint(): Boolean = owner != null && owner === mc.player

    fun reset() {
        val player = owner
        val resume = restoreSprint
        owner = null
        mode = SprintResetMode.OFF
        restoreSprint = false
        releaseOnUpdate = false
        if (resume && player != null && player === mc.player && player.connection.connection.isConnected &&
            !player.isDeadOrDying && player.input.hasForwardImpulse() && !player.isUsingItem &&
            !player.isShiftKeyDown && !InventoryMoveModule.shouldPreventSprint()) {
            player.isSprinting = true
        }
    }

    fun prepareAttack(mode: SprintResetMode, readyNextMovement: Boolean) {
        if (this.mode != mode) reset()
        val player = mc.player
        if (!readyNextMovement || player == null || player.isInLiquid || player.isSwimming ||
            mode == SprintResetMode.OFF || mode == SprintResetMode.PACKET) {
            cancelPreparation()
            return
        }
        hold(player, mode)
    }

    private fun hold(player: LocalPlayer, mode: SprintResetMode) {
        owner = player
        this.mode = mode
        restoreSprint = restoreSprint || player.isSprinting
        player.isSprinting = false
    }

    fun cancelPreparation() {
        if (!releaseOnUpdate && owner != null) reset()
    }

    fun onPreMovement() {
        val player = owner ?: return
        if (player !== mc.player) return reset()
        player.isSprinting = false
        if (mode == SprintResetMode.LB) stopServerSprint(player)
    }

    fun preAttack(mode: SprintResetMode): Boolean {
        val player = mc.player ?: return false
        if (mode == SprintResetMode.OFF || player.isSwimming || player.isInLiquid) return true
        hold(player, mode)
        if (mode == SprintResetMode.PACKET) return stopServerSprint(player)
        return AttackTiming.sprintReady(player.isSprinting, ServerCritState.serverSprinting,
            ServerCritState.serverMovementSprinting)
    }

    fun postAttack(executed: Boolean) {
        if (owner == null) return
        if (mode == SprintResetMode.PACKET) reset()
        else if (executed) releaseOnUpdate = true
    }

    fun onUpdate() {
        if (owner != null && (owner !== mc.player || releaseOnUpdate)) reset()
    }

    private fun stopServerSprint(player: LocalPlayer): Boolean {
        if (ServerCritState.serverSprinting) {
            player.connection.send(ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING))
            if (ServerCritState.serverSprinting) return false
        }
        player.wasSprinting = false
        return true
    }
}
