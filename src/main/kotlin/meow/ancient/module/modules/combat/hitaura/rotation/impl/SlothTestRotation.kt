package meow.ancient.module.modules.combat.hitaura.rotation.impl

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
    ): Rotation = calculateRotation(ideal, target, Int.MAX_VALUE)

    fun calculateRotation(
        ideal: Rotation,
        target: LivingEntity,
        ticksToAttack: Int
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
        return Rotation(
            ideal.yaw + direction * 40f * amplitude,
            (ideal.pitch + direction * 35f * amplitude).coerceIn(-89.5f, 89.5f)
        )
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
