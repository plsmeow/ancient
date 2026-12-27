package meow.ancient.client.util.pathfinder.flight

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal class FlightPathfinder(
    private val level: ClientLevel,
    private val player: LocalPlayer,
    val goal: Vec3
) {
    private class Node(val point: Vec3, val cost: Double, val remaining: Double, val parent: Node?) {
        val score = cost + remaining * 1.15
        val x = floor(point.x).toInt()
        val y = (point.y * 2).roundToInt()
        val z = floor(point.z).toInt()
        val key = BlockPos.asLong(x, y, z)
    }

    private inner class Search(val start: Vec3) {
        val open = PriorityQueue(compareBy<Node> { it.score }.thenBy { it.remaining })
        val costs = Long2DoubleOpenHashMap()
        val distance = start.distanceTo(goal)
        var expanded = 0
        var best = Node(start, 0.0, distance, null)

        init {
            costs.defaultReturnValue(Double.POSITIVE_INFINITY)
            open.add(best)
            if (start.x == best.x + 0.5 && start.y == best.y * 0.5 && start.z == best.z + 0.5) {
                costs.put(best.key, 0.0)
            }
        }

        fun advance() {
            val deadline = System.nanoTime() + 3_000_000L
            while (open.isNotEmpty() && expanded < 8192) {
                val node = open.remove()
                if (node.cost > costs.get(node.key)) continue
                expanded++
                if (node.remaining < best.remaining) best = node
                if (node.remaining <= 4.0 && isClear(node.point, goal)) {
                    route.addFirst(goal)
                    finish(node)
                    return
                }
                if (distance - node.remaining >= HORIZON) {
                    finish(node)
                    return
                }
                for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                    if (dx == 0 && dy == 0 && dz == 0 && node.parent != null) continue
                    val x = node.x + dx
                    val y = node.y + dy
                    val z = node.z + dz
                    val key = BlockPos.asLong(x, y, z)
                    val point = Vec3(x + 0.5, y * 0.5, z + 0.5)
                    val cost = node.cost + node.point.distanceTo(point)
                    if (cost >= costs.get(key) || !isClear(node.point, point)) continue
                    costs.put(key, cost)
                    open.add(Node(point, cost, point.distanceTo(goal), node))
                }
                if (System.nanoTime() >= deadline) return
            }
            if (distance - best.remaining > 0.5) finish(best) else {
                exhausted = true
                search = null
            }
        }

        private fun finish(end: Node) {
            var node = end
            while (true) {
                val parent = node.parent ?: break
                route.addFirst(node.point)
                node = parent
            }
            search = null
        }
    }

    private var search: Search? = null
    val route = ArrayDeque<Vec3>()
    var exhausted = false
        private set
    val planning get() = search != null

    fun nextMotion(position: Vec3, speed: Double): Vec3 {
        while (route.isNotEmpty() && position.distanceToSqr(route.first()) < 1.0e-8) route.removeFirst()
        if (exhausted || position.distanceToSqr(goal) < 1.0e-8) return Vec3.ZERO
        val pending = search
        if (pending != null && pending.start.distanceToSqr(position) > 0.01) search = null
        if (search == null) {
            val direct = towards(position, goal, HORIZON)
            val end = position.add(direct)
            if (isClear(position, end)) {
                route.clear()
                route.add(end)
                return towards(position, goal, speed)
            }
            if (route.isEmpty()) {
                val step = towards(position, goal, speed)
                if (!loaded(body(end)) && isClear(position, position.add(step))) return step
                search = Search(position)
            }
        }
        search?.advance()
        if (route.isEmpty()) return Vec3.ZERO

        for (index in minOf(32, route.lastIndex) downTo 1) {
            if (!isClear(position, route[index])) continue
            repeat(index) { route.removeFirst() }
            break
        }
        var target = route.first()
        if (route.size > 1 && position.distanceToSqr(target) < speed * speed) {
            var blocked = route[1]
            repeat(5) {
                val candidate = target.lerp(blocked, 0.5)
                if (isClear(position, candidate)) target = candidate else blocked = candidate
            }
            if (target != route.first()) route[0] = target
        }
        val step = towards(position, target, speed)
        if (isClear(position, position.add(step))) return step
        route.clear()
        return Vec3.ZERO
    }

    private fun towards(from: Vec3, to: Vec3, limit: Double): Vec3 {
        val delta = to.subtract(from)
        val length = delta.length()
        return if (length <= limit) delta else delta.scale(limit / length)
    }

    private fun body(point: Vec3): AABB = player.boundingBox.move(point.subtract(player.position())).deflate(1.0e-5)

    fun inBounds(point: Vec3): Boolean {
        val box = body(point)
        val border = level.worldBorder
        return box.minY >= level.minY && box.maxY <= level.maxY + 1.0 &&
            box.minX >= border.minX && box.maxX <= border.maxX &&
            box.minZ >= border.minZ && box.maxZ <= border.maxZ
    }

    private fun loaded(box: AABB): Boolean {
        for (x in (floor(box.minX).toInt() shr 4)..(floor(box.maxX).toInt() shr 4)) {
            for (z in (floor(box.minZ).toInt() shr 4)..(floor(box.maxZ).toInt() shr 4)) {
                if (!level.hasChunk(x, z)) return false
            }
        }
        return true
    }

    fun goalLoaded() = loaded(body(goal))

    fun isPassable(point: Vec3): Boolean {
        val box = body(point)
        return inBounds(point) && loaded(box) && !level.getBlockCollisions(player, box).iterator().hasNext()
    }

    fun isClear(from: Vec3, to: Vec3): Boolean {
        if (!inBounds(from) || !inBounds(to)) return false
        val delta = to.subtract(from)
        val count = ceil(delta.length() / 3.0).toInt().coerceAtLeast(1)
        val step = delta.scale(1.0 / count)
        var box = body(from)
        repeat(count) {
            val swept = box.expandTowards(step)
            if (!loaded(swept)) return false
            for (shape in level.getBlockCollisions(player, swept)) {
                if (box.collidedAlongVector(step, shape.toAabbs())) return false
            }
            box = box.move(step)
        }
        return true
    }

    private companion object {
        const val HORIZON = 16.0
    }
}
