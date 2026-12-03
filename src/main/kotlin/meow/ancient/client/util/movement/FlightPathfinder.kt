package meow.ancient.client.util.movement

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val HEURISTIC_WEIGHT = 1.35

internal class FlightPathfinder(
    private val level: ClientLevel,
    private val player: LocalPlayer,
    private val goal: Vec3
) {
    private class Node(
        val key: Long,
        val point: Vec3,
        val gCost: Double,
        val hCost: Double,
        val parent: Node?
    ) {
        val fScore = gCost + hCost * HEURISTIC_WEIGHT
    }

    private val halfWidth = player.bbWidth.toDouble() * 0.5
    private val height = player.bbHeight.toDouble()
    private var exhausted = false

    fun arrived(position: Vec3): Boolean = position.distanceToSqr(goal) <= ARRIVE_DISTANCE * ARRIVE_DISTANCE

    fun isPassable(point: Vec3): Boolean = hasSpace(body(point))

    fun searchExhausted(): Boolean = exhausted

    fun isClear(from: Vec3, to: Vec3): Boolean {
        val box = body(from).expandTowards(to.x - from.x, to.y - from.y, to.z - from.z)
        return hasSpace(box)
    }

    private fun isLineClear(from: Vec3, to: Vec3): Boolean {
        val delta = to.subtract(from)
        val distance = delta.length()
        if (distance > MAX_LINK_DISTANCE) return false
        val steps = ceil(distance / LINE_SAMPLE_STEP).toInt().coerceAtLeast(1)
        val step = delta.scale(1.0 / steps)
        for (i in 0 until steps) {
            if (!hasSpace(body(from.add(step.scale(i.toDouble()))).expandTowards(step))) return false
        }
        return true
    }

    fun clampMove(from: Vec3, desired: Vec3): Vec3 {
        if (desired.lengthSqr() < 1.0e-12) return Vec3.ZERO
        if (isLineClear(from, from.add(desired))) return desired
        var low = 0.0
        var high = 1.0
        repeat(BISECT_STEPS) {
            val mid = (low + high) * 0.5
            if (isLineClear(from, from.add(desired.scale(mid)))) low = mid else high = mid
        }
        return if (low <= 1.0e-4) Vec3.ZERO else desired.scale(low)
    }

    fun find(start: Vec3, aggressive: Boolean = false): List<Vec3> {
        exhausted = false
        if (arrived(start)) return emptyList()
        if (isLineClear(start, goal)) return listOf(goal)

        val startX = floor(start.x).toInt()
        val startY2 = (start.y * 2.0).roundToInt()
        val startZ = floor(start.z).toInt()
        val startNode = Node(
            gridKey(0, 0, 0),
            start,
            0.0,
            start.distanceTo(goal),
            null
        )
        val open = PriorityQueue(NODE_ORDER)
        val bestCosts = Long2DoubleOpenHashMap()
        open.add(startNode)
        bestCosts.put(startNode.key, 0.0)

        var bestNode = startNode
        var bestDistance = startNode.hCost
        var expanded = 0
        val deadline = System.nanoTime() + if (aggressive) LONG_PLAN_BUDGET_NANOS else PLAN_TIME_BUDGET_NANOS

        while (open.isNotEmpty() && expanded < NODE_LIMIT) {
            val current = open.remove()
            if (current.gCost > bestCosts.get(current.key)) continue
            expanded++

            if (current.hCost < bestDistance) {
                bestDistance = current.hCost
                bestNode = current
            }

            if (current.hCost <= FINAL_LINK_DISTANCE && isLineClear(current.point, goal)) {
                val path = routeTo(current)
                path.add(goal)
                return simplify(path)
            }

            val cx = floor(current.point.x).toInt()
            val cy2 = (current.point.y * 2.0).roundToInt()
            val cz = floor(current.point.z).toInt()

            for (offset in NEIGHBORS) {
                val nx = cx + offset[0]
                val ny2 = cy2 + offset[1]
                val nz = cz + offset[2]
                val point = Vec3(nx + 0.5, ny2 * 0.5, nz + 0.5)
                val key = gridKey(nx - startX, ny2 - startY2, nz - startZ)
                val cost = current.gCost + if (offset[1] == 0) 1.0 else 0.5
                if (cost >= bestCosts.getOrDefault(key, Double.POSITIVE_INFINITY)) continue
                if (!isClear(current.point, point)) continue

                bestCosts.put(key, cost)
                open.add(Node(key, point, cost, point.distanceTo(goal), current))
            }

            if ((expanded and 15) == 0 && System.nanoTime() > deadline) break
        }

        exhausted = open.isEmpty()
        return when {
            bestNode !== startNode -> simplify(routeTo(bestNode))
            else -> {
                val frontier = open.peek()
                if (frontier != null && frontier !== startNode) simplify(routeTo(frontier)) else emptyList()
            }
        }
    }

    private fun body(point: Vec3): AABB =
        AABB(
            point.x - halfWidth, point.y + 1.0e-7, point.z - halfWidth,
            point.x + halfWidth, point.y + height, point.z + halfWidth
        )

    private fun hasSpace(box: AABB): Boolean {
        if (!withinBounds(box)) return false

        val minChunkX = floor(box.minX).toInt() shr 4
        val maxChunkX = floor(box.maxX).toInt() shr 4
        val minChunkZ = floor(box.minZ).toInt() shr 4
        val maxChunkZ = floor(box.maxZ).toInt() shr 4
        for (cx in minChunkX..maxChunkX) {
            for (cz in minChunkZ..maxChunkZ) {
                if (!level.hasChunk(cx, cz)) return false
            }
        }
        return !level.getBlockCollisions(player, box).iterator().hasNext()
            && level.getEntityCollisions(player, box).isEmpty()
    }

    fun isWithinBounds(point: Vec3): Boolean = withinBounds(body(point))

    private fun withinBounds(box: AABB): Boolean {
        val border = level.worldBorder
        return box.minY >= level.minY && box.maxY <= level.maxY
            && box.minX >= border.minX && box.maxX <= border.maxX
            && box.minZ >= border.minZ && box.maxZ <= border.maxZ
    }

    private fun routeTo(goal: Node): MutableList<Vec3> {
        val route = ArrayList<Vec3>()
        var node: Node? = goal
        while (node != null) {
            route.add(node.point)
            node = node.parent
        }
        route.reverse()
        return route
    }

    private fun simplify(path: List<Vec3>): List<Vec3> {
        if (path.size <= 2) return path
        val simplified = ArrayList<Vec3>()
        var anchor = path.first()
        simplified.add(anchor)
        var i = 0
        val deadline = System.nanoTime() + SIMPLIFY_TIME_BUDGET_NANOS
        while (i < path.size - 1) {
            var furthest = i + 1
            for (j in path.size - 1 downTo i + 1) {
                if (isLineClear(anchor, path[j])) {
                    furthest = j
                    break
                }
                if (System.nanoTime() > deadline) {
                    simplified.addAll(path.subList(i + 1, path.size))
                    return simplified
                }
            }
            anchor = path[furthest]
            simplified.add(anchor)
            i = furthest
        }
        return simplified
    }

    private fun gridKey(x: Int, y2: Int, z: Int): Long =
        ((x.toLong() and 0x1FFFFF) shl 42) or
            ((y2.toLong() and 0x1FFFFF) shl 21) or (z.toLong() and 0x1FFFFF)

    private companion object {
        const val ARRIVE_DISTANCE = 0.12
        const val NODE_LIMIT = 8192
        const val FINAL_LINK_DISTANCE = 4.0
        const val LINE_SAMPLE_STEP = 0.3
        const val MAX_LINK_DISTANCE = 64.0
        const val BISECT_STEPS = 5
        const val PLAN_TIME_BUDGET_NANOS = 8_000_000L
        const val LONG_PLAN_BUDGET_NANOS = 16_000_000L
        const val SIMPLIFY_TIME_BUDGET_NANOS = 2_000_000L

        val NEIGHBORS = arrayOf(
            intArrayOf(1, 0, 0), intArrayOf(-1, 0, 0),
            intArrayOf(0, 1, 0), intArrayOf(0, -1, 0),
            intArrayOf(0, 0, 1), intArrayOf(0, 0, -1)
        )

        val NODE_ORDER = Comparator<Node> { a, b ->
            val score = a.fScore.compareTo(b.fScore)
            if (score != 0) score else a.hCost.compareTo(b.hCost)
        }
    }
}
