package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.util.pathfinder.PathRenderer
import meow.ancient.client.util.pathfinder.flight.FlightPathfinder
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.modules.movement.PhaseModule
import meow.ancient.module.modules.render.FreeCameraModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object FlyCommand : Command(
    name = "fly",
    description = "Flies to coordinates at the specified speed in blocks per tick",
    syntax = "fly <x> <y> <z> <speed> | fly stop"
) {
    private class Flight(val player: LocalPlayer, val level: ClientLevel, val goal: Vec3, val speed: Double) {
        var navigator = FlightPathfinder(level, player, goal)
        var motion = Vec3.ZERO
        var lastPosition = player.position()
        var stalledTicks = 0
    }

    private var flight: Flight? = null

    fun getMotion(player: LocalPlayer): Vec3? = flight?.takeIf { it.player === player && it.level === mc.level }?.motion

    override fun execute(args: Array<String>) {
        if (args.size == 1 && args[0].equals("stop", true)) {
            if (flight == null) return ChatUtil.info("No active flight.")
            stop()
            return ChatUtil.info("Flight stopped.")
        }
        if (args.size != 4) return sendUsage()
        val player = mc.player ?: return
        val level = mc.level ?: return
        val x = coordinate(args[0], player.x) ?: return sendUsage()
        val y = coordinate(args[1], player.y) ?: return sendUsage()
        val z = coordinate(args[2], player.z) ?: return sendUsage()
        val speed = args[3].toDoubleOrNull() ?: return sendUsage()
        if (speed !in 0.1..15.0) return ChatUtil.error("Speed must be 0.1–15 blocks per tick.")
        if (!canFly(player)) return ChatUtil.error("Cannot fly in the current state.")
        val goal = Vec3(x, y, z)
        val next = Flight(player, level, goal, speed)
        if (!next.navigator.inBounds(goal)) return ChatUtil.error("Destination is outside world bounds.")
        if (next.navigator.goalLoaded() && !next.navigator.isPassable(goal)) {
            return ChatUtil.error("Destination is blocked.")
        }
        NavigationManager.stop()
        flight = next
        ChatUtil.info("Flying to ($x, $y, $z) at $speed blocks per tick.")
    }

    private fun canFly(player: LocalPlayer) = player.isAlive && !player.isSpectator && !player.isPassenger &&
        player.connection.connection.isConnected && !FreeCameraModule.isEnabled() &&
        !(PhaseModule.isEnabled() && PhaseModule.mode == "Vanilla")

    internal fun render() {
        val active = flight ?: return
        PathRenderer.flight(active.player.position(), active.navigator.route)
    }

    internal fun stop() {
        val active = flight ?: return
        flight = null
        if (active.player === mc.player && active.level === mc.level) active.player.deltaMovement = Vec3.ZERO
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        flight = null
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        val active = flight ?: return
        val player = active.player
        if (player !== mc.player || active.level !== mc.level || !canFly(player)) return stop()
        val position = player.position()
        val goal = active.goal
        if (position.distanceToSqr(goal) < 1.0e-8) {
            stop()
            return ChatUtil.success("Destination reached.")
        }
        val navigation = active.navigator
        if (!navigation.inBounds(goal) || navigation.goalLoaded() && !navigation.isPassable(goal)) {
            stop()
            return ChatUtil.error("Destination is no longer accessible.")
        }
        if (position.distanceToSqr(active.lastPosition) < 1.0e-8) {
            active.stalledTicks++
            if (active.stalledTicks >= 100) {
                stop()
                return ChatUtil.error("Flight stopped: no progress.")
            }
        } else {
            active.lastPosition = position
            active.stalledTicks = 0
        }
        active.motion = navigation.nextMotion(position, active.speed)
        if (navigation.exhausted) {
            if (navigation.goalLoaded()) {
                stop()
                return ChatUtil.error("No route found.")
            }
            active.navigator = FlightPathfinder(active.level, player, goal)
        }
    }
}
