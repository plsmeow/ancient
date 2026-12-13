package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.gps.GpsRenderer
import meow.ancient.client.util.gps.Waypoint
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.client.util.other.ChatUtil

object WayCommand : Command(
    name = "way",
    description = "Метки текущего мира и навигация",
    syntax = "way add <имя> [x [y] z] | list | del <имя> | gps <имя> | clear",
    aliases = listOf("waypoint", "wp")
) {
    override fun execute(args: Array<String>) {
        val player = mc.player ?: return
        val dimension = Waypoints.dimension ?: return
        val name = args.getOrNull(1)?.trim().orEmpty()
        when (args.firstOrNull()?.lowercase()) {
            null, "list" -> {
                val points = Waypoints.points
                if (points.isEmpty()) return sendUsage()
                for (point in points) ChatUtil.info(point.describeIn(dimension))
            }
            "add", "set" -> {
                if (name.isBlank() || name.length > 48 || args.size !in listOf(2, 4, 5)) return sendUsage()
                val pos = player.blockPosition()
                val x = if (args.size == 2) pos.x.toDouble() else args[2].toDoubleOrNull()
                val y = if (args.size == 5) args[3].toDoubleOrNull() else pos.y.toDouble()
                val z = if (args.size == 2) pos.z.toDouble() else args.last().toDoubleOrNull()
                if (x == null || y == null || z == null || !x.isFinite() || !y.isFinite() || !z.isFinite()) {
                    return ChatUtil.error("Неверные координаты")
                }
                val point = Waypoint(name, x, y, z, dimension)
                Waypoints.put(point)
                ChatUtil.success(point.describeIn(dimension))
            }
            "del", "remove", "delete" -> {
                if (args.size != 2) return sendUsage()
                if (Waypoints.remove(name)) ChatUtil.success("Метка удалена: $name") else ChatUtil.error("Нет метки: $name")
            }
            "gps" -> {
                if (args.size != 2) return sendUsage()
                val point = Waypoints.get(name) ?: return ChatUtil.error("Нет метки: $name")
                GpsRenderer.setTarget(point.x, point.z, point.dimension)
                ChatUtil.success("GPS: ${point.describeIn(dimension)}")
            }
            "clear" -> {
                if (args.size != 1) return sendUsage()
                Waypoints.clear()
                ChatUtil.success("Метки этого мира удалены")
            }
            else -> sendUsage()
        }
    }
}
