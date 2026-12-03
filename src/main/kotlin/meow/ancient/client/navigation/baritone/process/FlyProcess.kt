package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.BaritoneIntegration
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalGetToBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalYLevel
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.api.utils.BlockUtils
import meow.ancient.client.navigation.baritone.api.utils.interfaces.IGoalRenderPos
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import meow.ancient.client.navigation.baritone.utils.IRenderer
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import meow.ancient.client.util.movement.FlightPathfinder
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

internal class FlyProcess(baritone: Baritone) : BaritoneProcessHelper(baritone) {
    private var goal: Goal? = null
    private var fixedSpeed: Double? = null
    private var player: LocalPlayer? = null
    private var world: ClientLevel? = null
    private var target: Vec3? = null
    private var paused = false
    private var route: List<Vec3> = emptyList()
    private var waypoint = 0
    private var nextPlan = 0
    private var plannedWidth = 0.0f
    private var plannedHeight = 0.0f
    private var navigation: FlightPathfinder? = null

    fun start(goal: Goal, speed: Double? = null): String? {
        refusal(speed)?.let { return it }
        val mc = ctx.minecraft()
        val player = mc.player!!
        val world = mc.level!!
        val destination = selectTarget(goal, player, world)
            ?: return "No collision-free flight destination for this goal in the current world"
        accept(goal, speed, player, world, destination)
        return null
    }

    fun start(block: BlockOptionalMeta, speed: Double? = null): String? {
        refusal(speed)?.let { return it }
        val mc = ctx.minecraft()
        val player = mc.player!!
        val world = mc.level!!
        val filter = BlockOptionalMetaLookup(block)
        val settings = Baritone.settings()
        val locations = LinkedHashSet<BlockPos>()
        val tracked = CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.contains(block.getBlock())
        if (tracked) {
            baritone.getWorldProvider().getCurrentWorld()?.getCachedWorld()?.let { cache ->
                val feet = ctx.playerFeet()
                locations.addAll(cache.getLocationsOf(
                    BlockUtils.blockToString(block.getBlock()), settings.maxCachedWorldScanCount.value,
                    feet.x, feet.z, 2
                ))
            }
        }
        if (locations.isEmpty() || settings.extendCacheOnThreshold.value || !tracked) {
            locations.addAll(BaritoneAPI.getProvider().getWorldScanner().scanChunkRadius(ctx, filter, 64, 10, 32))
        }
        var chosenGoal: Goal? = null
        var chosenTarget: Vec3? = null
        var bestDistance = Double.POSITIVE_INFINITY
        for (location in locations) {
            if (world.hasChunk(location.x shr 4, location.z shr 4) && !filter.has(world.getBlockState(location))) continue
            val candidateGoal = GoalGetToBlock(location)
            val candidateTarget = selectTarget(candidateGoal, player, world) ?: continue
            val distance = candidateTarget.distanceToSqr(player.position())
            if (distance < bestDistance) {
                bestDistance = distance
                chosenGoal = candidateGoal
                chosenTarget = candidateTarget
            }
        }
        val destination = chosenTarget ?: return "No known collision-free flight destination for $block"
        accept(chosenGoal!!, speed, player, world, destination)
        return null
    }

    private fun refusal(speed: Double?): String? {
        val effectiveSpeed = speed ?: Baritone.settings().flySpeed.value
        if (!effectiveSpeed.isFinite() || effectiveSpeed !in 0.1..40.0) return "Fly speed must be finite and in 0.1..40.0 blocks per tick"
        BaritoneIntegration.blockingReason()?.let { return it }
        val mc = ctx.minecraft()
        val player = mc.player ?: return "No player loaded"
        val world = mc.level ?: return "No world loaded"
        if (player.level() !== world || !player.isAlive || player.isPassenger || player.isSpectator) {
            return "Player cannot start flight in the current state"
        }
        val manager = baritone.getPathingControlManager()
        if (manager.hasActiveProcessOtherThan(this)) return "Another Baritone process is active; use cancel first"
        val pathing = baritone.getPathingBehavior()
        if (pathing.getGoal() != null || pathing.hasPath() || pathing.getInProgress().isPresent) {
            return "A ground goal or path is active; use cancel first"
        }
        return null
    }

