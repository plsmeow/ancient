package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

class HumanizedRotation(private val wholeGesture: Boolean = false) :
    RotationStrategy(if (wholeGesture) "Humanize V2" else "Humanized") {
    private class Gesture(val turn: HumanizedTurn, var lastTick: Int)
    private var trackedTarget: LivingEntity? = null
    private var previousTick: Rotation? = null
    private var smoothedYaw = 0f
    private var smoothedPitch = 0f
    private var smoothing = false

    private var profile: HumanizedProfile? = null
    private var warnedAbout: HumanizedProfileCache.Snapshot? = null
    private var gesture: Gesture? = null

    fun prepare(): Boolean {
        val snapshot = HumanizedProfileCache.snapshot ?: return false
        if (profile !== snapshot.profile) {
            clearGesture()
            profile = snapshot.profile
        }
        if (snapshot.error != null && snapshot !== warnedAbout) {
            warnedAbout = snapshot
            ChatUtil.error("$name: ${snapshot.error}")
        }
        return profile != null
    }

    override fun reset() {
        clearGesture()
        profile = null
        warnedAbout = null
    }

    fun clearGesture() {
        clearGestureState()
        smoothing = false
        smoothedYaw = 0f
        smoothedPitch = 0f
    }

    private fun clearGestureState() {
        trackedTarget = null
        previousTick = null
        gesture = null
    }

    internal fun createTurn(current: Rotation, ideal: Rotation): HumanizedTurn? {
        val model = profile ?: return null
        val goal = ideal.normalizeTo(current)
        val plan = model.tickPlan(goal.yaw - current.yaw, goal.pitch - current.pitch, wholeGesture = wholeGesture)
        return HumanizedTurn(plan, current, goal)
    }

    override fun calculate(
        current: Rotation,
        ideal: Rotation,
        deltaYaw: Float,
        deltaPitch: Float,
        totalAngle: Float,
        target: LivingEntity,
        speed: Float,
        tickCounter: Int
    ): Rotation {
        val model = profile ?: return current
        val tick = mc.player?.tickCount ?: return current
        if (trackedTarget !== target) clearGestureState()
        trackedTarget = target
        if (wholeGesture) return step(model, current, ideal, totalAngle, tick)
        val aim = swayedAim(current, ideal, totalAngle, tick, HitAuraModule.humanizedSwayRange.toFloat(),
            HitAuraModule.humanizedSwayFrequency.toFloat(), HitAuraModule.humanizedYawSway.toFloat(),
            HitAuraModule.humanizedPitchSway.toFloat())
        return step(model, current, aim, totalAngle, tick, HitAuraModule.humanizedSmoothing.toFloat())
    }

    internal fun step(model: HumanizedProfile, current: Rotation, ideal: Rotation, totalAngle: Float, tick: Int,
                      smoothingFactor: Float = 1f): Rotation {
        val active = gesture?.takeIf { tick - it.lastTick in 0..1 }
        if (active?.lastTick == tick) return current
        if (wholeGesture && totalAngle <= 0.01f) {
            clearGestureState()
            return current
        }
        val aim = ideal.normalizeTo(current)
        val aimYaw = Mth.wrapDegrees(aim.yaw - current.yaw)
        val aimPitch = aim.pitch - current.pitch
        val aimAngle = hypot(aimYaw, aimPitch)
        val next = if (active != null && !active.turn.finished && (!wholeGesture || active.turn.canFollow(aim))) {
            active
        } else {
            if (aimAngle <= 0.01f) {
                clearGestureState()
                return smooth(current, current, smoothingFactor)
            }
            val previous = previousTick?.takeIf { active != null }?.let {
                val last = current.normalizeTo(it)
                HumanizedProfile.Offset(last.yaw - it.yaw, last.pitch - it.pitch)
            }
            val turn = HumanizedTurn(model.tickPlan(aimYaw, aimPitch, previous, wholeGesture), current, aim)
            Gesture(turn, tick).also { gesture = it }
        }
        previousTick = current
        next.lastTick = tick
        if (!wholeGesture) return smooth(current, next.turn.advance(aim), smoothingFactor)
        val desired = next.turn.follow(aim).normalizeTo(current)
        val yaw = desired.yaw - current.yaw
        val pitch = desired.pitch - current.pitch
        val distance = hypot(yaw, pitch)
        if (distance <= 0.01f) return current
        val maxStep = 24f + (abs(yaw) - 24f).coerceIn(0f, 36f) / 3f
        val scale = minOf(1f, maxStep / distance, (aimAngle + 1f) / distance)
        return Rotation(current.yaw + yaw * scale, current.pitch + pitch * scale)
    }

    internal fun swayedAim(current: Rotation, ideal: Rotation, totalAngle: Float, tick: Int,
                           range: Float, frequency: Float, yawSway: Float, pitchSway: Float): Rotation {
        val near = (1f - totalAngle / range).coerceIn(0f, 1f)
        val swayWeight = near * near * (3f - 2f * near)
        val phase = tick * frequency
        val swayYaw = (sin(phase * 0.31f) * 0.75f + sin(phase * 0.17f + 1.1f) * 0.25f) * yawSway * swayWeight
        val swayPitch = sin(phase * 0.23f + 0.6f) * pitchSway * swayWeight
        return Rotation(
            Mth.wrapDegrees(ideal.yaw + swayYaw),
            (ideal.pitch + swayPitch).coerceIn(-90f, 90f)
        ).normalizeTo(current)
    }

    private fun smooth(current: Rotation, desired: Rotation, alpha: Float): Rotation {
        val rawYaw = Mth.wrapDegrees(desired.yaw - current.yaw)
        val rawPitch = desired.pitch - current.pitch
        if (!smoothing) {
            smoothedYaw = rawYaw * alpha
            smoothedPitch = rawPitch * alpha
            smoothing = true
        } else {
            smoothedYaw += (rawYaw - smoothedYaw) * alpha
            smoothedPitch += (rawPitch - smoothedPitch) * alpha
        }
        if (abs(rawYaw) < SETTLE_EPSILON && abs(rawPitch) < SETTLE_EPSILON &&
            hypot(smoothedYaw, smoothedPitch) < SETTLE_EPSILON
        ) {
            smoothing = false
            smoothedYaw = 0f
            smoothedPitch = 0f
            return current
        }
        return Rotation(
            Mth.wrapDegrees(current.yaw + smoothedYaw),
            (current.pitch + smoothedPitch).coerceIn(-90f, 90f)
        )
    }

    private companion object {
        private const val SETTLE_EPSILON = 0.001f
    }
}
