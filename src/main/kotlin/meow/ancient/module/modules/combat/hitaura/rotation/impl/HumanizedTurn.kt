package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.util.rotation.Rotation

internal class HumanizedTurn(
    private val plan: HumanizedProfile.Plan,
    private val origin: Rotation,
    private val initialAim: Rotation,
    private val startedAt: Long = System.nanoTime()
) {
    private var aim = initialAim
    private var tick = 0

    val finished get() = tick >= plan.tickCount

    fun exitMotion(): HumanizedProfile.Offset = plan.exitMotion()

    fun advance(ideal: Rotation): Rotation {
        updateAim(ideal)
        if (tick < plan.tickCount) tick++
        return applyOffset(plan.tickOffset(tick), tick.toFloat() / plan.tickCount)
    }

    fun updateAim(ideal: Rotation) {
        aim = ideal.normalizeTo(aim)
    }

    fun frame(now: Long): Rotation {
        val elapsed = now - startedAt
        if (elapsed >= plan.durationNs) return aim
        return applyOffset(plan.sampleAt(elapsed), (elapsed.toDouble() / plan.durationNs).toFloat().coerceIn(0f, 1f))
    }

    fun ended(now: Long): Boolean = now - startedAt >= plan.durationNs

    private fun applyOffset(offset: HumanizedProfile.Offset, progress: Float): Rotation {
        return Rotation(
            origin.yaw + offset.yaw + (aim.yaw - initialAim.yaw) * progress,
            (origin.pitch + offset.pitch + (aim.pitch - initialAim.pitch) * progress).coerceIn(-90f, 90f)
        )
    }

}