    private fun accept(goal: Goal, speed: Double?, player: LocalPlayer, world: ClientLevel, target: Vec3) {
        this.goal = goal
        fixedSpeed = speed
        this.player = player
        this.world = world
        this.target = target
        navigation = FlightPathfinder(world, player, target)
        plannedWidth = player.bbWidth
        plannedHeight = player.bbHeight
        paused = false
        route = emptyList()
        waypoint = 0
        nextPlan = player.tickCount
    }

    override fun isActive(): Boolean = goal != null

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand? {
        if (!isActive()) return null
        if (!currentContext()) {
            onLostControl()
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }
        paused = baritone.getPathingControlManager().integrationPaused || BaritoneIntegration.blockingReason() != null
        baritone.getInputOverrideHandler().clearAllKeys()
        if (!paused && navigation!!.arrived(player!!.position())) {
            logDirect("Arrived at flight goal: $goal")
            onLostControl()
        }
        return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
    }

    fun motion(player: LocalPlayer): Vec3? {
        if (!isActive() || this.player !== player) return null
        if (!currentContext()) {
            onLostControl()
            return null
        }
        val manager = baritone.getPathingControlManager()
        if (manager.integrationPaused || manager.mostRecentInControl().orElse(null) !== this
            || manager.mostRecentCommand().orElse(null)?.commandType != PathingCommandType.CANCEL_AND_SET_GOAL
            || BaritoneIntegration.blockingReason() != null) {
            paused = true
            return null
        }
        paused = false
        val speed = fixedSpeed ?: Baritone.settings().flySpeed.value
        if (!speed.isFinite() || speed !in 0.1..40.0) {
            paused = true
            return null
        }
        val position = player.position()
        if (plannedWidth != player.bbWidth || plannedHeight != player.bbHeight) {
            navigation = FlightPathfinder(world!!, player, target!!)
            plannedWidth = player.bbWidth
            plannedHeight = player.bbHeight
            route = emptyList()
            waypoint = 0
            nextPlan = player.tickCount
        }
        val navigation = navigation!!
        if (navigation.arrived(position)) {
            logDirect("Arrived at flight goal: $goal")
            onLostControl()
            return Vec3.ZERO
        }
        while (waypoint < route.size && position.distanceToSqr(route[waypoint]) <= 0.01) waypoint++
        if (waypoint >= route.size) {
            if (player.tickCount < nextPlan) return Vec3.ZERO
            route = navigation.find(position)
            waypoint = 0
            nextPlan = player.tickCount + if (route.isEmpty()) 4 else 2
            while (waypoint < route.size && position.distanceToSqr(route[waypoint]) <= 0.01) waypoint++
            if (waypoint >= route.size) return Vec3.ZERO
        }
        val desired = stepToward(position, route[waypoint], speed)
        val movement = navigation.clampMove(position, desired)
        if (movement.lengthSqr() < desired.lengthSqr() - 1.0e-9) {
            route = emptyList()
            waypoint = 0
            nextPlan = player.tickCount + 1
        }
        return movement
    }

    private fun currentContext(): Boolean {
        val mc = ctx.minecraft()
        return player != null && world != null && mc.player === player && mc.level === world
            && player!!.level() === world && player!!.isAlive && !player!!.isPassenger && !player!!.isSpectator
    }

    override fun onLostControl() {
        goal = null
        fixedSpeed = null
        player = null
        world = null
        target = null
        navigation = null
        paused = false
        route = emptyList()
        waypoint = 0
        nextPlan = 0
    }

