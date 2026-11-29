package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.ThemeManager
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.movement.EntityExtrapolation
import meow.ancient.client.util.movement.FlightPathfinder
import meow.ancient.client.util.movement.HvhTargetPredict
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.AntiBotModule
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.render.FreeCameraModule
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

object FlyTargetModule : Module("Fly Target", MOVEMENT, "Flies smoothly to a target while routing around blocks") {
    private const val BLEND = 0.5
    private const val REPLAN_DISTANCE_SQ = 0.09
    private const val COOLDOWN_READY = 0.92f
    private const val RETREAT_RECHECK_TICKS = 5
    private const val RETREAT_CLEAR_BONUS = 1000.0
    private const val RETREAT_SEARCH_RADIUS = 3.0
    private const val RETREAT_CLIMB = 2.0
    private val RETREAT_HEIGHTS = doubleArrayOf(1.0, 0.5, 0.0)

    private val searchRange by number("Search Range", 64.0, 4.0, 200.0, 1.0, 0, unit = "b")
    val speed by number("Speed", 1.5, 0.1, 15.0, 0.1, 1)
    val predict by boolean("Predict", true)
    val predictMode by mode("Predict Mode", "Simple", listOf("Simple", "Extrapolation"), isVisible = { predict })
    val predictStrength by number("Predict", 4.0, 0.5, 20.0, 0.1, 1, isVisible = { predict })
    val renderPath by boolean("Render Path", true)
    val leave by boolean("Leave", false)
    val leaveDistance by number("Leave Dist", 8.0, 4.0, 20.0, 0.5, 1, unit = "b", isVisible = { leave })
    val attackDistance by number("Attack Dist", 4.0, 1.0, 6.0, 0.1, 1, unit = "b", isVisible = { leave })

    private var playerRef: LocalPlayer? = null
    private var levelRef: ClientLevel? = null
    private var target: LivingEntity? = null
    private var lastTarget: LivingEntity? = null
    private var renderPredicted: Vec3? = null
    private var renderRegistered = false
    private val extrapolator = EntityExtrapolation()
    private var motion: Vec3? = null
    private var route: List<Vec3> = emptyList()
    private var waypoint = 0
    private var plannedTarget = Vec3.ZERO
    private var nextPlan = 0
    private var actualGoalUntil = 0
    private var cachedRetreatGoal: Vec3? = null
    private var cachedRetreatTick = 0
    private var leavePhase = 0

    fun getMotion(player: LocalPlayer): Vec3? =
        if (isEnabled() && player === playerRef && mc.level === levelRef) motion else null

