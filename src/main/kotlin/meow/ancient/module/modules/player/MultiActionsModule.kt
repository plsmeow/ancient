package meow.ancient.module.modules.player

import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.movement.MoveUtil
import meow.ancient.module.Module
import net.minecraft.world.phys.HitResult

object MultiActionsModule : Module("MultiActions", PLAYER) {
    private val place by boolean("Placing While Breaking", true)
    private val attack by boolean("Attacking While Using", true)
    private val mine by boolean("Breaking While Using", true)

    private fun manualUse() = mc.options.keyUse.isDown && MoveUtil.isKeyPressed(mc.options.keyUse)

    fun allowUse() = isEnabled() && place && manualUse() && MoveUtil.isKeyPressed(mc.options.keyAttack)

    fun allowClick(): Boolean {
        if (!isEnabled() || !manualUse()) return false
        return if (mc.hitResult?.type == HitResult.Type.BLOCK) mine else attack
    }

    fun allowMining(held: Boolean) = isEnabled() && mine && manualUse() &&
        (if (held) MoveUtil.isKeyPressed(mc.options.keyAttack) else mc.gameMode?.isDestroying == true)
}
