package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.movement.MoveUtil.movementDown
import meow.ancient.client.util.movement.MoveUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PlayerMovementSentEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.movement.grimnew.GRIM_NEW
import meow.ancient.module.modules.movement.grimnew.GrimNewMode
import meow.ancient.module.modules.movement.grimnew.MovementHooks.FLIGHT
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object FlightModule : Module(
    name = "Flight",
    category = MOVEMENT
) {
    private const val GRIM = "Grim-2.3.73"
    val modeSetting = mode("Mode", "Vanilla", listOf("Vanilla", "Vulcan", "Vulcan XZ", GRIM, GRIM_NEW))
    val mode by modeSetting

    val speed = number("Speed", 1.0, 0.1, 40.0, 0.1, 1, isVisible = { mode == "Vanilla" })
    val vulcanXzSpeed = number("Speed", 1.0, 0.1, 40.0, 0.1, 1, isVisible = { mode == "Vulcan XZ" })
    val antiKick = boolean("Anti-Kick", true) { mode != GRIM && !modeSetting.isMode(GRIM_NEW) }
    private val grimSpeed by number("Grim Speed", 12.0, 4.0, 120.0, 0.5, unit = "BPS", isVisible = { modeSetting.isMode(GRIM_NEW) })
    private val ascendOnJump by boolean("AscendOnJump", true) { modeSetting.isMode(GRIM_NEW) }
    private val climbHeight by number("Climb Height", 10.0, 1.0, 15.0, 1.0, 0, isVisible = { modeSetting.isMode(GRIM_NEW) && ascendOnJump })
    private val autoLagInAir by boolean("AutoLagInAir", true) { mode == GRIM }
    private val airTick by number("AirTick", 3.0, 0.0, 12.0, 1.0, 0, isVisible = { mode == GRIM })

    private var grimStarted = false
    private var airTicks = 0
    @Volatile
    private var delayPings = false
    private val delayedPings = ArrayDeque<ClientboundPingPacket>()

    init {
        modeSetting.addListener { if (it != GRIM) resetGrim() }
    }

    private val grimNew = GrimNewMode(this, modeSetting, FLIGHT, { mc.player?.let(::movementBlocked) == true }) {
        FLIGHT.speedBps = grimSpeed.toFloat()
        FLIGHT.ascendOnJump = ascendOnJump
        FLIGHT.climbHeight = climbHeight.toInt()
    }

    private fun movementBlocked(player: LocalPlayer) =
        NavigationManager.active || FlyTargetModule.getMotion(player) != null ||
            (PhaseModule.isEnabled() && PhaseModule.mode == "Vanilla")

    private var vulcanStep = 0
    private var vulcanResetCount = 0
    private var vulcanSwitch = false
    private var vulcanDownwards = false
    private var vulcanStartHeight = 0.0
    private var lastMotionX = 0.0
    private var lastMotionZ = 0.0

    private var vulcanXzLockedY = 0.0
    private var movementOverridden = false

    override fun onEnable() {
        grimNew.sync()
        movementOverridden = false
        val player = mc.player ?: return
        vulcanStartHeight = player.y
        vulcanXzLockedY = player.y
        vulcanStep = 0
        vulcanResetCount = 0
        vulcanSwitch = false
        vulcanDownwards = false
    }

    override fun onDisable() {
        grimNew.sync()
        movementOverridden = false
        resetGrim()
        super.onDisable()
    }

    @Commando(priority = -2)
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame || modeSetting.isMode(GRIM_NEW)) return
        val player = mc.player ?: return
        if (movementBlocked(player)) {
            if (!movementOverridden && mode == GRIM) resetGrim()
            movementOverridden = true
            return
        }
        if (movementOverridden) {
            movementOverridden = false
            vulcanXzLockedY = player.y
            vulcanStartHeight = player.y
            vulcanStep = 0
            vulcanResetCount = 0
            vulcanSwitch = false
        }

        when (mode) {
            "Vanilla" -> handleVanilla()
            "Vulcan" -> handleVulcan()
            "Vulcan XZ" -> handleVulcanXz()
        }
    }


    @Commando
    fun onPreMovement(event: PlayerPreMovementEvent) {
        if (mode != GRIM || movementOverridden || grimStarted) return
        val player = mc.player ?: return
        airTicks = if (player.onGround()) 0 else airTicks + 1
        if (delayPings || (autoLagInAir && airTicks >= airTick)) {
            grimStarted = true
            sendFallFlying()
        }
    }

    @Commando
    fun onMovementSent(event: PlayerMovementSentEvent) {
        if (mode == GRIM && !movementOverridden && grimStarted) sendFallFlying()
    }

    private fun sendFallFlying() {
        val player = mc.player ?: return
        player.connection.send(ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING))
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val packet = event.packet
        if (packet !is ClientboundSetEntityMotionPacket && packet !is ClientboundPingPacket && packet !is ClientboundPlayerPositionPacket) return
        synchronized(delayedPings) {
            if (!isEnabled() || movementOverridden || mode != GRIM || event.cancel) return
            val player = mc.player ?: return
            when (packet) {
                is ClientboundSetEntityMotionPacket -> if (packet.id == player.id) delayPings = true
                is ClientboundPingPacket -> if (delayPings) {
                    delayedPings.addLast(packet)
                    event.cancel = true
                }
                is ClientboundPlayerPositionPacket -> flushPings()
            }
        }
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        resetGrim(disconnect = true)
    }

    private fun resetGrim(disconnect: Boolean = false) {
        grimStarted = false
        airTicks = 0
        synchronized(delayedPings) {
            delayPings = false
            if (disconnect) delayedPings.clear() else flushPings()
        }
    }

    private fun flushPings() {
        if (delayedPings.isEmpty()) return
        val connection = mc.connection
        val packets = delayedPings.toList()
        delayedPings.clear()
        if (connection == null) return
        mc.execute {
            if (mc.connection === connection) packets.forEach { it.handle(connection) }
        }
    }

    private fun handleVanilla() {
        val player = mc.player ?: return
        val velY = when {
            mc.options.keyJump.movementDown -> speed.value * 0.5
            mc.options.keyShift.movementDown -> -speed.value * 0.5
            antiKick.value && player.tickCount % 40 == 0 -> -0.0313
            else -> 0.0
        }

        player.deltaMovement = MoveUtil.movementVector(player, speed.value, velY)
    }

    private fun handleVulcan() {
        val player = mc.player ?: return
        val downwards = mc.options.keyShift.movementDown
        val upwards = mc.options.keyJump.movementDown

        if (player.onGround()) {
            vulcanStartHeight = player.y
            vulcanStep = 0
            vulcanDownwards = false
            vulcanResetCount = 0
            vulcanSwitch = false
            player.resetFallDistance()
            return
        }

        val currentY = player.y
        var motionX = player.deltaMovement.x
        var motionY = 0.0
        var motionZ = player.deltaMovement.z
        val deltaY = currentY - vulcanStartHeight

        vulcanStep++
        when (vulcanStep) {
            1 -> {
                if (deltaY < 0.073) {
                    if (deltaY > 0.0 || vulcanResetCount > 1) {
                        motionY = -deltaY
                    }
                    vulcanSwitch = true
                } else return
            }
            2 -> {
                player.connection.send(ServerboundMovePlayerPacket.StatusOnly(false, player.horizontalCollision))
            }
            3 -> {
                lastMotionX = motionX
                lastMotionZ = motionZ
                motionY = -deltaY + (if (vulcanSwitch) 0.015625 else if (upwards) 0.5 else 0.0625)
                if (upwards) vulcanStartHeight = currentY + motionY
            }
            4 -> {
                vulcanSwitch = !vulcanSwitch
                motionX = lastMotionX * 0.88
                motionY = if (downwards) (if (vulcanSwitch) -0.097000002 else -0.147000003) else -0.097000002
                motionZ = lastMotionZ * 0.88
                vulcanDownwards = downwards
                vulcanStep = if (downwards) vulcanStep - 1 else 1
            }
        }

        player.deltaMovement = Vec3(motionX, motionY, motionZ)
        player.resetFallDistance()
    }

    private fun handleVulcanXz() {
        val player = mc.player ?: return
        player.setPos(player.x, vulcanXzLockedY, player.z)

        player.deltaMovement = MoveUtil.movementVector(player, vulcanXzSpeed.value)
    }

}
