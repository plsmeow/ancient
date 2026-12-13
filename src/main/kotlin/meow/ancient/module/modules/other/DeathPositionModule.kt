package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.gps.Waypoint
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.event.events.PlayerCombatEvent
import meow.ancient.module.Module
import sweetie.evaware.flora.api.Commando

object DeathPositionModule : Module("DeathPosition", OTHER) {
    private val setWaypoint by boolean("Set Waypoint", true)

    @Commando
    fun onDeath(event: PlayerCombatEvent) {
        if (!event.self || event.kind != PlayerCombatEvent.Kind.DEATH) return
        val pos = mc.player?.blockPosition() ?: return
        val dimension = Waypoints.dimension ?: return
        ChatUtil.info("Место смерти: ${pos.x} ${pos.y} ${pos.z} (${dimension.substringAfter(':')})")
        if (setWaypoint) {
            Waypoints.put(Waypoint("Death", pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(), dimension))
        }
    }
}
