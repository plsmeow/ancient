package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.combat.ServerCritState
import meow.ancient.client.util.movement.MoveUtil
import meow.ancient.event.events.PlayerTickEndEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.movement.AirStuckModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando

object CriticalsModule : Module(
    name = "Criticals",
    category = COMBAT
) {
    val modeSetting = mode("Mode", "Grim", listOf("Grim", "Packet", "UpdatedNCP", "Strict"))
    val mode by modeSetting

    private var sprintPlayer: LocalPlayer? = null
    private var restoreSprint = false

    @Commando
    fun onTickEnd(event: PlayerTickEndEvent) {
        if (!isEnabled() || mode != "Grim") return
        val player = mc.player ?: return
        if (HitAuraModule.currentTarget != null && player.hasEffect(MobEffects.SLOW_FALLING) && !player.onGround()) {
            player.fallDistance = 0.001
        }
    }

    fun isSlowFallCrit(): Boolean {
        if (!isEnabled() || mode != "Grim") return false
        val player = mc.player ?: return false
        return player.hasEffect(MobEffects.SLOW_FALLING) && !player.onGround() && player.deltaMovement.y < 0.0
    }

    fun canPrepareCrit(): Boolean {
        if (mode == "Grim") return isSlowFallCrit()
        if (!isEnabled() || !inGame || AirStuckModule.isEnabled()) return false
        val player = mc.player ?: return false
        if (!player.isAlive || player.isPassenger || player.abilities.flying || player.isFallFlying
            || player.isInWater || player.isInLava || player.onClimbable()
            || player.hasEffect(MobEffects.LEVITATION) || player.hasEffect(MobEffects.BLINDNESS)) return false
        val inWeb = MoveUtil.isInWeb()
        val slowFalling = player.hasEffect(MobEffects.SLOW_FALLING)
        return when (mode) {
            "Packet", "UpdatedNCP", "Strict" -> player.onGround() && !slowFalling && !inWeb
            else -> false
        }
    }

    fun canPrepareAttack(target: Entity): Boolean = canPrepareCrit() || MaceKillModule.canPrepareAttack(target)

    fun prepareAttack(target: Entity) {
        if (target !is LivingEntity || !target.isAlive) return
        val player = mc.player ?: return
        if (MaceKillModule.canPrepareAttack(target)) {
            stopSprint(player)
            MaceKillModule.prepareAttack(target)
            return
        }
        if (mode == "Grim" || !canPrepareCrit()) return
        stopSprint(player)
        val offsets = when (mode) {
            "Packet" -> doubleArrayOf(0.0625, 0.0)
            "UpdatedNCP" -> doubleArrayOf(0.11, 0.110001, 0.0)
            "Strict" -> doubleArrayOf(0.0625, 0.0, 0.0001, 0.0)
            else -> return
        }
        for (offset in offsets) {
            player.connection.send(ServerboundMovePlayerPacket.Pos(
                player.x, player.y + offset, player.z, false, player.horizontalCollision
            ))
        }
        player.connection.send(ServerboundClientTickEndPacket.INSTANCE)
    }

    fun finishAttack() {
        val player = sprintPlayer ?: return
        val shouldRestore = restoreSprint
        sprintPlayer = null
        restoreSprint = false
        if (player !== mc.player || !shouldRestore || !player.input.hasForwardImpulse()
            || player.isShiftKeyDown || player.isDeadOrDying) return
        player.isSprinting = true
        if (!ServerCritState.serverSprinting) {
            player.connection.send(ServerboundPlayerCommandPacket(
                player, ServerboundPlayerCommandPacket.Action.START_SPRINTING
            ))
        }
    }

    private fun stopSprint(player: LocalPlayer) {
        if (sprintPlayer != null || !player.isSprinting && !ServerCritState.serverSprinting) return
        sprintPlayer = player
        restoreSprint = player.isSprinting
        player.isSprinting = false
        if (ServerCritState.serverSprinting || restoreSprint) {
            player.connection.send(ServerboundPlayerCommandPacket(
                player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
            ))
        }
    }
}
