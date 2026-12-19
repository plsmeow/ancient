package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

class HumanizedRotation : RotationStrategy("Humanized") {
    private class Gesture(val target: LivingEntity, val turn: HumanizedTurn, var lastTick: Int)
    private var previousTick: Rotation? = null
    private var smoothedYaw = 0f
    private var smoothedPitch = 0f
    private var smoothing = false

    private var profile: HumanizedProfile? = null
    private var warnedAbout: HumanizedProfileCache.Snapshot? = null
    private var gesture: Gesture? = null
    private var cameraGesture: Gesture? = null
    private var completedCamera: Gesture? = null

    fun prepare(): Boolean {
        val snapshot = HumanizedProfileCache.snapshot ?: return false
        if (profile !== snapshot.profile) {
            clearGesture()
            profile = snapshot.profile
        }
        if (snapshot.error != null && snapshot !== warnedAbout) {
            warnedAbout = snapshot
            ChatUtil.error("Humanized: ${snapshot.error}")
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
        previousTick = null
        gesture = null
        cameraGesture = null
        completedCamera = null
    }

    internal fun aimCamera(current: Rotation, ideal: Rotation, target: LivingEntity) {
        val tick = mc.player?.tickCount ?: return
        gesture = null
        val active = cameraGesture
        if (active != null && active.target === target && tick - active.lastTick in 0..1) {
            active.lastTick = tick
            active.turn.updateAim(ideal)
            return
        }
        val previous = completedCamera?.takeIf { it.target === target && tick - it.lastTick in 0..1 }
        completedCamera = null
        val goal = ideal.normalizeTo(current)
        cameraGesture = if (current.angleTo(goal) <= 0.01f) null else profile?.let {
            val plan = it.plan(goal.yaw - current.yaw, goal.pitch - current.pitch, previous?.turn?.exitMotion())
            Gesture(target, HumanizedTurn(plan, current, goal), tick)
        }
    }

    internal fun cameraFrame(tick: Int): Rotation? {
        val active = cameraGesture ?: return null
        if (tick - active.lastTick !in 0..1 || !active.target.isAlive || active.target.isRemoved) {
            clearGesture()
            return null
        }
        val now = System.nanoTime()
        val result = active.turn.frame(now)
        if (active.turn.ended(now)) {
            completedCamera = active
            cameraGesture = null
        }
        return result
    }

    internal fun createTurn(current: Rotation, ideal: Rotation): HumanizedTurn? {
        val model = profile ?: return null
        val goal = ideal.normalizeTo(current)
        return HumanizedTurn(model.tickPlan(goal.yaw - current.yaw, goal.pitch - current.pitch), current, goal)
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
        cameraGesture = null
        completedCamera = null
        val active = gesture?.takeIf { it.target === target && tick - it.lastTick in 0..1 }
        if (active?.lastTick == tick) return current
        val near = (1f - totalAngle / 6f).coerceIn(0f, 1f)
        val swayWeight = near * near * (3f - 2f * near)
        val swayYaw = (sin(tick * 0.31f) * 0.75f + sin(tick * 0.17f + 1.1f) * 0.25f) * swayWeight
        val swayPitch = sin(tick * 0.23f + 0.6f) * 0.22f * swayWeight
        val aim = Rotation(
            Mth.wrapDegrees(ideal.yaw + swayYaw),
            (ideal.pitch + swayPitch).coerceIn(-90f, 90f)
        ).normalizeTo(current)
        val aimYaw = Mth.wrapDegrees(aim.yaw - current.yaw)
        val aimPitch = aim.pitch - current.pitch
        val aimAngle = hypot(aimYaw, aimPitch)
        val next = if (active != null && !active.turn.finished) {
            active
        } else {
            if (aimAngle <= 0.01f) {
                clearGestureState()
                return smooth(current, current)
            }
            val previous = previousTick?.takeIf { active != null }?.let {
                val last = current.normalizeTo(it)
                HumanizedProfile.Offset(last.yaw - it.yaw, last.pitch - it.pitch)
            }
            val turn = HumanizedTurn(model.tickPlan(aimYaw, aimPitch, previous), current, aim)
            Gesture(target, turn, tick).also { gesture = it }
        }
        previousTick = current
        next.lastTick = tick
        return smooth(current, next.turn.advance(aim))
    }

    private fun smooth(current: Rotation, desired: Rotation): Rotation {
        val rawYaw = Mth.wrapDegrees(desired.yaw - current.yaw)
        val rawPitch = desired.pitch - current.pitch
        if (!smoothing) {
            smoothedYaw = rawYaw * SMOOTH_ALPHA
            smoothedPitch = rawPitch * SMOOTH_ALPHA
            smoothing = true
        } else {
            smoothedYaw += (rawYaw - smoothedYaw) * SMOOTH_ALPHA
            smoothedPitch += (rawPitch - smoothedPitch) * SMOOTH_ALPHA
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
        private const val SMOOTH_ALPHA = 0.6f
        private const val SETTLE_EPSILON = 0.001f
    }
}
