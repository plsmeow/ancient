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

package meow.ancient.client.navigation.baritone.utils.player

import meow.ancient.client.navigation.baritone.api.utils.IPlayerController
import meow.ancient.client.navigation.baritone.utils.accessor.IPlayerControllerMP
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult

class BaritonePlayerController(private val mc: Minecraft) : IPlayerController {
    override fun syncHeldItem() { (mc.gameMode as IPlayerControllerMP).callSyncCurrentPlayItem() }
    override fun hasBrokenBlock(): Boolean = !(mc.gameMode as IPlayerControllerMP).isHittingBlock()
    override fun onPlayerDamageBlock(pos: BlockPos, side: Direction): Boolean = mc.gameMode!!.continueDestroyBlock(pos, side)
    override fun resetBlockRemoving() { mc.gameMode!!.stopDestroyBlock() }
    override fun windowClick(windowId: Int, slotId: Int, mouseButton: Int, type: ContainerInput, player: Player) {
        mc.gameMode!!.handleContainerInput(windowId, slotId, mouseButton, type, player)
    }
    override fun getGameType(): GameType = mc.gameMode!!.getPlayerMode()
    override fun processRightClickBlock(player: LocalPlayer, world: Level, hand: InteractionHand, result: BlockHitResult): InteractionResult = mc.gameMode!!.useItemOn(player, hand, result)
    override fun processRightClick(player: LocalPlayer, world: Level, hand: InteractionHand): InteractionResult = mc.gameMode!!.useItem(player, hand)
    override fun clickBlock(loc: BlockPos, face: Direction): Boolean = mc.gameMode!!.startDestroyBlock(loc, face)
    override fun setHittingBlock(hittingBlock: Boolean) { (mc.gameMode as IPlayerControllerMP).setIsHittingBlock(hittingBlock) }
}
