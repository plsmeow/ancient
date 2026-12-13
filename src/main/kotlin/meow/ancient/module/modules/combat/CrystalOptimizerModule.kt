package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.boss.enderdragon.EndCrystal

object CrystalOptimizerModule : Module(
    name = "CrystalOptimizer",
    category = COMBAT
) {
    val fastBreak by boolean("Fast Break", true)

    fun onCrystalAttacked(crystal: Entity) {
        if (!isEnabled() || !inGame || !fastBreak) return
        if (crystal is EndCrystal) {
            crystal.discard()
            mc.level?.removeEntity(crystal.id, Entity.RemovalReason.DISCARDED)
        }
    }
}
