package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.MaceTargetModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3

object ElytraMotionModule : Module(
    name = "Elytra Motion",
    category = MOVEMENT
) {
    private val freeze by boolean("Freeze", true)
    private val freezeDistance by number("Freeze Distance", 2.5, 1.5, 3.0, 0.1, 1, "m", isVisible = { freeze })

    fun shouldStop(player: LocalPlayer, target: LivingEntity, origin: Vec3): Boolean {
        if (!isEnabled() || NavigationManager.steering || !freeze || !player.isFallFlying || !HitAuraModule.isEnabled() || !player.isAlive ||
            player.isPassenger || player.isSpectator || MaceTargetModule.controlledTarget() != null ||
            !target.isAlive || target.isRemoved || target.level() !== player.level()) return false

        val nearest = RotationUtil.getNearestPoint(origin, target.boundingBox)
        return origin.distanceTo(nearest) <= freezeDistance && !HitAuraModule.canPredictElytra(player, target)
    }

    fun adjust(player: LocalPlayer): Vec3? {
        val target = HitAuraModule.currentTarget ?: return null
        return Vec3.ZERO.takeIf { shouldStop(player, target, player.position()) }
    }
}
