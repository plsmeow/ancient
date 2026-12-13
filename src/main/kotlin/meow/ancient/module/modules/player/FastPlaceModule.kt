package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.setting.MinecraftPickerCatalogs
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import sweetie.evaware.flora.api.Commando

object FastPlaceModule : Module("FastPlace", PLAYER) {
    private val delay by number("Delay", 0.0, 0.0, 4.0, 1.0, 0, unit = "t")
    private val filter by mode("Filter", "Blocks", listOf("Blocks", "Selected", "All"))
    private val items by picker("Items", emptySet(), MinecraftPickerCatalogs.items) { filter == "Selected" }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        val ticks = delay.toInt()
        if (mc.rightClickDelay <= ticks) return
        val player = mc.player ?: return
        if (matches(player.mainHandItem) || matches(player.offhandItem)) mc.rightClickDelay = ticks
    }

    private fun matches(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        return when (filter) {
            "Blocks" -> stack.item is BlockItem
            "Selected" -> BuiltInRegistries.ITEM.getKey(stack.item).toString() in items
            else -> true
        }
    }
}
