package meow.ancient.client.util.pathfinder.elytra

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationUtil
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.hypot

internal class ElytraLanding(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls,
    x: Double,
    z: Double
) {
    private val column = BlockPos.containing(x, 0.0, z)
    var destination: BlockPos? = null
        private set
    private var ticks = 0

    fun approach(distance: Double): Boolean {
        if (destination == null && level.hasChunk(column.x shr 4, column.z shr 4)) {
            val y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.x, column.z)
            destination = BlockPos(column.x, y, column.z)
        }
        if (distance > 36.0) return false
        val goal = destination ?: return false
        return player.y - goal.y >= distance * 0.22 + 1.0 || distance <= 4.0
    }

    fun rotation(position: Vec3, velocity: Vec3): Rotation? {
        val goal = destination ?: return null
        val center = Vec3.atBottomCenterOf(goal)
        val dx = center.x - position.x
        val dz = center.z - position.z
        val distance = hypot(dx, dz)
        val height = position.y - goal.y
        val falling = maxOf(0.0, -velocity.y)
        val aim = Vec3(dx - velocity.x * 7.0, 0.0, dz - velocity.z * 7.0)
        val yaw = RotationUtil.getRotationToVec(aim, Vec3.ZERO).yaw
        val pitch = when {
            height < 1.5 + falling * 6.0 -> if (falling > 0.3) -22f else 0f
            height < distance * 0.48 -> -8f
            falling > 0.85 -> 0f
            height > distance * 0.9 + 4.0 -> 52f
            else -> 24f
        }
        return Rotation(yaw, pitch)
    }

    fun steer(): String? {
        val goal = destination ?: return null
        val floor = goal.below()
        val state = level.getBlockState(floor)
        val center = Vec3.atBottomCenterOf(goal)
        if (!state.isFaceSturdy(level, floor, Direction.UP) || !state.fluidState.isEmpty ||
            state.block == Blocks.MAGMA_BLOCK || state.block == Blocks.CAMPFIRE || state.block == Blocks.SOUL_CAMPFIRE ||
            !level.noBlockCollision(player, AABB.ofSize(center.add(0.0, 0.91, 0.0), 0.6, 1.8, 0.6))) {
            return "No safe landing surface at the destination."
        }
        if (++ticks > 600) return "Landing timed out."
        val target = rotation(player.position(), player.deltaMovement) ?: return null
        controls.turn(target.yaw, target.pitch)
        return null
    }
}
