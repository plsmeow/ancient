package meow.ancient.module.modules.combat.hitaura

import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.sqrt

internal class ElytraAim {
    private var tracked: LivingEntity? = null
    private var lastTick = 0
    private var lastCenter = Vec3.ZERO
    private var lastOffset = Vec3.ZERO
    var velocity: Vec3 = Vec3.ZERO
        private set
    private var lastHurtTime = 0
    private var exchangeUntil = 0
    private var orbitUntil = 0
    private var confidence = 0.0

    fun reset() {
        tracked = null
    }

    fun point(player: LocalPlayer, target: LivingEntity, reach: Double, ticks: Double): Vec3 {
        val center = target.boundingBox.center
        val offset = center.subtract(player.eyePosition)
        val tick = player.tickCount
        val consecutive = tracked === target && tick == lastTick + 1
        val step = center.subtract(lastCenter)
        val previousOffset = lastOffset
        tracked = target
        lastTick = tick
        lastCenter = center
        lastOffset = offset

        val discontinuity = !consecutive || step.lengthSqr() > 36.0
        if (discontinuity) exchangeUntil = tick
        if (player.hurtTime > lastHurtTime && offset.lengthSqr() <= (reach + 1.0) * (reach + 1.0)) {
            exchangeUntil = tick + 10
        }
        lastHurtTime = player.hurtTime
        val reported = target.deltaMovement
        val reportedValid = reported.x.isFinite() && reported.y.isFinite() && reported.z.isFinite()
            && reported.lengthSqr() >= 0.0009
        val observedValid = !discontinuity && step.lengthSqr() >= 0.0009
        val sample = when {
            observedValid -> step
            reportedValid -> reported
            else -> Vec3.ZERO
        }
        val previousVelocity = velocity
        val direction = alignment(previousVelocity, sample)
        val turning = observedValid && direction < 0.94
        velocity = when {
            sample == Vec3.ZERO -> Vec3.ZERO
            discontinuity || turning || previousVelocity == Vec3.ZERO -> sample
            observedValid -> previousVelocity.lerp(sample, 0.35)
            else -> sample
        }
        if (discontinuity) {
            orbitUntil = tick
            confidence = 0.0
        }

        val distance = offset.length()
        val gap = distance - reach - 0.6
        val closing = previousOffset.length() - distance
        if (turning) orbitUntil = tick + 3
        if (ticks <= 0.0 || direction < 0.0 || velocity.lengthSqr() < 0.01) {
            confidence = 0.0
            return center
        }

        val clearance = (gap - closing.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val orbiting = tick <= orbitUntil
        val exchanging = tick < exchangeUntil
        val weight = when {
            orbiting -> 0.45
            exchanging -> 0.8
            else -> 0.8 + 0.2 * (clearance / 8.0).coerceAtMost(1.0)
        }
        confidence = if (discontinuity) weight else minOf(weight, confidence + 0.2)
        val lead = ticks.coerceIn(0.0, 10.0) * confidence
        val maxOffset = when {
            orbiting -> 1.2
            exchanging -> 5.0
            else -> 8.0
        }
        val maxLead = maxOffset / velocity.length()
        return center.add(velocity.scale(minOf(lead, maxLead)))
    }

    private fun alignment(a: Vec3, b: Vec3): Double {
        val product = a.lengthSqr() * b.lengthSqr()
        return if (product < 1.0e-12) 1.0 else a.dot(b) / sqrt(product)
    }
}
