package meow.ancient.module.modules.combat.hitaura.rotation.impl

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.neuro.NeuroModel
import meow.ancient.client.util.neuro.NeuroRecorder
import meow.ancient.client.util.neuro.NeuroRotationTracker
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.hitaura.rotation.RotationStrategy
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.hypot

class NeuroRotation : RotationStrategy("Neuro") {
    private val combatTracker = NeuroRotationTracker()
    val recorder = NeuroRecorder()
    private val deltaOut = FloatArray(2)
    private var trackedModel: NeuroModel? = null
    private var lastTick = -1
    private var lastReturnTick = -1
    private var lastTarget: LivingEntity? = null
    private var nextRotation = Rotation(0f, 0f)
    private var snapTicks = 0
    private var modelWarned = false

    override fun shouldUpdateRotation(shouldSnapNow: Boolean): Boolean {
        val player = mc.player ?: return false
        if (!HitAuraModule.neuroSnap || player.getAttackStrengthScale(0f) >= 0.95f) return true
        combatTracker.reset()
        lastTick = -1
        snapTicks = 0
        return false
    }

    fun isAttackReady(): Boolean {
        val player = mc.player ?: return false
        return trackedModel === NeuroModel.getActive() && trackedModel != null &&
            lastTarget != null && lastTick >= player.tickCount - 1 &&
            combatTracker.isInitialized() &&
            (!HitAuraModule.neuroSnap || snapTicks >= HitAuraModule.neuroSnapTicks.toInt())
    }

    fun processNeuro(target: LivingEntity, moveFixMode: MoveFixMode, gcdEnabled: Boolean, overrideAimPoint: Vec3?) {
        if (!shouldUpdateRotation(true)) return
        if (NeuroModel.getActive() == null) {
            if (!modelWarned) {
                modelWarned = true
                ChatUtil.error("Модель ${NeuroModel.getActiveName()} не загрузилась. Выбери другую: .neuro list / .neuro load <имя>")
            }
            return
        }
        val current = RotationManager.getServerRotation()
        val ideal = RotationUtil.getRotationToVec(overrideAimPoint ?: target.boundingBox.center).normalizeTo(current)
        val result = calculate(current, ideal, 0f, 0f, 0f, target, HitAuraModule.neuroSpeed.toFloat(), 0)
        RotationManager.setRotation(result, moveFixMode, gcdEnabled, keepTicks)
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
        val player = mc.player ?: return current
        val model = NeuroModel.getActive() ?: return current
        val continuous = lastTick == player.tickCount || lastTick == player.tickCount - 1
        if (trackedModel !== model || lastTarget !== target || !continuous || !combatTracker.isInitialized()) {
            combatTracker.init(model, current.yaw, current.pitch, ideal.yaw, ideal.pitch)
            trackedModel = model
            lastTarget = target
            lastTick = -1
            nextRotation = current
            snapTicks = 0
        }
        if (lastTick == player.tickCount) return nextRotation
        lastTick = player.tickCount
        lastReturnTick = -1
        modelWarned = false
        val box = target.boundingBox
        val horizontal = hypot(box.center.x - player.eyePosition.x, box.center.z - player.eyePosition.z).coerceAtLeast(0.05)
        val fovX = Math.toDegrees(Math.atan2(box.xsize * 0.5, horizontal)).toFloat().coerceAtLeast(0.5f)
        val fovY = Math.toDegrees(Math.atan2(box.ysize * 0.5, horizontal)).toFloat().coerceAtLeast(0.5f)
        combatTracker.step(
            model, current.yaw, current.pitch, ideal.yaw, ideal.pitch,
            fovX, fovY, NeuroRecorder.distanceToBox(player.eyePosition, box),
            speed * if (player.isUnderWater) 0.8f else 1f, deltaOut
        )
        nextRotation = Rotation(current.yaw + deltaOut[0], (current.pitch + deltaOut[1]).coerceIn(-90f, 90f))
        combatTracker.tick()
        snapTicks++
        return nextRotation
    }

    fun stepReturn(current: Rotation, target: Rotation): Rotation? {
        val player = mc.player ?: return null
        val model = NeuroModel.getActive() ?: return null
        if (lastTarget == null && !combatTracker.isInitialized()) return null
        lastTarget = null
        snapTicks = 0
        val minimum = GCDUtil.getGCD() * 0.5f
        if (abs(Mth.wrapDegrees(target.yaw - current.yaw)) <= minimum && abs(target.pitch - current.pitch) <= minimum) return null
        if (lastReturnTick == player.tickCount) return nextRotation
        if (lastReturnTick != -1 && lastReturnTick != player.tickCount - 1) combatTracker.reset()
        lastReturnTick = player.tickCount
        combatTracker.step(
            model, current.yaw, current.pitch, target.yaw, target.pitch,
            5f, 15f, 3.0, 1f, deltaOut, settling = true
        )
        nextRotation = Rotation(current.yaw + deltaOut[0], (current.pitch + deltaOut[1]).coerceIn(-90f, 90f))
        return nextRotation
    }

    fun notifyAttack() {
        combatTracker.onAttack()
        snapTicks = 0
    }

    override fun reset() {
        combatTracker.reset()
        trackedModel = null
        lastTarget = null
        lastTick = -1
        lastReturnTick = -1
        snapTicks = 0
        modelWarned = false
    }
}
