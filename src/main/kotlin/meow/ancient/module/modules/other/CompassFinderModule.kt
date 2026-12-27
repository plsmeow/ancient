package meow.ancient.module.modules.other

import com.google.common.collect.MapMaker
import meow.ancient.client.command.CommandManager
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.mixin.TrackedWaypointPositionAccessor
import meow.ancient.module.Module
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.Vec3i
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlin.math.sqrt

object CompassFinderModule : Module("CompassFinder", OTHER) {
    private data class Target(val name: String, val position: Vec3i, val distanceSquared: Double)
    private data class Action(val level: WeakReference<ClientLevel>, val command: String)

    private val actions = MapMaker().weakKeys().makeMap<ClickEvent.SuggestCommand, Action>()
    private val playerName = Regex("[a-zA-Z0-9_]{1,16}")

    override fun onEnable() {
        setEnabled(false, false)
        val player = mc.player ?: return
        val level = mc.level ?: return
        val connection = player.connection
        val targets = mutableListOf<Target>()
        val imprecise = mutableListOf<String>()
        connection.waypointManager.forEachWaypoint(player) { waypoint ->
            val uuid = waypoint.id().left().orElse(null) ?: return@forEachWaypoint
            if (uuid == player.uuid) return@forEachWaypoint
            val name = connection.getPlayerInfo(uuid)?.profile?.name?.takeIf(playerName::matches) ?: uuid.toString()
            val position = (waypoint as? TrackedWaypointPositionAccessor)?.getVector()
            if (position == null) {
                imprecise += name
            } else {
                targets += Target(name, position, position.distSqr(player.blockPosition()))
            }
        }

        if (targets.isEmpty() && imprecise.isEmpty()) {
            ChatUtil.info("§dCompassFinder §8· §7На панели локатора нет игроков")
            return
        }
        ChatUtil.info("§dCompassFinder §8· §7Точные координаты: §f${targets.size} из ${targets.size + imprecise.size}")
        targets.sortBy { it.distanceSquared }
        for (target in targets) player.sendSystemMessage(row(target, level))
        if (imprecise.isNotEmpty()) ChatUtil.raw("  §7Без точных координат: §f${imprecise.joinToString()}")
    }

    private fun row(target: Target, level: ClientLevel): Component {
        val theme = M3Theme.current
        val pos = target.position
        val coordinates = "${pos.x} ${pos.y} ${pos.z}"
        val command = "way add ${target.name} $coordinates"
        val click = ClickEvent.SuggestCommand(CommandManager.prefix + command)
        actions[click] = Action(WeakReference(level), command)
        val tooltip = Component.literal("Сохранить метку ${target.name}\n${click.command()}")
        val button = Style.EMPTY.withColor(theme.tertiary.toTextColor())
            .withClickEvent(click).withHoverEvent(HoverEvent.ShowText(tooltip))
        return text("  ${target.name}", theme.primary)
            .append(text("  ${sqrt(target.distanceSquared).roundToInt()} м", theme.onSurfaceVariant))
            .append(text("  $coordinates  ", theme.onSurface))
            .append(Component.literal("[+ Метка]").setStyle(button))
    }

    private fun text(value: String, color: Color4b) =
        Component.literal(value).setStyle(Style.EMPTY.withColor(color.toTextColor()))

    fun handleClick(click: ClickEvent?): Boolean {
        if (click !is ClickEvent.SuggestCommand) return false
        val action = actions[click] ?: return false
        if (action.level.get() !== mc.level) {
            ChatUtil.error("Метка из другого мира. Запусти CompassFinder заново")
        } else {
            CommandManager.execute(action.command)
        }
        return true
    }
}
