/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.utils

import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.utils.accessor.IPlayerControllerMP
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

class BlockBreakHelper internal constructor(private val ctx: IPlayerContext) {
    private var wasHitting = false
    private var breakDelayTimer = 0
    fun stopBreakingBlock() {
        if (ctx.player() != null && wasHitting) {
            ctx.playerController().setHittingBlock(false)
            ctx.playerController().resetBlockRemoving()
            wasHitting = false
        }
    }
    fun tick(isLeftClick: Boolean) {
        if (breakDelayTimer > 0) {
            breakDelayTimer--
            return
        }
        val trace = ctx.objectMouseOver()
        val isBlockTrace = trace != null && trace.type == HitResult.Type.BLOCK
        if (isLeftClick && isBlockTrace) {
            val blockTrace = trace as BlockHitResult
            ctx.playerController().setHittingBlock(wasHitting)
            if (ctx.playerController().hasBrokenBlock()) {
                ctx.playerController().syncHeldItem()
                ctx.playerController().clickBlock(blockTrace.blockPos, blockTrace.direction)
                ctx.player().swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
            } else {
                if (ctx.playerController().onPlayerDamageBlock(blockTrace.blockPos, blockTrace.direction)) {
                    ctx.player().swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
                }
                if (ctx.playerController().hasBrokenBlock()) {
                    breakDelayTimer = BaritoneAPI.getSettings().blockBreakSpeed.value - BASE_BREAK_DELAY
                    (ctx.minecraft().gameMode as IPlayerControllerMP).setDestroyDelay(0)
                }
            }
            wasHitting = !ctx.playerController().hasBrokenBlock()
            ctx.playerController().setHittingBlock(false)
        } else {
            wasHitting = false
        }
    }
    companion object {
        private const val BASE_BREAK_DELAY = 1
    }
}
