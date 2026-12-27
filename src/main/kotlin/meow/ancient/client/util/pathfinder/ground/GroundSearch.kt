package meow.ancient.client.util.pathfinder.ground

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap
import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FallingBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.PriorityQueue
import kotlin.math.abs

internal data class GroundStep(val feet: BlockPos, val breakBlocks: List<BlockPos>, val place: BlockPos?, val jump: Boolean = false)

internal class GroundSearch(
    private val level: ClientLevel,
    private val player: LocalPlayer,
    start: BlockPos,
    private val goal: BlockPos,
    private val horizontalOnly: Boolean,
    private val mining: Boolean,
    canPlace: Boolean
) {
    private class Node(val step: GroundStep, val cost: Double, val remaining: Double, val parent: Node?) {
        val score = cost + remaining * 1.15
        val changes: Node? = if (step.place != null || step.breakBlocks.isNotEmpty()) this else parent?.changes
    }

    private val dig = PathFinderModule.allowBreak && player.mayBuild()
    private val bridge = canPlace && PathFinderModule.allowPlace && player.mayBuild()
    private val maxDrop = PathFinderModule.maxDrop.toInt()
    private val jumps = if (PathFinderModule.parkour && PathFinderModule.sprint && player.foodData.foodLevel > 6)
        JumpSearch(::loaded, ::clear, ::supported) else null
    private val origin = Node(GroundStep(start.immutable(), emptyList(), null), 0.0, distance(start), null)
    private var best = origin
    private val open = PriorityQueue(compareBy<Node> { it.score }.thenBy { it.remaining })
    private val costs = Long2DoubleOpenHashMap()
    private val missingFrontier = HashSet<BlockPos>()
    private var expanded = 0
    var done = false
        private set

    init {
        costs.defaultReturnValue(Double.POSITIVE_INFINITY)
        costs.put(start.asLong(), 0.0)
        open.add(origin)
    }

    fun advance(): List<GroundStep>? {
        val deadline = System.nanoTime() + 6_000_000L
        do {
            if (open.isEmpty() || expanded >= 6144) {
                done = true
                return route(best)
            }
            val node = open.remove()
            val feet = node.step.feet
            if (node.cost > costs.get(feet.asLong())) continue
            expanded++
            terrain.changes = node.changes
            if (node.remaining < best.remaining) best = node
            val reached = if (mining) canMineFrom(feet) else node.remaining == 0.0
            if (reached) {
                done = true
                return route(node)
            }
            if (terrain.climbable(feet) || terrain.climbable(feet.below())) {
                if (terrain.climbable(feet) && clear(feet.above(2))) offer(node, feet.above(), 1.4)
                if (terrain.climbable(feet.below()) && clear(feet.below())) offer(node, feet.below(), 1.2)
            } else {
                jumps?.expand(feet) { landing, cost -> offer(node, landing, cost, jump = true) }
            }
            if (bridge && !horizontalOnly && feet.y < goal.y && clear(feet.above(2)) &&
                terrain.getBlockState(feet).canBeReplaced() && supported(feet.below())) {
                offer(node, feet.above(), 10.0, place = feet)
            }
            for (direction in Direction.Plane.HORIZONTAL) {
                val next = feet.relative(direction)
                if (!loaded(next)) continue
                straight(node, next, direction)
                val side = feet.relative(direction.clockWise)
                val diagonal = next.relative(direction.clockWise)
                if (node.cost + DIAGONAL >= costs.get(diagonal.asLong())) continue
                if (loaded(side) && loaded(diagonal) && walkable(next) && walkable(side) && walkable(diagonal)) {
                    offer(node, diagonal, DIAGONAL)
                }
            }
        } while (System.nanoTime() < deadline)
        return null
    }

    private fun distance(pos: BlockPos): Double {
        val x = abs(pos.x - goal.x)
        val z = abs(pos.z - goal.z)
        val horizontal = maxOf(x, z) + (DIAGONAL - 1.0) * minOf(x, z)
        if (horizontalOnly && !mining) return horizontal
        val dy = goal.y - pos.y
        return maxOf(horizontal, if (dy > 0) dy.toDouble() else -dy / maxOf(1.0, maxDrop.toDouble())) + abs(dy) * 0.3
    }

    private fun canMineFrom(feet: BlockPos): Boolean {
        val eyes = Vec3.atBottomCenterOf(feet).add(0.0, 1.62, 0.0)
        val center = Vec3.atCenterOf(goal)
        if (eyes.distanceToSqr(center) > 10.24 || !loaded(goal)) return false
        val hit = terrain.clip(ClipContext(eyes, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
        return hit.type == HitResult.Type.BLOCK && hit.blockPos == goal
    }

    private fun straight(node: Node, next: BlockPos, direction: Direction) {
        val floor = next.below()
        if (terrain.climbable(next) || terrain.climbable(floor)) {
            if (clear(next) && clear(next.above())) offer(node, next, 1.1)
            return
        }
        if (supported(next)) {
            passage(node, next.above(), 1.7, node.step.feet.above(2))
        }
        if (supported(floor)) {
            passage(node, next, 1.0)
            if (dig && maxDrop >= 1 && supported(floor.below())) passage(node, floor, 1.35)
            return
        }
        if (!clear(floor) || !clear(next) || !clear(next.above())) return
        if (bridge && terrain.getBlockState(floor).canBeReplaced()) {
            val anchor = node.step.feet.below()
            if (terrain.getBlockState(anchor).isFaceSturdy(terrain, anchor, direction)) {
                offer(node, next, 10.0, place = floor)
            }
        }
        for (drop in 1..maxDrop) {
            val landing = next.below(drop)
            if (drop > 1 && !clear(landing)) break
            if (supported(landing.below())) {
                offer(node, landing, 1.0 + drop * 0.35)
                break
            }
        }
    }

    private fun passage(node: Node, feet: BlockPos, base: Double, ceiling: BlockPos? = null) {
        if (node.cost + base >= costs.get(feet.asLong())) return
        var cost = base
        var breaks: MutableList<BlockPos>? = null
        fun enter(pos: BlockPos): Boolean {
            if (clear(pos)) return true
            if (!dig || !level.isInsideBuildHeight(pos.y) || mining && pos == goal) return false
            val state = terrain.getBlockState(pos)
            if (unsafe(state) || state.hasBlockEntity() || terrain.protectedStep(pos)) return false
            val hardness = state.getDestroySpeed(terrain, pos)
            if (hardness < 0 || terrain.getBlockState(pos.above()).block is FallingBlock) return false
            val needsTool = !player.isCreative && state.requiresCorrectToolForDrops()
            if ((0..8).none { slot ->
                    val stack = player.inventory.getItem(slot)
                    stack.canDestroyBlock(state, level, pos, player) && (!needsTool || stack.isCorrectToolForDrops(state))
                }) return false
            for (direction in Direction.entries) {
                if (direction == Direction.DOWN) continue
                val adjacent = pos.relative(direction)
                if (!loaded(adjacent) || !terrain.getFluidState(adjacent).isEmpty) return false
            }
            cost += 2.0 + hardness.coerceAtMost(12f)
            val blocks = breaks ?: ArrayList<BlockPos>(3).also { breaks = it }
            blocks.add(pos)
            return true
        }
        if (ceiling != null) {
            if (!enter(ceiling) || !enter(feet) || !enter(feet.above())) return
        } else {
            if (feet.y < node.step.feet.y && !enter(feet.above(2))) return
            if (!enter(feet.above()) || !enter(feet)) return
        }
        offer(node, feet, cost, breaks ?: emptyList())
    }

    private fun offer(node: Node, feet: BlockPos, cost: Double, breaks: List<BlockPos> = emptyList(), place: BlockPos? = null, jump: Boolean = false) {
        val total = node.cost + cost
        if (total >= costs.get(feet.asLong())) return
        costs.put(feet.asLong(), total)
        open.add(Node(GroundStep(feet, breaks, place, jump), total, distance(feet), node))
    }

    fun preview(): List<GroundStep> = route(best)

    fun hasFrontier(): Boolean = missingFrontier.isNotEmpty()

    fun hasLoadedFrontier(): Boolean = missingFrontier.any { level.hasChunk(it.x shr 4, it.z shr 4) }

    private fun loaded(pos: BlockPos): Boolean {
        if (!level.worldBorder.isWithinBounds(pos)) return false
        if (level.hasChunk(pos.x shr 4, pos.z shr 4)) return true
        missingFrontier.add(pos.immutable())
        return false
    }

    private fun walkable(feet: BlockPos) = supported(feet.below()) && clear(feet) && clear(feet.above())

    private fun supported(pos: BlockPos): Boolean {
        if (!level.isInsideBuildHeight(pos.y) || mining && pos == goal) return false
        val state = terrain.getBlockState(pos)
        return !unsafe(state) && (state.isFaceSturdy(terrain, pos, Direction.UP) || state.`is`(BlockTags.STAIRS))
    }

    private fun clear(pos: BlockPos): Boolean {
        if (!level.isInsideBuildHeight(pos.y) || mining && pos == goal) return false
        val state = terrain.getBlockState(pos)
        return state.isAir || !unsafe(state) && (state.`is`(BlockTags.CLIMBABLE) || state.getCollisionShape(terrain, pos).isEmpty)
    }

    private fun unsafe(state: BlockState): Boolean = !state.fluidState.isEmpty || when (state.block) {
        Blocks.LAVA_CAULDRON, Blocks.MAGMA_BLOCK, Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.CAMPFIRE,
        Blocks.SOUL_CAMPFIRE, Blocks.POWDER_SNOW, Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH,
        Blocks.WITHER_ROSE, Blocks.COBWEB, Blocks.POINTED_DRIPSTONE, Blocks.NETHER_PORTAL,
        Blocks.END_PORTAL, Blocks.END_GATEWAY -> true
        else -> false
    }

    private val terrain = object : BlockGetter {
        var changes: Node? = null

        override fun getBlockState(pos: BlockPos): BlockState {
            var change = changes
            while (change != null) {
                if (change.step.place == pos) return Blocks.STONE.defaultBlockState()
                if (pos in change.step.breakBlocks) return Blocks.AIR.defaultBlockState()
                change = change.parent?.changes
            }
            return level.getBlockState(pos)
        }

        override fun getFluidState(pos: BlockPos) = getBlockState(pos).fluidState
        override fun getBlockEntity(pos: BlockPos) = level.getBlockEntity(pos)
        override fun getHeight() = level.height
        override fun getMinY() = level.minY
    }

    private fun route(end: Node): List<GroundStep> {
        val steps = ArrayDeque<GroundStep>()
        var node = end
        while (true) {
            val parent = node.parent ?: return steps
            steps.addFirst(node.step)
            node = parent
        }
    }

    private companion object {
        const val DIAGONAL = 1.4142135623730951
    }
}
