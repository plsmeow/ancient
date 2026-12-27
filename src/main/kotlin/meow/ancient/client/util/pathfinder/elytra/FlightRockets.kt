package meow.ancient.client.util.pathfinder.elytra

import meow.ancient.mixin.FireworkRocketEntityAccessor
import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.projectile.FireworkRocketEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import kotlin.math.ceil

internal class FlightRockets(private val player: LocalPlayer, private val level: ClientLevel) {
    private var nextBoost = 0

    fun checkReady(): String? = when {
        player.isUsingItem -> "Finish using the held item before taking off."
        usable(player.offhandItem) || (0..8).any { usable(player.inventory.getItem(it)) } -> null
        else -> missingRocket() ?: "Wait for the firework cooldown before taking off."
    }

    private fun missingRocket(): String? {
        if (safeRocket(player.offhandItem) || (0..8).any { safeRocket(player.inventory.getItem(it)) }) return null
        return "Put non-explosive fireworks in your hotbar or offhand."
    }

    fun boost(): String? {
        if (player.tickCount < nextBoost || player.isUsingItem) return null
        if (level.entitiesForRendering().any {
                it is FireworkRocketEntity && !it.isRemoved &&
                    (it as FireworkRocketEntityAccessor).`ancient$getAttachedToEntity`() === player
            }) return null
        val gameMode = Minecraft.getInstance().gameMode ?: return "Cannot use fireworks outside a game."
        val inventory = player.inventory
        val previous = inventory.selectedSlot
        val offhand = usable(player.offhandItem)
        val slot = if (offhand || usable(player.mainHandItem)) previous else
            (0..8).firstOrNull { usable(inventory.getItem(it)) } ?: return missingRocket()
        val hand = if (offhand) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
        if (slot != previous) inventory.selectedSlot = slot
        try {
            val result = gameMode.useItem(player, hand)
            if (!result.consumesAction()) return "Could not use a firework while gliding."
            if (result is InteractionResult.Success && result.shouldSwing()) {
                player.swing(hand, SwingAnimation.DEFAULT, false)
            }
            nextBoost = player.tickCount + ceil(PathFinderModule.rocketDelay).toInt()
        } finally {
            if (slot != previous) inventory.selectedSlot = previous
        }
        return null
    }

    private fun usable(stack: ItemStack) = safeRocket(stack) && !player.cooldowns.isOnCooldown(stack)

    private fun safeRocket(stack: ItemStack) = stack.`is`(Items.FIREWORK_ROCKET) &&
        stack.get(DataComponents.FIREWORKS)?.explosions().isNullOrEmpty()
}
