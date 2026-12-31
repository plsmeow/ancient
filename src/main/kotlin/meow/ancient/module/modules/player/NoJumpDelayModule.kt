package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import sweetie.evaware.flora.api.Commando

object NoJumpDelayModule : Module(
    name = "NoJumpDelay",
    category = PLAYER
) {
    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            player.noJumpDelay = 0
        }
    }
}
