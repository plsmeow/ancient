package meow.ancient.client.util.pathfinder.ground

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.pathfinder.PathRenderer
import meow.ancient.client.util.pathfinder.action.BlockActions
import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import kotlin.math.abs
import kotlin.math.hypot

internal class GroundNavigator(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls,
    private val actions: BlockActions,
    private val goal: BlockPos,
    private val horizontalOnly: Boolean,
    private val mining: Boolean
) {
    enum class Status { MOVING, ARRIVED, FAILED }

    private val route = ArrayDeque<GroundStep>()
    private val steering = WalkingSteering(player, level, controls)
    private val jump = ParkourJump(player, controls)
    private var search: GroundSearch? = null
    private var retries = 0
    private var stepTicks = 0
    private var pendingBreak: BlockPos? = null
    private var previous = player.blockPosition()
    private var bestDistance = Double.POSITIVE_INFINITY
    private var stagnantSteps = 0

    fun render() {
        val preview = search?.preview().orEmpty()
        PathRenderer.ground(player.position(), if (route.isEmpty()) preview else route + preview)
    }

    fun tick(): Status {
        val feet = player.blockPosition()
        if (!level.worldBorder.isWithinBounds(goal)) return Status.FAILED
        if (mining) {
            if (actions.reachable(goal)) return Status.ARRIVED
        } else if (feet.x == goal.x && feet.z == goal.z && (horizontalOnly || feet.y == goal.y) &&
            (player.onClimbable() || player.onGround() && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty)) {
            return Status.ARRIVED
        }
        if (!player.onGround() && !player.onClimbable() && route.isEmpty()) {
            return if (++stepTicks > 80) Status.FAILED else Status.MOVING
        }
        if (route.isEmpty() && search?.done == true) {
            val completed = search!!
            if (!completed.hasFrontier()) return Status.FAILED
            if (!completed.hasLoadedFrontier()) return Status.MOVING
            search = null
        }
        if (route.isEmpty() && search == null) {
            previous = feet
            search = GroundSearch(level, player, feet, goal, horizontalOnly, mining, actions.canPlace())
        }
        if (route.isNotEmpty()) {
            if (search?.done == true && search?.hasLoadedFrontier() == true) {
                search = GroundSearch(level, player, route.last().feet, goal, horizontalOnly, mining, actions.canPlace())
            } else if (search == null && route.size <= 8) {
                search = GroundSearch(level, player, route.last().feet, goal, horizontalOnly, mining, actions.canPlace())
            }
        }
        search?.let { activeSearch ->
            val result = activeSearch.advance()
            if (result != null) {
                if (result.isNotEmpty()) {
                    route.addAll(result)
                    search = null
                    if (route.size == result.size) stepTicks = 0
                }
            }
        }
        if (route.isEmpty()) return Status.MOVING
        val step = route.first()
        val next = step.feet
        val distance = hypot(next.x + 0.5 - player.x, next.z + 0.5 - player.z)
        if (distance > (if (step.jump) 5.0 else 3.0) || abs(next.y - player.y) > 5.0 || !level.hasChunk(next.x shr 4, next.z shr 4)) return replan()
        val tolerance = if (PathFinderModule.humanized && route.size > 1) 0.45 else 0.36
        val support = next.below()
        val ladder = level.climbable(next) || level.climbable(support)
        val supported = ladder || !level.getBlockState(support).getCollisionShape(level, support).isEmpty
        if (supported && feet == next && (ladder || (distance < tolerance || step.jump) && player.onGround())) {
            jump.reset()
            route.removeFirst()
            previous = next
            retries = 0
            stepTicks = 0
            val remaining = hypot((next.x - goal.x).toDouble(), (next.z - goal.z).toDouble()) +
                if (horizontalOnly) 0.0 else abs(next.y - goal.y).toDouble()
            if (remaining < bestDistance) {
                bestDistance = remaining
                stagnantSteps = 0
            } else if (++stagnantSteps > 64) return Status.FAILED
            return if (route.isEmpty()) Status.MOVING else tick()
        }
        stepTicks++
        if (ladder && previous.x == next.x && previous.z == next.z) {
            if (stepTicks > 40) return replan()
            controls.climb(level, previous, next)
            return Status.MOVING
        }
        if (step.jump) {
            if (!supported || stepTicks > 50 || !PathFinderModule.parkour || !PathFinderModule.sprint ||
                !jump.tick(previous, next)) return replan()
            return Status.MOVING
        }
        val obstruction = step.breakBlocks.firstOrNull { !level.getBlockState(it).getCollisionShape(level, it).isEmpty }
        if (obstruction != null) {
            if (!PathFinderModule.allowBreak || stepTicks > 400 || level.protectedStep(obstruction) || !actions.canMine(obstruction)) return replan()
            if (pendingBreak != obstruction) {
                pendingBreak = obstruction
                stepTicks = 0
            }
            actions.mine(obstruction)
            return Status.MOVING
        }
        if (pendingBreak != null) {
            actions.reset()
            pendingBreak = null
            stepTicks = 0
        }
        if (stepTicks > 80) return replan()
        if (!supported) {
            if (step.place != support || !PathFinderModule.allowPlace || !actions.canPlace()) return replan()
            if (support == previous) {
                val aligned = controls.turn(controls.rotation.yaw, 90f)
                controls.jump = aligned && player.onGround()
                if (player.y >= next.y && !player.onGround()) actions.place(support)
                return Status.MOVING
            }
            controls.sneak = true
            if (distance > 0.35) {
                steering.walk(route, distance)
            } else {
                actions.place(support)
            }
            return Status.MOVING
        }
        if (step.place != null) actions.reset()
        if (distance > 0.18) {
            steering.walk(route, distance)
        }
        controls.jump = next.y > player.y + 0.55 && (player.onGround() || player.onClimbable()) &&
            distance < 1.65 && (controls.forward || distance <= 0.18)
        return Status.MOVING
    }

    private fun replan(): Status {
        jump.reset()
        actions.reset()
        pendingBreak = null
        route.clear()
        search = null
        stepTicks = 0
        return if (++retries > 2) Status.FAILED else Status.MOVING
    }
}
