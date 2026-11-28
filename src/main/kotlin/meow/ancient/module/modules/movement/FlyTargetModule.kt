package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.movement.FlightPathfinder
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.AntiBotModule
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.render.FreeCameraModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.sqrt

object FlyTargetModule : Module("Fly Target", MOVEMENT, "Flies to a target while routing around blocks") {
    private val searchRange by number("Search Range", 64.0, 4.0, 200.0, 1.0, 0, unit = "b")
    private val speed by number("Speed", 0.8, 0.1, 2.0, 0.1, 1)
    private val stopDistance by number("Stop Distance", 2.0, 1.0, 5.0, 0.1, 1, unit = "b")

    private var playerRef: LocalPlayer? = null
    private var levelRef: ClientLevel? = null
    private var target: LivingEntity? = null
    private var motion: Vec3? = null
    private var route: List<Vec3> = emptyList()
    private var waypoint = 0
    private var plannedTarget = Vec3.ZERO
    private var plannedStopDistance = 0.0
    private var nextPlan = 0

    fun getMotion(player: LocalPlayer): Vec3? =
        if (isEnabled() && player === playerRef && mc.level === levelRef) motion else null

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
            target = selected
            clearRoute()
        }
        if (selected == null) {
            motion = null
            return
        }
        motion = Vec3.ZERO
        if (mc.gui.screen() != null) return

        val position = player.position()
        val targetFeet = selected.position()
        val navigation = FlightPathfinder(level, player, targetFeet, selected.boundingBox.center, stopDistance)
        if (navigation.arrived(position)) {
            clearRoute()
            return
        }

        while (waypoint < route.size && position.distanceToSqr(route[waypoint]) <= 1.0e-6) waypoint++
        val currentTick = player.tickCount
        if (currentTick >= nextPlan && (waypoint == route.size || plannedTarget.distanceToSqr(targetFeet) >= 1.0
                || plannedStopDistance != stopDistance)) {
            route = navigation.find(position)
            waypoint = 0
            plannedTarget = targetFeet
            plannedStopDistance = stopDistance
            nextPlan = currentTick + if (route.isEmpty()) 8 else 4
            while (waypoint < route.size && position.distanceToSqr(route[waypoint]) <= 1.0e-6) waypoint++
        }
        if (waypoint == route.size) return

        val destination = route[waypoint]
        val distanceSq = position.distanceToSqr(destination)
        if (distanceSq < 1.0e-8) return
        val maxStep = speed
        val direction = destination.subtract(position)
        val step = if (distanceSq <= maxStep * maxStep) direction else direction.scale(maxStep / sqrt(distanceSq))
        if (!navigation.canMoveBy(position, step)) {
            route = emptyList()
            waypoint = 0
            return
        }
        motion = step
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
        playerRef = null
        levelRef = null
        target = null
        motion = null
        clearRoute()
    }
}