    override fun onEnable() {
        super.onEnable()
        if (!renderRegistered) {
            LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
                if (!isEnabled() || !inGame || !renderPath) return@register
                val currentTarget = target ?: return@register
                if (!currentTarget.isAlive) return@register
                val player = mc.player ?: return@register

                val currentRoute = route
                val pathColor = ThemeManager.currentTheme.primary
                if (currentRoute.isNotEmpty() && waypoint < currentRoute.size) {
                    var prev = player.position().add(0.0, 0.2, 0.0)
                    for (i in waypoint until currentRoute.size) {
                        val pt = currentRoute[i].add(0.0, 0.2, 0.0)
                        Gizmos.line(prev, pt, pathColor.with(a = 230).argb, 2.5f).setAlwaysOnTop()
                        prev = pt
                    }
                }

                val targetPos = renderPredicted ?: plannedTarget
                val halfW = currentTarget.bbWidth / 2.0
                val targetBox = AABB(
                    targetPos.x - halfW, targetPos.y, targetPos.z - halfW,
                    targetPos.x + halfW, targetPos.y + currentTarget.bbHeight, targetPos.z + halfW
                )
                Gizmos.cuboid(targetBox, GizmoStyle.stroke(pathColor.with(a = 220).argb, 2.0f)).setAlwaysOnTop()
            }
            renderRegistered = true
        }
    }

    override fun onDisable() = reset()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    @Commando(priority = -1)
    fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player
        val level = mc.level
        if (player == null || level == null || !player.isAlive || player.isSpectator || player.isPassenger
            || !player.connection.connection.isConnected || FreeCameraModule.isEnabled()
            || (PhaseModule.isEnabled() && PhaseModule.mode == "Vanilla")) {
            reset()
            return
        }
        if (player !== playerRef || level !== levelRef) {
            reset()
            playerRef = player
            levelRef = level
        }

        val selected = selectTarget(player, level)
        if (target !== selected) {
            if (lastTarget != null && lastTarget !== selected) {
                HvhTargetPredict.reset(lastTarget)
                extrapolator.clear()
            }
            lastTarget = selected
            target = selected
            actualGoalUntil = 0
            cachedRetreatGoal = null
            clearRoute()
        }
        if (selected == null) {
            motion = null
            renderPredicted = null
            return
        }
        motion = Vec3.ZERO
        if (mc.gui.screen() != null) return

        val targetPos = if (predict) {
            if (predictMode == "Extrapolation") {
                extrapolator.update(selected)
                extrapolator.getExtrapolatedPos(selected, predictStrength.toFloat(), false)
            } else {
                HvhTargetPredict.predict(selected, predictStrength)
            }
        } else {
            selected.position()
        }
        renderPredicted = targetPos

        val position = player.position()
        val phase = when {
            !leave -> 0
            player.getAttackStrengthScale(0.5f) < COOLDOWN_READY -> 1
            else -> 2
        }
        if (phase != leavePhase) {
            leavePhase = phase
            actualGoalUntil = 0
            cachedRetreatGoal = null
            clearRoute()
        }
        when (phase) {
            1 -> {
                val targetDistance = position.distanceTo(targetPos)
                if (targetDistance >= leaveDistance) {
                    cachedRetreatGoal = null
                    clearRoute()
                    motion = Vec3.ZERO
                } else {
                    flyTo(
                        player, level, position,
                        retreatGoal(level, player, position, targetPos, targetDistance, player.tickCount),
                        null
                    )
                }
            }
            2 -> {
                if (position.distanceTo(targetPos) <= attackDistance) {
                    clearRoute()
                    motion = Vec3.ZERO
                } else {
                    flyTo(player, level, position, approachGoal(level, player, position, targetPos), selected.position())
                }
            }
            else -> flyTo(player, level, position, targetPos, selected.position())
        }
    }

    private fun flyTo(
        player: LocalPlayer,
        level: ClientLevel,
        position: Vec3,
        targetPos: Vec3,
        fallbackPos: Vec3?
    ) {
        var usingActualGoal = fallbackPos != null && player.tickCount < actualGoalUntil
        var goalPos = if (usingActualGoal) fallbackPos!! else targetPos
        var navigation = FlightPathfinder(level, player, goalPos)
        if (!navigation.isPassable(goalPos)) {
            if (fallbackPos == null) {
                clearRoute()
                motion = Vec3.ZERO
                return
            }
            goalPos = fallbackPos
            navigation = FlightPathfinder(level, player, goalPos)
            usingActualGoal = true
        }
        if (navigation.arrived(position)) {
            clearRoute()
            motion = Vec3.ZERO
            return
        }

        val currentTick = player.tickCount
        val incomplete = route.isNotEmpty() && route[route.size - 1].distanceToSqr(plannedTarget) > 1.0e-6
        if (currentTick >= nextPlan && (route.isEmpty() || waypoint >= route.size
                || plannedTarget.distanceToSqr(goalPos) >= REPLAN_DISTANCE_SQ
                || (incomplete && position.distanceToSqr(route[route.size - 1]) <= 1.0))) {
            route = navigation.find(position, incomplete)
            val complete = route.isNotEmpty() && route[route.size - 1].distanceToSqr(goalPos) <= 1.0e-6
            if (!complete && !usingActualGoal && navigation.searchExhausted() && fallbackPos != null) {
                actualGoalUntil = currentTick + 20
                goalPos = fallbackPos
                navigation = FlightPathfinder(level, player, goalPos)
                route = navigation.find(position, false)
            }
            waypoint = 0
            plannedTarget = goalPos
            nextPlan = currentTick + if (route.isEmpty()) 4 else 2
            if (route.isEmpty()) {
                motion = Vec3.ZERO
                return
            }
        }
        if (route.isEmpty()) {
            motion = Vec3.ZERO
            return
        }

        while (waypoint < route.size - 1 && position.distanceToSqr(route[waypoint]) <= 0.01) {
            waypoint++
        }

        val toDest = route[waypoint].subtract(position)
        val dist = toDest.length()
        if (dist < 1.0e-5) {
            if (waypoint < route.size - 1) waypoint++
            motion = Vec3.ZERO
            return
        }

        val desired = if (dist <= speed) toDest else toDest.scale(speed / dist)
        val step = if (dist > speed * 1.5) {
            val previous = player.deltaMovement
            val blended = previous.scale(1.0 - BLEND).add(desired.scale(BLEND))
            val length = blended.length()
            if (length > speed) blended.scale(speed / length) else if (length > 1.0e-6) blended else desired
        } else {
            desired
        }

        val safe = navigation.clampMove(position, step)
        if (safe.lengthSqr() >= step.lengthSqr() - 1.0e-9) {
            motion = safe
            return
        }

        val direct = navigation.clampMove(position, desired)
        if (direct.lengthSqr() >= desired.lengthSqr() - 1.0e-9) {
            motion = direct
            return
        }

        clearRoute()
        motion = Vec3.ZERO
    }

    private fun approachGoal(level: ClientLevel, player: LocalPlayer, position: Vec3, targetPos: Vec3): Vec3 {
        val offset = position.subtract(targetPos)
        val length = offset.length()
        if (length < 1.0e-6) return targetPos
        var distance = attackDistance
        while (distance >= 1.0) {
            val candidate = targetPos.add(offset.scale(distance / length))
            if (FlightPathfinder(level, player, candidate).isPassable(candidate)) return candidate
            distance -= 0.5
        }
        return targetPos
    }

    private fun retreatGoal(
        level: ClientLevel,
        player: LocalPlayer,
        position: Vec3,
        targetPos: Vec3,
        targetDistance: Double,
        tick: Int
    ): Vec3 {
        val cached = cachedRetreatGoal
        if (cached != null && tick - cachedRetreatTick < RETREAT_RECHECK_TICKS
            && position.distanceToSqr(cached) > 0.25) return cached

        val remaining = leaveDistance - targetDistance
        val up = position.add(0.0, remaining, 0.0)
        val upNavigation = FlightPathfinder(level, player, up)
        val goal = if (upNavigation.isPassable(up) && upNavigation.isClear(position, up)) {
            up
        } else {
            retreatCandidate(level, player, position, targetPos, targetDistance, remaining) ?: up
        }
        cachedRetreatGoal = goal
        cachedRetreatTick = tick
        return goal
    }

    private fun retreatCandidate(
        level: ClientLevel,
        player: LocalPlayer,
        position: Vec3,
        targetPos: Vec3,
        targetDistance: Double,
        remaining: Double
    ): Vec3? {
        val radius = min(remaining, RETREAT_SEARCH_RADIUS)
        if (radius < 1.0e-3) return null
        val climb = min(remaining, RETREAT_CLIMB)
        val away = horizontalAwayDirection(position, targetPos, player)
        var best: Vec3? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (heightFactor in RETREAT_HEIGHTS) {
            val dy = climb * heightFactor
            for (index in 0 until 8) {
                val angle = Math.toRadians(index * 45.0)
                val cosAngle = cos(angle)
                val sinAngle = sin(angle)
                val dx = away.x * cosAngle - away.z * sinAngle
                val dz = away.x * sinAngle + away.z * cosAngle
                val candidate = Vec3(
                    position.x + dx * radius,
                    position.y + dy,
                    position.z + dz * radius
                )
                val navigation = FlightPathfinder(level, player, candidate)
                if (!navigation.isPassable(candidate)) continue
                val score = dy + candidate.distanceTo(targetPos) - targetDistance
                    + if (navigation.isClear(position, candidate)) RETREAT_CLEAR_BONUS else 0.0
                if (score > bestScore) {
                    bestScore = score
                    best = candidate
                }
            }
        }
        return best
    }

    private fun horizontalAwayDirection(position: Vec3, targetPos: Vec3, player: LocalPlayer): Vec3 {
        val dx = position.x - targetPos.x
        val dz = position.z - targetPos.z
        val length = hypot(dx, dz)
        if (length > 1.0e-4) return Vec3(dx / length, 0.0, dz / length)
        val yaw = Math.toRadians(player.yRot.toDouble())
        return Vec3(sin(yaw), 0.0, -cos(yaw))
    }

    private fun selectTarget(player: LocalPlayer, level: ClientLevel): LivingEntity? {
        val maxDistanceSq = searchRange * searchRange
        val auraTarget = HitAuraModule.currentTarget
        if (HitAuraModule.isEnabled() && auraTarget != null && validTarget(auraTarget, player, level, maxDistanceSq)) {
            return auraTarget
        }
        val locked = target
        if (locked is Player && validTarget(locked, player, level, maxDistanceSq)) return locked

        var nearest: Player? = null
        var bestDistanceSq = maxDistanceSq
        for (candidate in level.players()) {
            val distanceSq = player.distanceToSqr(candidate)
            if (distanceSq > bestDistanceSq || !validTarget(candidate, player, level, maxDistanceSq)) continue
            nearest = candidate
            bestDistanceSq = distanceSq
        }
        return nearest
    }

    private fun validTarget(entity: LivingEntity, player: LocalPlayer, level: ClientLevel, maxDistanceSq: Double): Boolean =
        entity !== player && entity.isAlive && !entity.isSpectator && !entity.isRemoved
            && level.getEntity(entity.id) === entity && player.distanceToSqr(entity) <= maxDistanceSq
            && (entity !is Player || (!FriendRepository.isFriend(entity) && !AntiBotModule.isBot(entity)))

    private fun clearRoute() {
        route = emptyList()
        waypoint = 0
        nextPlan = 0
    }

    private fun reset() {
        if (lastTarget != null) {
            HvhTargetPredict.reset(lastTarget)
        }
        lastTarget = null
        playerRef = null
        levelRef = null
        target = null
        motion = null
        renderPredicted = null
        actualGoalUntil = 0
        cachedRetreatGoal = null
        leavePhase = 0
        extrapolator.clear()
        clearRoute()
    }
}
