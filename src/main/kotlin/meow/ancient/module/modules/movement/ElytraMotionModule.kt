package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.MaceTargetModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object ElytraMotionModule : Module(
    name = "Elytra Motion",
    category = MOVEMENT
) {
    private val freeze by boolean("Freeze", true)
    private val freezeDistance by number("Freeze Distance", 3.0, 0.5, 6.0, 0.1, 1, "m", isVisible = { freeze })
    private val holdDistance by number("Hold Distance", 1.6, 0.5, 3.0, 0.1, 1, "m")
    private val tracking by number("Tracking", 0.65, 0.1, 1.0, 0.05, 2)
    private var gravityDisabled = false

    @Commando(priority = -1)
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame) {
            restoreGravity()
            return
        }
        val player = mc.player
        if (player == null) {
            restoreGravity()
            return
        }
        val target = targetFor(player)
        val shouldFreeze = freeze && target != null && !target.isFallFlying &&
            player.eyePosition.closerThan(target.boundingBox.center, freezeDistance)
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

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = restoreGravity()

    fun adjust(player: LocalPlayer, movement: Vec3): Vec3? {
        if (!isEnabled() || !player.isFallFlying || !player.isAlive || player.isPassenger || player.isSpectator ||
            mc.gui.screen() != null) return null
        val target = targetFor(player) ?: return null
        if (!target.isFallFlying) {
            return if (freeze && player.eyePosition.closerThan(target.boundingBox.center, freezeDistance)) Vec3.ZERO else null
        }

        val offset = target.boundingBox.center.subtract(player.boundingBox.center)
        val distance = offset.length()
        val desired = holdDistance.coerceAtMost(HitAuraModule.attackRange * 0.85)
        val error = distance - desired
        if (error >= 1.5 || ElytraBoosterModule.activeRocket(player) == null) return null

        val velocity = HitAuraModule.trackedFlightVelocity ?: target.deltaMovement
        val radial = (error * 0.45).coerceIn(-0.4, 0.6)
        val correction = if (distance > 0.001) offset.scale(radial / distance) else Vec3.ZERO
        val matched = velocity.add(correction)
        val change = matched.subtract(movement)
        val strength = tracking * (1.5 - error).coerceIn(0.25, 1.0)
        val amount = if (change.lengthSqr() * strength * strength > 0.64) 0.8 / change.length() else strength
        return movement.add(change.scale(amount))
    }

    override fun onDisable() = restoreGravity()

    private fun targetFor(player: LocalPlayer): LivingEntity? {
        if (!isEnabled() || !player.isFallFlying || !HitAuraModule.isEnabled() || !player.isAlive ||
            player.isPassenger || player.isSpectator || mc.gui.screen() != null ||
            MaceTargetModule.controlledTarget() != null) return null
        val target = HitAuraModule.currentTarget ?: return null
        return target.takeIf { it.isAlive && !it.isRemoved && it.level() === player.level() }
    }

    private fun restoreGravity() {
        if (!gravityDisabled) return
        mc.player?.isNoGravity = false
        gravityDisabled = false
    }
}
