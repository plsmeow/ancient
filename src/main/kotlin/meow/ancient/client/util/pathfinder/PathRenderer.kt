package meow.ancient.client.util.pathfinder

import meow.ancient.client.gui.material.ThemeManager
import meow.ancient.client.util.pathfinder.ground.GroundStep
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

internal object PathRenderer {
    private val primary get() = ThemeManager.currentTheme.primary.argb
    private val accent get() = ThemeManager.currentTheme.tertiary.argb

    fun ground(position: Vec3, steps: List<GroundStep>) {
        var previous = position.add(0.0, 0.1, 0.0)
        for (step in steps) {
            val next = Vec3.atBottomCenterOf(step.feet).add(0.0, 0.1, 0.0)
            if (step.jump) {
                var point = previous
                for (i in 1..12) {
                    val t = i / 12.0
                    val arc = previous.lerp(next, t).add(0.0, 5.0 * t * (1.0 - t), 0.0)
                    line(point, arc, accent)
                    point = arc
                }
            } else line(previous, next, primary)
            step.place?.let { block(it, primary) }
            for (pos in step.breakBlocks) block(pos, accent)
            previous = next
        }
        if (steps.isNotEmpty()) marker(previous)
    }

    fun flight(position: Vec3, points: Iterable<Vec3>) {
        var previous = position
        for (point in points) {
            line(previous, point, primary)
            previous = point
        }
        if (previous != position) marker(previous)
    }

    fun block(pos: BlockPos, color: Int = accent) {
        Gizmos.cuboid(pos, GizmoStyle.stroke(color, 1.8f)).setAlwaysOnTop()
    }

    private fun line(from: Vec3, to: Vec3, color: Int) {
        if (from.distanceToSqr(to) > 1.0e-6) Gizmos.line(from, to, color, 2.5f).setAlwaysOnTop()
    }

    private fun marker(point: Vec3) {
        Gizmos.cuboid(AABB.ofSize(point, 0.36, 0.22, 0.36), GizmoStyle.stroke(accent, 2f)).setAlwaysOnTop()
    }
}
