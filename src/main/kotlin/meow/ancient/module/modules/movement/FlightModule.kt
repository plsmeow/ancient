package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.navigation.BaritoneIntegration
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.extensions.movementForward
import meow.ancient.client.extensions.movementSideways
import meow.ancient.client.util.movement.MoveUtil
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object FlightModule : Module(
    name = "Flight",
    category = MOVEMENT,
    description = "Flight module with multi-server bypasses"
) {
    val modeSetting = mode("Mode", "Vanilla", listOf("Vanilla", "Vulcan", "Vulcan XZ"))
    val mode by modeSetting

    val speed = number("Speed", 1.0, 0.1, 40.0, 0.1, 1, isVisible = { mode == "Vanilla" })
    val vulcanXzSpeed = number("Speed", 1.0, 0.1, 40.0, 0.1, 1, isVisible = { mode == "Vulcan XZ" })
    val antiKick = boolean("Anti-Kick", true)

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
        movementOverridden = false
        super.onDisable()
    }

    @Commando(priority = -2)
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame) return
        val player = mc.player ?: return
        if (FlyTargetModule.getMotion(player) != null || (PhaseModule.isEnabled() && PhaseModule.mode == "Vanilla") || BaritoneIntegration.isControllingMovement(player)) {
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


    private fun handleVanilla() {
        val player = mc.player ?: return
        val velY = when {
            mc.options.keyJump.isDown -> speed.value * 0.5
            mc.options.keyShift.isDown -> -speed.value * 0.5
            antiKick.value && player.tickCount % 40 == 0 -> -0.0313
            else -> 0.0
        }

        val forward = player.input.movementForward
        val strafe = player.input.movementSideways

        if (forward != 0f || strafe != 0f) {
            val angle = atan2(-strafe.toDouble(), forward.toDouble())
            val finalYaw = Math.toRadians(player.yRot.toDouble()) + angle
            val s = speed.value
            player.deltaMovement = Vec3(-sin(finalYaw) * s, velY, cos(finalYaw) * s)
        } else {
            player.deltaMovement = Vec3(0.0, velY, 0.0)
        }
    }

    private fun handleVulcan() {
        val player = mc.player ?: return
        val downwards = mc.options.keyShift.isDown
        val upwards = mc.options.keyJump.isDown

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

        val forward = player.input.movementForward
        val strafe = player.input.movementSideways

        if (forward != 0f || strafe != 0f) {
            val angle = atan2(-strafe.toDouble(), forward.toDouble())
            val finalYaw = Math.toRadians(player.yRot.toDouble()) + angle
            val s = vulcanXzSpeed.value
            player.deltaMovement = Vec3(-sin(finalYaw) * s, 0.0, cos(finalYaw) * s)
        } else {
            player.deltaMovement = Vec3(0.0, 0.0, 0.0)
        }
    }

}
