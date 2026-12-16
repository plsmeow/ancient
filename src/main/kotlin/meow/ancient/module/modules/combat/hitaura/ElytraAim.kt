package meow.ancient.module.modules.combat.hitaura

import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.WeakHashMap

internal class ElytraAim {
    data class Prediction(val point: Vec3, val box: AABB)

    private val lastSwing = WeakHashMap<LivingEntity, Long>()
    private var resumeAt = 0L

    fun recordSwing(target: LivingEntity) {
        lastSwing[target] = System.currentTimeMillis()
    }

    fun reset() {
        lastSwing.clear()
        resumeAt = 0L
    }

    fun canPredict(player: LocalPlayer, target: LivingEntity): Boolean {
        val now = System.currentTimeMillis()
        val swing = lastSwing[target]
        if (player.hurtTime > 0 && swing != null && now - swing < PAUSE_MS) {
            resumeAt = now + PAUSE_MS
        }
        return now >= resumeAt
    }

    fun predict(player: LocalPlayer, target: LivingEntity, overtakeDistance: Double): Prediction {
        val height = target.bbHeight.toDouble()
        val verticalOffset = (target.y - height).coerceIn(0.0, height / 2.0)
        val point = target.position().add(0.0, verticalOffset, 0.0)
        val offset = if (canPredict(player, target)) {
            target.deltaMovement.scale(overtakeDistance.toFloat().toDouble())
        } else Vec3.ZERO
        return Prediction(point.add(offset), target.boundingBox.move(offset))
    }

    private companion object {
        const val PAUSE_MS = 500L
    }
}
