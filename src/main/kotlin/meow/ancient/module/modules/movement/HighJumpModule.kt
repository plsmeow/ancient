package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.sqrt

object HighJumpModule : Module(
    name = "High Jump",
    category = MOVEMENT
) {
    val modeSetting = mode("Mode", "Grim Shulker", listOf("Grim Shulker"))
    val mode by modeSetting

    val shulkerJumpY = number("Shulker Y", 1.0, 0.5, 5.0, 0.1, 1, isVisible = { mode == "Grim Shulker" })

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (NavigationManager.steering) return
        if (!inGame) return
        if (mode == "Grim Shulker") {
            handleGrimShulker()
        }
    }


    private fun handleGrimShulker() {
        val player = mc.player ?: return
        val level = mc.level ?: return
        val origin = player.blockPosition()

        for (pos in BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(1, 1, 1))) {
            val be = level.getBlockEntity(pos) as? ShulkerBoxBlockEntity ?: continue
            val stage = be.animationStatus
            if (stage != ShulkerBoxBlockEntity.AnimationStatus.OPENING && stage != ShulkerBoxBlockEntity.AnimationStatus.OPENED) continue

            val dx = player.x - (pos.x + 0.5)
            val dz = player.z - (pos.z + 0.5)
            if (sqrt(dx * dx + dz * dz) > 1.0) continue

            player.deltaMovement = Vec3(player.deltaMovement.x, shulkerJumpY.value, player.deltaMovement.z)
            break
        }
    }

}
