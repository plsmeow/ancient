package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.safeRun
import meow.ancient.client.util.movement.WindTpUtil
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.world.phys.Vec3

object TpCommand : Command(
    name = "tp",
    description = "Teleports to coordinates or to a player in render distance",
    syntax = "tp <x y z | player_name> [bypass] [n]",
    aliases = listOf("teleport")
) {
    private val KNOWN_MODES = setOf("simple", "bypass", "step", "vault", "wind")

    override fun execute(args: Array<String>) {
        if (args.isEmpty()) {
            sendUsage()
            return
        }

        safeRun {
            var destination: Vec3? = null
            var bypass = "simple"
            var n: Double? = null

            val isCoords = if (args.size >= 3) {
                val secondIsMode = args[1].lowercase() in KNOWN_MODES
                if (secondIsMode) {
                    false
                } else {
                    val x = parseCoord(args[0], player.x)
                    val y = parseCoord(args[1], player.y)
                    val z = parseCoord(args[2], player.z)
                    if (x != null && y != null && z != null) {
                        destination = Vec3(x, y, z)
                        if (args.size > 3) {
                            if (args[3].lowercase() in KNOWN_MODES) {
                                bypass = args[3].lowercase()
                                if (args.size > 4) n = args[4].toDoubleOrNull()
                            } else {
                                n = args[3].toDoubleOrNull()
                            }
                        }
                        true
                    } else {
                        false
                    }
                }
            } else {
                false
            }

            if (!isCoords) {
                val targetName = args[0]
                val targetPlayer = level.players().firstOrNull {
                    it !== player && (it.name.string.equals(targetName, ignoreCase = true)
                        || it.gameProfile.name.equals(targetName, ignoreCase = true))
                }
                if (targetPlayer == null) {
                    ChatUtil.error("Player '$targetName' not found in loaded area!")
                    return@safeRun
                }
                destination = targetPlayer.position()
                if (args.size > 1) {
                    if (args[1].lowercase() in KNOWN_MODES) {
                        bypass = args[1].lowercase()
                        if (args.size > 2) n = args[2].toDoubleOrNull()
                    } else {
                        n = args[1].toDoubleOrNull()
                    }
                }
            }

            val targetPos = destination ?: return@safeRun
            val ok = WindTpUtil.teleport(this@TpCommand, targetPos, bypass, n, allowWind = true)
            if (ok) {
                val modeLabel = if (bypass != "simple") " [$bypass]" else ""
                ChatUtil.success("Teleported to (${targetPos.x.toInt()}, ${targetPos.y.toInt()}, ${targetPos.z.toInt()})$modeLabel")
            }
        } ?: run {
            ChatUtil.error("Cannot execute tp: not in game!")
        }
    }

    private fun parseCoord(token: String, current: Double): Double? {
        if (token == "~") return current
        if (token.startsWith("~")) {
            val delta = token.substring(1).toDoubleOrNull() ?: return null
            return current + delta
        }
        return token.toDoubleOrNull()
    }
}
