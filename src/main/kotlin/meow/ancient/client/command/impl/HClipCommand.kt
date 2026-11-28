package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.safeRun
import meow.ancient.client.util.movement.WindTpUtil
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.world.phys.Vec3
import kotlin.math.cos
import kotlin.math.sin

object HClipCommand : Command(
    name = "hclip",
    description = "Teleport horizontally forward or backward",
    syntax = "hclip <offset> [bypass] [n]",
    aliases = listOf("hc")
) {
    override fun execute(args: Array<String>) {
        if (args.isEmpty()) {
            sendUsage()
            return
        }

        val offset = args[0].toDoubleOrNull()
        if (offset == null) {
            ChatUtil.error("Invalid offset number '${args[0]}'")
            return
        }
        val bypass = if (args.size > 1) args[1].lowercase() else "simple"
        val n = if (args.size > 2) args[2].toDoubleOrNull() else null

        safeRun {
            val yawRad = Math.toRadians(player.yRot.toDouble())
            val dx = -sin(yawRad) * offset
            val dz = cos(yawRad) * offset
            val destination = Vec3(player.x + dx, player.y, player.z + dz)
            val ok = WindTpUtil.teleport(this@HClipCommand, destination, bypass, n, allowWind = true)
            if (ok) {
                val sign = if (offset >= 0) "+$offset" else "$offset"
                val modeLabel = if (bypass != "simple") " [$bypass]" else ""
                ChatUtil.success("Teleported $sign blocks horizontally$modeLabel")
            }
        } ?: run {
            ChatUtil.error("Cannot execute hclip: not in game!")
        }
    }
}
