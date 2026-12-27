package meow.ancient.client.util.pathfinder

import meow.ancient.client.command.impl.FlyCommand
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.pathfinder.elytra.ElytraFlight
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.MovementInputEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.modules.combat.SpearKillModule
import meow.ancient.module.modules.movement.PhaseModule
import meow.ancient.module.modules.other.PathFinderModule
import meow.ancient.module.modules.render.FreeCameraModule
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import sweetie.evaware.flora.api.Commando

internal interface NavigationMode {
    fun tick(): String?
    fun render()
    fun stop() {}
}

internal object NavigationManager {
    private class Session(val player: LocalPlayer, val level: ClientLevel, val controls: NavigationControls, val mode: NavigationMode)
    private var session: Session? = null
    val active get() = session != null
    val steering get() = active || mc.player?.let { FlyCommand.getMotion(it) } != null

    init {
        LevelRenderEvents.BEFORE_GIZMOS.register {
            if (PathFinderModule.renderPath && mc.level != null && mc.player != null) {
                session?.mode?.render()
                FlyCommand.render()
            }
        }
    }

    fun start(player: LocalPlayer, level: ClientLevel, create: (NavigationControls) -> NavigationMode) {
        if (FlyCommand.getMotion(player) != null) return ChatUtil.error("Stop fly before starting navigation.")
        val controls = NavigationControls(player)
        val mode = create(controls)
        stop()
        session = Session(player, level, controls, mode)
    }

    fun stop() {
        val current = session ?: return
        session = null
        current.mode.stop()
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = stop()

    @Commando
    fun onPreMovement(event: PlayerPreMovementEvent) {
        val flight = session?.mode as? ElytraFlight ?: return
        val error = ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(PathFinderModule)) { flight.applyBoost() }
        if (error != null) {
            stop()
            ChatUtil.error(error)
        }
    }

    @Commando(priority = -1)
    fun onInput(event: MovementInputEvent) {
        val current = session ?: return
        if (current.player === mc.player && current.level === mc.level) current.controls.apply(event.input)
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        val current = session ?: return
        val player = current.player
        current.controls.clear()
        if (player !== mc.player || current.level !== mc.level || !player.isAlive || player.isPassenger ||
            player.isSpectator || !player.connection.connection.isConnected || mc.gameMode == null) return stop()
        if (FreeCameraModule.isEnabled() || SpearKillModule.shouldOverrideMovement() ||
            (PhaseModule.isEnabled() && PhaseModule.mode == "Vanilla")) {
            stop()
            return ChatUtil.error("Navigation stopped: another module controls movement.")
        }
        if (player.isUsingItem) return
        val message = ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(PathFinderModule)) { current.mode.tick() }
        if (message != null) {
            stop()
            ChatUtil.info(message)
        }
    }
}
