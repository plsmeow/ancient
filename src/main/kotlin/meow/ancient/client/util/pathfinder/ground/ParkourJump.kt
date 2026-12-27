package meow.ancient.client.util.pathfinder.ground

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.rotation.RotationUtil
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.pow

internal class ParkourJump(private val player: LocalPlayer, private val controls: NavigationControls) {
    private var airborne = false

    fun reset() {
        airborne = false
    }

    fun tick(from: BlockPos, to: BlockPos): Boolean {
        val origin = Vec3.atBottomCenterOf(from)
        val landing = Vec3.atBottomCenterOf(to)
        val path = landing.subtract(origin).multiply(1.0, 0.0, 1.0)
        val direction = path.normalize()
        val offset = player.position().subtract(origin)
        val progress = offset.dot(direction)
        val remaining = path.length() - progress
        val velocity = player.deltaMovement
        val along = velocity.dot(direction)
        val lateral = Vec3(-direction.z, 0.0, direction.x)
        val drift = offset.dot(lateral) + velocity.dot(lateral) * 4.0
        val aim = direction.subtract(lateral.scale((drift * 1.8).coerceIn(-0.65, 0.65)))
        if (player.onGround() && abs(offset.dot(lateral)) > 0.3) {
            controls.sneak = true
            controls.forward = controls.turn(RotationUtil.getRotationToVec(origin, player.position()).yaw, 0f)
            return true
        }
        val aligned = controls.turn(RotationUtil.getRotationToVec(aim, Vec3.ZERO).yaw, 0f)
        if (player.onGround()) {
            if (airborne) return false
            if (!aligned || abs(drift) > 0.35) {
                controls.sneak = true
                return true
            }
            controls.forward = true
            controls.sprint = true
            val launch = when {
                path.length() > 3.5 -> 0.34
                path.length() > 2.5 -> 0.04
                else -> -0.26
            }
            controls.jump = progress >= launch && player.isSprinting && along > 0.05
            return true
        }
        airborne = true
        if (player.y < minOf(from.y, to.y) - 0.5) return false
        var height = player.y - to.y
        var vertical = velocity.y
        var ticks = 0
        do {
            height += vertical
            vertical = (vertical - 0.08) * 0.98
            ticks++
        } while ((height > 0 || vertical > 0) && ticks < 20)
        val coast = along * ((1.0 - 0.91.pow(ticks)) / 0.09 + 0.7)
        controls.forward = remaining > coast + 0.03
        controls.backward = remaining < coast - 0.12
        controls.sprint = controls.forward
        return true
    }
}
