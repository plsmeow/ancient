package meow.ancient.client.util.movement

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.floor

internal class FlightPathfinder(
    private val level: ClientLevel,
    private val player: LocalPlayer,
    private val targetFeet: Vec3,
    private val targetCenter: Vec3,
    private val stopDistance: Double
) {
    private class Node(val key: Long, val point: Vec3, val cost: Double, val remaining: Double, val parent: Node?) {
        val score = cost + remaining
    }

    private val body = player.boundingBox.move(-player.x, -player.y, -player.z)
    private val eyeHeight = player.eyeHeight.toDouble()
    private val stopDistanceSq = stopDistance * stopDistance

    fun arrived(position: Vec3): Boolean = position.distanceToSqr(targetFeet) <= stopDistanceSq && canSee(position)

    fun canMoveBy(from: Vec3, step: Vec3): Boolean = canMove(from, step.x, step.y, step.z)

    fun canMove(from: Vec3, to: Vec3): Boolean = canMove(from, to.x - from.x, to.y - from.y, to.z - from.z)

    private fun canMove(from: Vec3, dx: Double, dy: Double, dz: Double): Boolean {
        val bounds = body.move(from).expandTowards(dx, dy, dz).deflate(1.0e-5)
        val border = level.worldBorder
        if (bounds.minY < level.minY || bounds.minX < border.minX || bounds.maxX > border.maxX
            || bounds.minZ < border.minZ || bounds.maxZ > border.maxZ) return false
        for (chunkX in (floor(bounds.minX).toInt() shr 4)..(floor(bounds.maxX).toInt() shr 4)) {
            for (chunkZ in (floor(bounds.minZ).toInt() shr 4)..(floor(bounds.maxZ).toInt() shr 4)) {
                if (!level.hasChunk(chunkX, chunkZ)) return false
            }
        }
        return !level.getBlockCollisions(player, bounds).iterator().hasNext()
    }

    private fun canSee(from: Vec3): Boolean = level.clip(ClipContext(
        from.add(0.0, eyeHeight, 0.0), targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
    )).type == HitResult.Type.MISS

    fun find(start: Vec3): List<Vec3> {
        direct(start)?.let { return listOf(it) }

        val nodes = Long2ObjectOpenHashMap<Node>()
        val open = PriorityQueue(NODE_ORDER)
        val origin = BlockPos.containing(start)
        for (dy in -1..1) for (dx in -1..1) for (dz in -1..1) {
            val x = origin.x + dx
            val y = origin.y + dy
            val z = origin.z + dz
            val point = Vec3(x + 0.5, y.toDouble(), z + 0.5)
            if (!canMove(start, point)) continue
            val key = BlockPos.asLong(x, y, z)
            val node = Node(key, point, start.distanceTo(point), point.distanceTo(targetFeet), null)
            nodes.put(key, node)
            open.add(node)
        }

        var best: Node? = null
        var bestDistance = start.distanceTo(targetFeet) - 0.25
        var expanded = 0
        while (open.isNotEmpty() && expanded < NODE_LIMIT) {
            val current = open.remove()
            if (nodes.get(current.key) !== current) continue
            expanded++
            if (current.remaining <= stopDistance && canSee(current.point)) return routeTo(current)
            if (current.remaining < bestDistance) {
                bestDistance = current.remaining
                best = current
            }

            val cost = current.cost + 1.0
            for (axis in 0..2) for (sign in -1..1 step 2) {
                val dx = if (axis == 0) sign else 0
                val dy = if (axis == 1) sign else 0
                val dz = if (axis == 2) sign else 0
                val key = BlockPos.offset(current.key, dx, dy, dz)
                if ((nodes.get(key)?.cost ?: Double.POSITIVE_INFINITY) <= cost) continue
                if (!canMove(current.point, dx.toDouble(), dy.toDouble(), dz.toDouble())) continue
                val point = current.point.add(dx.toDouble(), dy.toDouble(), dz.toDouble())
                val node = Node(key, point, cost, point.distanceTo(targetFeet), current)
                nodes.put(key, node)
                open.add(node)
            }
        }
        return if (expanded == NODE_LIMIT && best != null) routeTo(best) else emptyList()
    }

    private fun direct(start: Vec3): Vec3? {
        val direction = targetFeet.subtract(start)
        val distance = direction.length()
        if (distance < 1.0e-5) return null
        val travel = minOf(12.0, distance, (distance - stopDistance + 0.2).coerceAtLeast(0.2))
        val end = start.add(direction.scale(travel / distance))
        if (distance - travel <= stopDistance && !canSee(end)) return null
        val segments = ceil(travel).toInt()
        val step = direction.scale(travel / (distance * segments))
        for (i in 0 until segments) {
            val from = if (i == 0) start else start.add(step.x * i, step.y * i, step.z * i)
            if (!canMove(from, step.x, step.y, step.z)) return null
        }
        return end
    }

    private fun routeTo(goal: Node): List<Vec3> {
        val route = ArrayList<Vec3>()
        var current: Node? = goal
        while (current != null) {
            route.add(current.point)
            current = current.parent
        }
        route.reverse()
        return route
    }

    private companion object {
        const val NODE_LIMIT = 512
        val NODE_ORDER = Comparator<Node> { a, b ->
            val score = a.score.compareTo(b.score)
            if (score != 0) score else a.remaining.compareTo(b.remaining)
        }
    }
}
