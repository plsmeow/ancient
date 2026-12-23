package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.util.rotation.Rotation

internal class HumanizedTurn(
    private val plan: HumanizedProfile.Plan,
    private val origin: Rotation,
    private val initialAim: Rotation
) {
    private var aim = initialAim
    private var tick = 0

    val finished get() = tick >= plan.tickCount

    fun canFollow(ideal: Rotation): Boolean = aim.angleTo(ideal) <= 24f

    fun follow(ideal: Rotation): Rotation {
        aim = ideal.normalizeTo(aim)
        return applyOffset(plan.tickOffset(++tick), 1f)
    }

    fun advance(ideal: Rotation): Rotation {
        aim = ideal.normalizeTo(aim)
        if (tick < plan.tickCount) tick++
        return applyOffset(plan.tickOffset(tick), tick.toFloat() / plan.tickCount)
    }

    private fun applyOffset(offset: HumanizedProfile.Offset, progress: Float): Rotation {
        return Rotation(
            origin.yaw + offset.yaw + (aim.yaw - initialAim.yaw) * progress,
            (origin.pitch + offset.pitch + (aim.pitch - initialAim.pitch) * progress).coerceIn(-90f, 90f)
        )
    }

}
