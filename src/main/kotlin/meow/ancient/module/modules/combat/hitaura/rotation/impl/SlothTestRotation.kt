package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.world.entity.LivingEntity

class SlothTestRotation : RotationStrategy("SlothTest") {
    private var tracked: LivingEntity? = null
    private var shakeBlend = 1f
    private var positive = true

    override fun calculate(
        current: Rotation,
        ideal: Rotation,
        deltaYaw: Float,
        deltaPitch: Float,
        totalAngle: Float,
        target: LivingEntity,
        speed: Float,
        tickCounter: Int
    ): Rotation = calculateRotation(current, ideal, target, Int.MAX_VALUE, gcdEnabled = true)

    fun calculateRotation(
        current: Rotation,
        ideal: Rotation,
        target: LivingEntity,
        ticksToAttack: Int,
        gcdEnabled: Boolean
    ): Rotation {
        if (tracked !== target) {
            reset()
            tracked = target
        }
        val remaining = ticksToAttack.coerceAtLeast(0)
        val prepareAttack = remaining <= BRAKE_TICKS
        val step = (if (prepareAttack) -1f else 1f) / BRAKE_TICKS
        shakeBlend = (shakeBlend + step).coerceIn(0f, 1f)
        if (prepareAttack) shakeBlend = minOf(shakeBlend, remaining.toFloat() / BRAKE_TICKS)
        val amplitude = shakeBlend * shakeBlend * (3f - 2f * shakeBlend)
        val direction = if (positive) 1f else -1f
        positive = !positive
        val shaken = Rotation(
            ideal.yaw + direction * 40f * amplitude,
            (ideal.pitch + direction * 35f * amplitude).coerceIn(-89.5f, 89.5f)
        )
        val result = if (gcdEnabled) GCDUtil.applyGCD(shaken, current) else shaken
        return Rotation(result.yaw, result.pitch.coerceIn(-89.5f, 89.5f))
    }

    fun isReadyToAttack(target: LivingEntity): Boolean = tracked === target && shakeBlend == 0f

    override fun reset() {
        tracked = null
        shakeBlend = 1f
        positive = true
    }

    companion object {
        const val BRAKE_TICKS = 4
    }
}
