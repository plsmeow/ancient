package meow.ancient.client.util.combat

import meow.ancient.module.modules.movement.FlightModule
import meow.ancient.module.modules.combat.hitaura.AttackTiming
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.effect.MobEffects

object CritTimings {
    private val blockingEffects = arrayOf(MobEffects.LEVITATION, MobEffects.BLINDNESS, MobEffects.SLOW_FALLING)

    // Item use is gated by MultiActions. Treating it as a crit blocker would allow normal hits.
    fun isCritBlocked(player: LocalPlayer): Boolean =
        player.isInLiquid
            || player.isPassenger
            || player.onClimbable()
            || player.isNoGravity
            || player.abilities.flying
            || player.isAutoSpinAttack
            || player.isMobilityRestricted
            || blockingEffects.any(player::hasEffect)
            || FlightModule.isEnabled()

    fun critNow(player: LocalPlayer, sprintWillStop: Boolean): Boolean {
        if (isCritBlocked(player) || player.onGround() || player.deltaMovement.y >= 0.0) return false
        val sprinting = ServerCritState.serverSprinting || player.isSprinting
        if (player.isFallFlying) {
            return ServerCritState.glidingDown && !ServerCritState.serverOnGround &&
                (sprintWillStop || !sprinting) && player.getAttackStrengthScale(0.5f) > 0.9f
        }
        return player.fallDistance > 0.0 && AttackTiming.fallingCrit(ServerCritState.serverFallDistance,
            ServerCritState.serverOnGround, sprinting, sprintWillStop)
    }

    fun shouldStopSprinting(player: LocalPlayer, willClickNextTick: Boolean): Boolean {
        if (!willClickNextTick) return false
        if (isCritBlocked(player)) return false
        return !player.onGround() && player.deltaMovement.y <= 0.0
    }
}
