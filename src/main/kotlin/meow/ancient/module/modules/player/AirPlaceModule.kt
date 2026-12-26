package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.world.item.BlockItem
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

object AirPlaceModule : Module("AirPlace", PLAYER) {
    fun shouldConvertMiss(type: HitResult.Type): Boolean {
        if (!isEnabled() || type != HitResult.Type.MISS) return false
        val player = mc.player ?: return false
        if (mc.level == null || mc.gameMode == null || player.isDeadOrDying || player.isSpectator) return false
        val hit = mc.hitResult as? BlockHitResult ?: return false
        if (hit.type != HitResult.Type.MISS) return false
        return player.mainHandItem.item is BlockItem || player.offhandItem.item is BlockItem
    }
}
