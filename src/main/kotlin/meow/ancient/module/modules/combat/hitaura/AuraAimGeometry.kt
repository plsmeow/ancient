package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.util.rotation.RayTraceUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.combat.HitAuraModule.AimPointMode
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

internal object AuraAimGeometry {
    fun point(eyes: Vec3, box: AABB, mode: AimPointMode): Vec3 = when (mode) {
        AimPointMode.NEAREST -> RotationUtil.getNearestPoint(eyes, box, 0.10)
        AimPointMode.MULTIPOINT, AimPointMode.LAZY -> RotationUtil.getMultipoint(eyes, box, 0.78)
        AimPointMode.HEAD -> Vec3(box.center.x,
            (box.minY + (box.maxY - box.minY) * 0.88).coerceAtMost(box.maxY - 0.05), box.center.z)
        AimPointMode.CHEST -> Vec3(box.center.x, box.minY + (box.maxY - box.minY) * 0.55, box.center.z)
    }

    fun insideLazyDeadZone(box: AABB, eyes: Vec3, anchorDirection: Vec3): Boolean {
        val core = AABB.ofSize(box.center, box.xsize * 0.4, box.ysize * 0.4, box.zsize * 0.4)
        val reach = eyes.distanceTo(box.center) + 1.0
        return core.contains(eyes) || core.clip(eyes, eyes.add(anchorDirection.scale(reach))).isPresent
    }

    class LazyAim(private val random: Random = Random.Default) {
        private var anchor: Vec3? = null
        private var offset: Vec3? = null
        private var heldOffset: Vec3? = null
        private var lastCenter: Vec3? = null
        private var velocity = Vec3.ZERO
        private var lastTick = -1
        var acquired = false
            private set

        fun predictEyes(eyes: Vec3, box: AABB, tick: Int): Vec3 {
            val center = box.center.subtract(eyes)
            val prior = lastCenter
            val consecutive = tick == lastTick + 1
            lastCenter = center
            lastTick = tick
            if (!consecutive || prior == null || center.distanceToSqr(prior) > 1.0) {
                velocity = Vec3.ZERO
                return eyes
            }
            val motion = center.subtract(prior)
            velocity = if (motion.dot(velocity) <= 0.0) motion else velocity.lerp(motion, 0.75)
            val lead = (center.horizontalDistance() / (box.xsize * 3.5)).coerceAtMost(1.0)
            return eyes.subtract(velocity.x * 0.9 * lead, motion.y * 0.85 * lead, velocity.z * 0.9 * lead)
        }

        fun reset() {
            anchor = null
            offset = null
            heldOffset = null
            lastCenter = null
            acquired = false
        }

        inline fun select(
            eyes: Vec3, box: AABB, current: Rotation, onTarget: Boolean, tolerance: Float,
            keepMovingPoint: Boolean = false, resolve: (Vec3) -> Vec3
        ): Vec3? {
            if (onTarget) acquired = true
            val direction = box.center.subtract(eyes).normalize()
            val previous = anchor
            if (onTarget && offset == null && (previous == null || insideLazyDeadZone(box, eyes, previous))) {
                if (previous == null) anchor = direction
                heldOffset = null
                return null
            }
            val sample = offset ?: heldOffset ?: Vec3(
                random.nextDouble(0.15, 0.85), random.nextDouble(0.15, 0.85), random.nextDouble(0.15, 0.85)
            )
            offset = sample
            val preferred = pointAt(box, sample)
            val point = if (keepMovingPoint && acquired) {
                val distance = preferred.subtract(eyes).horizontalDistance()
                val height = eyes.y - distance * tan(Math.toRadians(current.pitch.toDouble()))
                val y = height.coerceIn(box.minY, box.maxY)
                resolve(Vec3(preferred.x, y + (preferred.y - y) * 0.07, preferred.z))
            } else resolve(preferred)
            if (!onTarget) return point
            val ideal = RotationUtil.getRotationToVec(point, eyes).normalizeTo(current)
            val pitchWeight = if (keepMovingPoint) 3f else 1f
            if (hypot(ideal.yaw - current.yaw, (ideal.pitch - current.pitch) * pitchWeight) > tolerance) return point
            anchor = direction
            offset = null
            heldOffset = if (keepMovingPoint) sample else null
            return null
        }
    }

    fun lazyRange(box: AABB, eyes: Vec3, reach: Double, range: Double): Double =
        if (box.distanceToSqr(eyes) <= reach * reach) minOf(reach, range) else range

