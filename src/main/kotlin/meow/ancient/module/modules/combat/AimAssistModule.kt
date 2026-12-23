package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule.TargetMode
import meow.ancient.module.modules.combat.HitAuraModule.TargetPriority
import meow.ancient.module.modules.combat.hitaura.TargetSelector
import meow.ancient.module.modules.combat.hitaura.rotation.impl.NeuroRotation
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationUtil
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando
import kotlin.math.sqrt

object AimAssistModule : Module(
    name = "Aim Assist",
    category = COMBAT
) {
    private val modeSetting = mode("Mode", "Simple", listOf("Simple", "Neuro"))
    private val mode by modeSetting

    private val rangeSetting = number("Range", 4.5, 3.0, 6.0, 0.1, 1)
    private val range by rangeSetting

    private val speedSetting = number("Speed", 8.0, 1.0, 20.0, 0.5, 1, isVisible = { mode == "Simple" })
    private val speed by speedSetting

    private val fovSetting = number("FOV", 90.0, 30.0, 180.0, 5.0, 0)
    private val fov by fovSetting

    private val targetsSetting = targets("Targets")

    private val neuroSpeedSetting = number("Neuro Speed", 0.6, 0.1, 2.0, 0.05, 2, isVisible = { mode == "Neuro" })
    private val neuroSpeed by neuroSpeedSetting

    private val targetSelector = TargetSelector()
    private val neuroRotation = NeuroRotation()

    private var tickCounter = 0

    @Commando
    private fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player ?: run {
            neuroRotation.reset()
            return
        }
        if (mode != "Neuro") neuroRotation.reset()

        val target = targetSelector.updateTarget(
            range, fov.toFloat(), TargetPriority.DISTANCE, TargetMode.SWITCH,
            targetsSetting, false, true
        ) ?: run {
            neuroRotation.reset()
            return
        }

        val aimPoint = target.position().add(0.0, target.eyeHeight * 0.9, 0.0)
        val ideal = RotationUtil.getRotationToVec(aimPoint, player.eyePosition)
        val current = Rotation(player.yRot, player.xRot)
        val deltaYaw = Mth.wrapDegrees(ideal.yaw - current.yaw)
        val deltaPitch = ideal.pitch - current.pitch
        val totalAngle = sqrt(deltaYaw * deltaYaw + deltaPitch * deltaPitch)

        if (mode != "Neuro" && totalAngle < 0.5f) return

        val result = when (mode) {
            "Simple" -> calculateSimple(current, deltaYaw, deltaPitch)
            "Neuro" -> calculateNeuro(current, ideal, deltaYaw, deltaPitch, totalAngle, target)
            else -> current
        }

        player.yRot = result.yaw
        player.xRot = result.pitch
        tickCounter++
    }

    private fun calculateSimple(current: Rotation, deltaYaw: Float, deltaPitch: Float): Rotation {
        val factor = (speed / 10.0).coerceIn(0.0, 1.0).toFloat()
        return Rotation(
            current.yaw + deltaYaw * factor,
            (current.pitch + deltaPitch * factor).coerceIn(-90f, 90f)
        )
    }

    private fun calculateNeuro(
        current: Rotation,
        ideal: Rotation,
        deltaYaw: Float,
        deltaPitch: Float,
        totalAngle: Float,
        target: LivingEntity
    ): Rotation {
        return neuroRotation.calculate(
            current, ideal, deltaYaw, deltaPitch, totalAngle,
            target, neuroSpeed.toFloat(), tickCounter
        )
    }

    override fun onDisable() {
        super.onDisable()
        neuroRotation.reset()
        tickCounter = 0
        targetSelector.reset()
    }
}
