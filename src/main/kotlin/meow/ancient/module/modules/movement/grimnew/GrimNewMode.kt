package meow.ancient.module.modules.movement.grimnew

import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import meow.ancient.module.setting.ModeSetting
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.event.Event
import net.minecraft.resources.Identifier

internal const val GRIM_NEW = "GrimNew"

internal class GrimNewMode(
    private val module: Module,
    private val mode: ModeSetting,
    private val controller: MovementDriver,
    private val blocked: () -> Boolean,
    private val configure: () -> Unit
) {
    private companion object {
        var owner: Module? = null
    }

    private val fast = module.boolean("Fast", false) { mode.isMode(GRIM_NEW) }
    private val fastBoost = module.number("Fast Boost", 0.5, 0.1, 5.0, isVisible = { mode.isMode(GRIM_NEW) && fast.value })

    private fun syncFast() {
        controller.setFastBoost(if (fast.value) fastBoost.value else 0.0)
    }

    init {
        fast.addListener { syncFast() }
        fastBoost.addListener { syncFast() }
        mode.addListener { sync() }
        val phase = Identifier.fromNamespaceAndPath("ancient", "grim_${module.name.lowercase()}")
        ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(phase, Event.DEFAULT_PHASE)
        ClientTickEvents.START_CLIENT_TICK.register(phase) { client ->
            if (controller.isActive) {
                configure()
                controller.onClientTick(client)
            }
        }
        ClientTickEvents.START_LEVEL_TICK.register {
            if (!module.isEnabled() || !mode.isMode(GRIM_NEW)) return@register
            if (blocked()) {
                if (controller.isActive) controller.setActive(false)
                return@register
            }
            if (!controller.isActive) sync()
            controller.onLevelStart(mc)
            if (!controller.isActive) module.state = false
        }
        ClientTickEvents.END_LEVEL_TICK.register {
            if (controller.isActive) controller.onLevelEnd(mc)
        }
    }

    fun sync() {
        if (!module.isEnabled() || !mode.isMode(GRIM_NEW)) {
            if (owner === module) {
                owner = null
                controller.setActive(false)
            }
            return
        }
        if (owner !== module) owner?.state = false
        owner = module
        syncFast()
        configure()
        controller.setActive(true)
    }
}
