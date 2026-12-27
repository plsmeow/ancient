package meow.ancient.client.util.pathfinder.ground

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

internal class WalkingSteering(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls
) {
    fun walk(route: List<GroundStep>, distance: Double) {
        val step = route.first()
        val next = route.getOrNull(1)
        val center = Vec3.atBottomCenterOf(step.feet)
        val aim = if (PathFinderModule.humanized && player.onGround() && !controls.sneak &&
            next != null && !next.jump && step.feet.y == next.feet.y && abs(center.y - player.y) < 0.05 &&
            step.place == null && next.place == null && step.breakBlocks.isEmpty() && next.breakBlocks.isEmpty()) {
            rounded(center, Vec3.atBottomCenterOf(next.feet), distance)
        } else center
        val yaw = RotationUtil.getRotationToVec(aim, player.position()).yaw
        val aligned = controls.turn(yaw, 0f)
        controls.forward = aligned || aim != center && abs(Mth.wrapDegrees(yaw - controls.rotation.yaw)) < 15f
        controls.sprint = controls.forward && PathFinderModule.sprint && !controls.sneak && next != null &&
            next.place == null && next.breakBlocks.isEmpty() && next.feet.y == step.feet.y
    }

    private fun rounded(center: Vec3, following: Vec3, distance: Double): Vec3 {
        val t = ((1.35 - distance) / 1.1).coerceIn(0.0, 1.0)
        val lead = 0.44 * t * t * (3.0 - 2.0 * t)
        if (lead < 0.01) return center
        val aim = center.add(following.subtract(center).normalize().scale(lead))
        val delta = aim.subtract(player.position())
        val swept = player.boundingBox.expandTowards(delta).deflate(1.0e-5)
        if (!level.noBlockCollision(player, swept)) return center
        for (i in 1..5) {
            val pos = BlockPos.containing(player.position().add(delta.scale(i / 5.0)))
            if (pos != player.blockPosition() && pos != BlockPos.containing(center) && pos != BlockPos.containing(following)) return center
            val floor = pos.below()
            if (!level.hasChunk(pos.x shr 4, pos.z shr 4) || !level.worldBorder.isWithinBounds(pos) ||
                !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) ||
                !level.getBlockState(pos).isAir || !level.getBlockState(pos.above()).isAir) return center
        }
        return aim
    }
}