    fun trackLazy(box: AABB, eyes: Vec3, current: Rotation, desired: Rotation, onTarget: Boolean,
                  lazyAim: LazyAim, range: Double): Rotation {
        val center = box.center.subtract(eyes)
        val distance = center.horizontalDistance()
        val bearing = RotationUtil.getRotationToVec(box.center, eyes).normalizeTo(current).yaw
        val width = Math.toDegrees(atan2(box.xsize * 0.35, distance)).toFloat()
        val gap = abs(bearing - current.yaw) - width
        val catchUpRange = if (lazyAim.acquired) 14f else 0f
        if (!onTarget && gap > catchUpRange) return desired
        val yaw = if (onTarget) desired.yaw else desired.yaw.coerceIn(bearing - width, bearing + width)
        val padding = minOf(box.ysize * 0.1, distance * 0.08)
        val top = Math.toDegrees(atan2(eyes.y - box.maxY + padding, distance)).toFloat()
        val bottom = Math.toDegrees(atan2(eyes.y - box.minY - padding, distance)).toFloat()
        val error = desired.pitch.coerceIn(top, bottom) - current.pitch
        val limit = 6f + (abs(error) - 12f).coerceIn(0f, 20f) * 0.12f
        val adjusted = Rotation(yaw, current.pitch + error.coerceIn(-limit, limit))
        if (distance < range - box.xsize || RayTraceUtil.hitBox(box, adjusted, eyes, range) != null) return adjusted
        val nearest = RotationUtil.getNearestPoint(eyes, box, 0.04)
        val goal = RotationUtil.getRotationToVec(nearest, eyes).normalizeTo(adjusted)
        val pitchStep = (goal.pitch - current.pitch).coerceIn(-limit, limit)
        return Rotation(goal.yaw.coerceIn(adjusted.yaw - 5f, adjusted.yaw + 5f), current.pitch + pitchStep)
    }

    class Approach(private val box: AABB, eyes: Vec3, motion: Vec3, private val reach: Double) {
        private val direction = box.center.subtract(eyes).multiply(1.0, 0.0, 1.0).normalize()
        private val velocity = motion.multiply(1.0, 0.0, 1.0).add(direction.scale(0.13))
        private val nextEyes = eyes.add(velocity)
        private val distance = sqrt(box.distanceToSqr(eyes))
        private val ticks = ceil((distance - reach) / velocity.dot(direction).coerceAtLeast(0.13)).coerceAtLeast(1.0)

        fun canHold(rotation: Rotation): Boolean =
            box.distanceToSqr(nextEyes) > reach * reach || RayTraceUtil.hitBox(box, rotation, nextEyes, reach) != null

        fun preferred(point: Vec3): Vec3 {
            if (distance < reach - 0.5) return point
            val height = nextEyes.y.coerceIn(box.minY + box.ysize * 0.1, box.maxY - box.ysize * 0.1)
            return Vec3(box.center.x, height, box.center.z)
        }

        fun adjust(current: Rotation, desired: Rotation, point: Vec3, preserveGesture: Boolean): Rotation {
            if (box.contains(nextEyes) || RayTraceUtil.hitBox(box, desired, nextEyes, reach) != null) return desired
            val goal = RotationUtil.getRotationToVec(point, nextEyes).normalizeTo(current)
            val angle = current.angleTo(goal)
            if (angle < 0.01f) return current
            val required = if (preserveGesture) (angle - 30f * (ticks.toFloat() - 1f)).coerceIn(0f, 40f)
                else minOf(40f, angle / ticks.toFloat())
            if (required == 0f || desired.angleTo(goal) <= angle - required) return desired
            if (required == angle) return goal
            val x = (goal.yaw - current.yaw) / angle
            val y = (goal.pitch - current.pitch) / angle
            val across = if (preserveGesture) {
                val step = current.deltaTo(desired)
                (x * step.pitch - y * step.yaw).coerceIn(-6f, 6f)
            } else 0f
            val forward = minOf(required, sqrt(40f * 40f - across * across))
            return Rotation(current.yaw + x * forward - y * across,
                (current.pitch + y * forward + x * across).coerceIn(-90f, 90f))
        }
    }

    fun pointAt(box: AABB, offset: Vec3): Vec3 = Vec3(
        box.minX + box.xsize * offset.x,
        box.minY + box.ysize * offset.y,
        box.minZ + box.zsize * offset.z
    )
}
