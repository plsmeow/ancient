package meow.ancient.module.modules.movement

import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal object GrimElytraBoost {
    private const val ACCELERATION = 0.8
    private const val CLIMB_DRAG = 0.0231

    fun movement(glide: Vec3, look: Vec3, yaw: Float): Vec3 {
        val offset = abs(yaw % 45f)
        val bonus = if (min(offset, 45f - offset) <= 5f) 0.05 else 0.0
        val limit = bonus + when {
            look.y >= 0.5 -> 1.58
            look.y < 0.0 -> 1.49
            else -> 1.57
        }
        val vertical = accelerate(glide.y, look.y, limit)
        return Vec3(
            accelerate(glide.x, look.x, limit),
            if (look.y > 0.0 && vertical >= limit) vertical - CLIMB_DRAG else vertical,
            accelerate(glide.z, look.z, limit)
        )
    }

    private fun accelerate(speed: Double, direction: Double, limit: Double): Double {
        val target = (direction * 2.0).coerceIn(-1.0, 1.0) * limit
        val next = speed + direction * ACCELERATION
        return if (direction > 0.0) max(speed, min(next, target)) else min(speed, max(next, target))
    }
}
