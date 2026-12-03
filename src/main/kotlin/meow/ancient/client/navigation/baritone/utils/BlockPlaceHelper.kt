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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.module.modules.player.NoDelayModule
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

open class BlockPlaceHelper internal constructor(private val ctx: IPlayerContext) {
    private var rightClickTimer = 0
    open fun tick(rightClickRequested: Boolean) {
        if (rightClickTimer > 0) {
            rightClickTimer--
            return
        }
        val mouseOver = ctx.objectMouseOver()
        if (!rightClickRequested || ctx.player().isHandsBusy || mouseOver == null || mouseOver.type != HitResult.Type.BLOCK) return
        rightClickTimer = if (NoDelayModule.isEnabled() && NoDelayModule.place) 0 else Baritone.settings().rightClickSpeed.value - BASE_PLACE_DELAY
        for (hand in InteractionHand.values()) {
            if (ctx.playerController().processRightClickBlock(ctx.player(), ctx.world(), hand, mouseOver as BlockHitResult) == InteractionResult.SUCCESS) {
                ctx.player().swing(hand, SwingAnimation.DEFAULT, false)
                return
            }
            if (!ctx.player().getItemInHand(hand).isEmpty && ctx.playerController().processRightClick(ctx.player(), ctx.world(), hand) == InteractionResult.SUCCESS) return
        }
    }
    companion object {
        private const val BASE_PLACE_DELAY = 1
    }
}
