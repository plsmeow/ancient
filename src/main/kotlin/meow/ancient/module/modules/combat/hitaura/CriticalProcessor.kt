package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.combat.CritTimings
import meow.ancient.client.util.combat.ServerCritState
import meow.ancient.module.modules.combat.CriticalsModule
import meow.ancient.module.modules.combat.HitAuraModule.SprintResetMode
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity

class CriticalProcessor(private val thunderHackTiming: Boolean = false) {
    fun reset() {}

    fun isReadyForAttack(
        onlyCrits: Boolean,
        smartCrits: Boolean,
        sprintResetMode: SprintResetMode = SprintResetMode.OFF,
        smashReady: Boolean = false,
        target: LivingEntity? = null
    ): Boolean {
        if (smashReady || !onlyCrits || target != null && CriticalsModule.canPrepareAttack(target)) return true
        val player = mc.player ?: return false
        if (!requiresCritical(player, onlyCrits, smartCrits, smashReady)) return true
        return CritTimings.critNow(player, sprintResetMode != SprintResetMode.OFF)
    }

    fun shouldPrepareAttack(
        onlyCrits: Boolean,
        smartCrits: Boolean,
        smashReady: Boolean = false,
        target: LivingEntity? = null
    ): Boolean {
        if (smashReady || !onlyCrits || target != null && CriticalsModule.canPrepareAttack(target)) return true
        val player = mc.player ?: return false
        if (!requiresCritical(player, onlyCrits, smartCrits, smashReady)) return true
        return ThunderHackTiming.canPrepareCrit(player.onGround(), isJumping(player))
    }

    private fun isJumping(player: LocalPlayer): Boolean =
        mc.options.keyJump.isDown || player.input.keyPresses.jump()

    private fun requiresCritical(player: LocalPlayer, onlyCrits: Boolean, smartCrits: Boolean, smash: Boolean): Boolean {
        val blocked = CritTimings.isCritBlocked(player)
        if (player.isFallFlying) {
            return onlyCrits && !smash && (!smartCrits || !blocked && player.deltaMovement.y < 0.0)
        }
        val jump = isJumping(player)
        if (thunderHackTiming) return ThunderHackTiming.requiresCrit(onlyCrits, smartCrits, smash, blocked, jump)
        return AttackTiming.requiresCrit(onlyCrits, smartCrits, smash, blocked, player.onGround(), jump,
            ServerCritState.serverOnGround)
    }

    fun shouldPrepareSprintReset(onlyCrits: Boolean, smartCrits: Boolean, smash: Boolean): Boolean {
        val player = mc.player ?: return false
        return !requiresCritical(player, onlyCrits, smartCrits, smash)
            || CritTimings.shouldStopSprinting(player, willClickNextTick = true)
    }
}
