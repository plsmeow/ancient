package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.MaceTargetModule
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object ElytraMotionModule : Module(
    name = "Elytra Motion",
    category = MOVEMENT
) {
    private val freeze by boolean("Freeze", true)
    private val freezeDistance by number("Freeze Distance", 3.0, 0.5, 6.0, 0.1, 1, "m", isVisible = { freeze })
    private var gravityDisabled = false

    @Commando(priority = -1)
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame) return
        val player = mc.player ?: return
        val target = if (freeze && player.isFallFlying && MaceTargetModule.controlledTarget() == null) {
            HitAuraModule.currentTarget
        } else null

        val shouldFreeze = when {
            target == null -> false
            target.isFallFlying -> HitAuraModule.predictedAimPoint?.let { player.boundingBox.contains(it) } == true
            else -> player.eyePosition.closerThan(target.boundingBox.center, freezeDistance)
        }
        if (!shouldFreeze) {
            restoreGravity()
            return
        }

        player.deltaMovement = Vec3.ZERO
        if (!player.isNoGravity) {
            player.isNoGravity = true
            gravityDisabled = true
        }
    }

    override fun onDisable() = restoreGravity()

    private fun restoreGravity() {
        if (!gravityDisabled) return
        mc.player?.isNoGravity = false
        gravityDisabled = false
    }
}
