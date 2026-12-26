package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.mixin.TrackedWaypointPositionAccessor
import meow.ancient.module.Module
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.ChatFormatting
import net.minecraft.world.waypoints.TrackedWaypoint


object CompassFinderModule : Module("CompassFinder", OTHER) {
    override fun onEnable() {
        val player = mc.player ?: return
        val connection = player.connection
        val entries = mutableListOf<Pair<String, TrackedWaypoint>>()
        connection.waypointManager.forEachWaypoint(player) { waypoint ->
            val uuid = waypoint.id().left().orElse(null) ?: return@forEachWaypoint
            val name = connection.getPlayerInfo(uuid)?.profile?.name ?: uuid.toString()
            entries += name to waypoint
        }
        if (entries.isEmpty()) {
            ChatUtil.info("CompassFinder: Locator Bar не передал данные об игроках")
            return
        }
        for ((name, waypoint) in entries) {
            val position = (waypoint as? TrackedWaypointPositionAccessor)?.getVector()
            if (position == null) {
                ChatUtil.info("$name — Locator Bar не передал точные координаты")
                continue
            }
            val command = "/way add $name ${position.x} ${position.y} ${position.z}"
            val line = Component.literal("$name - ${position.x} ${position.y} ${position.z} ")
                .append(Component.literal("[waypoint]").setStyle(
                    Style.EMPTY.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(ClickEvent.RunCommand(command))
                        .withHoverEvent(HoverEvent.ShowText(Component.literal("Поставить waypoint на координатах Locator Bar")))
                ))
            player.sendSystemMessage(line)
        }
    }
}
