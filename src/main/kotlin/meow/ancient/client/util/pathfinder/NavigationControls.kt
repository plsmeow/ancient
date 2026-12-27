package meow.ancient.client.util.pathfinder

import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.other.PathFinderModule
import meow.ancient.module.modules.combat.MaceTargetModule
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.player.Input
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3

internal class NavigationControls(private val player: LocalPlayer) {
    val rotation get() = RotationManager.getServerRotation()
    fun flightRotation(): Rotation {
        MaceTargetModule.flightRotation(player)?.let { return it }
        return if (RotationManager.isActive() && RotationManager.activeMoveFix != MoveFixMode.OFF) {
            RotationManager.currentRotation ?: Rotation(player.yRot, player.xRot)
        } else Rotation(player.yRot, player.xRot)
    }
    var forward = false
    var backward = false
    var jump = false
    var sneak = false
    var sprint = false

    fun clear() {
        forward = false
        backward = false
        jump = false
        sneak = false
        sprint = false
    }

    fun apply(input: ClientInput) {
        input.keyPresses = Input(forward, backward, false, false, jump, sneak, sprint)
        input.moveVector = when {
            forward -> Vec2(0f, 1f)
            backward -> Vec2(0f, -1f)
            else -> Vec2.ZERO
        }
    }

    fun lookAt(point: Vec3): Boolean {
        val rotation = RotationUtil.getRotationToVec(point, player.eyePosition)
        return turn(rotation.yaw, rotation.pitch)
    }

    fun turn(yaw: Float, pitch: Float): Boolean {
        val current = rotation
        val target = Rotation(yaw, pitch).normalizeTo(current)
        val angle = current.angleTo(target)
        val factor = if (angle > 0f) minOf(1f, PathFinderModule.turnSpeed.toFloat() / angle) else 1f
        val next = Rotation(current.yaw + (target.yaw - current.yaw) * factor,
            current.pitch + (target.pitch - current.pitch) * factor)
        RotationManager.setRotation(next, MoveFixMode.STRICT, keepTicks = 0, clientLook = false)
        return rotation.angleTo(target) <= 3f
    }
}
