package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.module.Module
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Items
import kotlin.math.abs
import kotlin.math.ceil

object MaceKillModule : Module(
    name = "MaceKill",
    category = COMBAT
) {
    val modeSetting = mode("Mode", "Default", listOf("Default", "Custom", "Calculate", "Matrix", "NCP", "Sample"))
    val mode by modeSetting
    val fallHeight = number("Fall Height", 20.0, 5.0, 150.0, 1.0, 0)
    val packetCount = number("Packets", 2.0, 1.0, 15.0, 1.0, 0, isVisible = { mode == "Custom" })
    val heightSeparator = number("Height Sep", 8.9, 0.1, 20.0, 0.1, 1, isVisible = { mode == "NCP" })

    fun canPrepareAttack(target: Entity): Boolean {
        if (!isEnabled() || target !is LivingEntity || !target.isAlive) return false
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val slot = SilentSwapUtil.serverSlot
        if (!player.isAlive || player.isPassenger || player.abilities.flying || player.isFallFlying
            || player.isInWater || player.isInLava || player.onClimbable()
            || slot !in 0..8 || !player.inventory.getItem(slot).`is`(Items.MACE)) return false
        return determineHeight(player, level) > 0
    }

    fun prepareAttack(target: Entity): Boolean {
        if (!canPrepareAttack(target)) return false
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val height = determineHeight(player, level)
        if (height <= 0) return false
        val x = player.x
        val y = player.y
        val z = player.z
        when (mode) {
            "Default" -> {
                sendTpPacket(player, x, y + height, z)
                sendTpPacket(player, x, y, z)
            }
            "Custom" -> runIterationMode(player, x, y, z, height, packetCount.value.toInt(), 0)
            "Calculate" -> runIterationMode(player, x, y, z, height, calcIterations(height), 0)
            "Sample" -> runIterationMode(player, x, y, z, height, calcIterations(height), 1)
            "Matrix" -> {
                val times = ceil(abs(height / 10.0)).toInt()
                repeat(times) { sendTpPacket(player, x, y, z) }
                sendTpPacket(player, x, y + height, z)
                sendTpPacket(player, x, y, z)
            }
            "NCP" -> {
                val packets = (height / heightSeparator.value).toInt()
                repeat(packets) { sendTpPacket(player, x, y, z) }
                sendTpPacket(player, x, y + height, z)
                repeat(packets) { sendTpPacket(player, x, y, z) }
            }
            else -> return false
        }
        sendTpPacket(player, x, y, z)
        player.connection.send(ServerboundClientTickEndPacket.INSTANCE)
        return true
    }

    private fun calcIterations(height: Int): Int =
        if (height < 11) 1 else if (height < 31) 2 else ceil(height / 10.0).toInt()

    private fun runIterationMode(
        player: net.minecraft.client.player.LocalPlayer,
        x: Double,
        y: Double,
        z: Double,
        height: Int,
        iterations: Int,
        decrement: Int
    ) {
        val count = (iterations - decrement).coerceAtLeast(1)
        if (!player.onGround()) {
            repeat(count) { sendTpPacket(player, x, y, z) }
            sendTpPacket(player, x, y + height, z)
            repeat(count) { sendTpPacket(player, x, y, z) }
        } else {
            repeat(count) { sendTpPacket(player, x, y + 0.5, z) }
            sendTpPacket(player, x, y + height, z)
            repeat(count) { sendTpPacket(player, x, y + 0.5, z) }
        }
    }

    private fun determineHeight(
        player: net.minecraft.client.player.LocalPlayer,
        level: net.minecraft.client.multiplayer.ClientLevel
    ): Int {
        val boundingBox = player.boundingBox
        for (height in fallHeight.value.toInt() downTo 1) {
            val sweptBox = boundingBox.expandTowards(0.0, height.toDouble(), 0.0)
            var clear = true
            for (shape in level.getBlockCollisions(player, sweptBox)) {
                if (shape.isEmpty) continue
                clear = false
                break
            }
            if (clear) return height
        }
        return 0
    }

    private fun sendTpPacket(
        player: net.minecraft.client.player.LocalPlayer,
        x: Double,
        y: Double,
        z: Double
    ) {
        player.connection.send(ServerboundMovePlayerPacket.Pos(x, y, z, false, player.horizontalCollision))
    }
}