    override fun displayName0(): String {
        val control = baritone.getPathingControlManager()
        val isPaused = paused || control.integrationPaused || control.commandPaused
        return "${if (isPaused) "Paused flight to" else "Fly to"} $goal"
    }
    internal fun render(partialTicks: Float) {
        if (!isActive() || !currentContext()) return
        val activePlayer = player ?: return
        val settings = Baritone.settings()
        val theme = M3Theme.current
        if (settings.renderPath.value) {
            val currentRoute = route
            if (currentRoute.isNotEmpty() && waypoint < currentRoute.size) {
                val pathColor = IRenderer.themedColor(settings.colorCurrentPath, theme.primary)
                val argb = IRenderer.argb(pathColor, 230)
                val width = settings.pathRenderLineWidthPixels.value
                val ignoreDepth = settings.renderPathIgnoreDepth.value
                var prev = activePlayer.getPosition(partialTicks).add(0.0, 0.2, 0.0)
                for (i in waypoint until currentRoute.size) {
                    val pt = currentRoute[i].add(0.0, 0.2, 0.0)
                    IRenderer.line(prev, pt, argb, width, ignoreDepth)
                    prev = pt
                }
            }
        }
        if (settings.renderGoal.value) {
            val destination = target ?: return
            val goalColor = IRenderer.themedColor(settings.colorGoalBox, theme.primary)
            val halfW = activePlayer.bbWidth / 2.0
            val box = AABB(
                destination.x - halfW, destination.y, destination.z - halfW,
                destination.x + halfW, destination.y + activePlayer.bbHeight, destination.z + halfW
            )
            IRenderer.box(box, IRenderer.blockStyle(goalColor, settings.goalRenderLineWidthPixels.value, 220, 45), settings.renderGoalIgnoreDepth.value)
        }
    }


    private fun selectTarget(goal: Goal, player: LocalPlayer, world: ClientLevel): Vec3? {
        val candidates = ArrayList<Vec3>()
        if (!flightTargets(goal, player.position(), candidates)) return null
        var target: Vec3? = null
        var distance = Double.POSITIVE_INFINITY
        for (candidate in candidates) {
            if (!candidate.x.isFinite() || !candidate.y.isFinite() || !candidate.z.isFinite()) continue
            val navigation = FlightPathfinder(world, player, candidate)
            if (!navigation.isWithinBounds(candidate)) continue
            val pos = BlockPos.containing(candidate)
            if (world.hasChunk(pos.x shr 4, pos.z shr 4) && !navigation.isPassable(candidate)) continue
            val candidateDistance = candidate.distanceToSqr(player.position())
            if (candidateDistance < distance) {
                target = candidate
                distance = candidateDistance
            }
        }
        return target
    }
}

internal fun stepToward(from: Vec3, to: Vec3, speed: Double): Vec3 {
    val delta = to.subtract(from)
    val distance = delta.length()
    return if (distance <= speed) delta else delta.scale(speed / distance)
}

internal fun flightTargets(goal: Goal, position: Vec3, targets: MutableList<Vec3>): Boolean {
    when (goal) {
        is GoalBlock -> targets.add(Vec3(goal.x + 0.5, goal.y.toDouble(), goal.z + 0.5))
        is GoalXZ -> targets.add(Vec3(goal.getX() + 0.5, position.y, goal.getZ() + 0.5))
        is GoalYLevel -> targets.add(Vec3(position.x, goal.level.toDouble(), position.z))
        is GoalGetToBlock -> {
            for (dx in -1..1) {
                for (dy in -2..1) {
                    for (dz in -1..1) {
                        val x = goal.x.toLong() + dx
                        val y = goal.y.toLong() + dy
                        val z = goal.z.toLong() + dz
                        if (x !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
                            || y !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
                            || z !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) continue
                        if (goal.isInGoal(x.toInt(), y.toInt(), z.toInt())) {
                            targets.add(Vec3(x + 0.5, y.toDouble(), z + 0.5))
                        }
                    }
                }
            }
        }
        is GoalComposite -> {
            val goals = goal.goals() ?: return false
            if (goals.isEmpty()) return false
            for (child in goals) if (!flightTargets(child, position, targets)) return false
        }
        is IGoalRenderPos -> {
            val pos = goal.getGoalPos()
            if (!goal.isInGoal(pos)) return false
            targets.add(Vec3(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5))
        }
        else -> return false
    }
    return true
}
