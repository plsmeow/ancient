package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.safeRun
import meow.ancient.client.util.movement.WindTpUtil
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.world.phys.Vec3

object VClipCommand : Command(
    name = "vclip",
    description = "Teleport vertically by a specified number of blocks",
    syntax = "vclip <offset> [bypass] [n]",
    aliases = listOf("vc")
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
        if (bypass == "wind") {
            ChatUtil.error("Wind mode is not available for vclip!")
            return
        }
        val n = if (args.size > 2) args[2].toDoubleOrNull() else null

        safeRun {
            val destination = Vec3(player.x, player.y + offset, player.z)
            val ok = WindTpUtil.teleport(this@VClipCommand, destination, bypass, n, allowWind = false)
            if (ok) {
                val sign = if (offset >= 0) "+$offset" else "$offset"
                val modeLabel = if (bypass != "simple") " [$bypass]" else ""
                ChatUtil.success("Teleported $sign blocks vertically$modeLabel")
            }
        } ?: run {
            ChatUtil.error("Cannot execute vclip: not in game!")
        }
    }
}
