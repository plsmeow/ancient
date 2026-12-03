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

package meow.ancient.client.navigation.baritone.api.utils

import meow.ancient.client.navigation.baritone.api.BaritoneAPI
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

interface IPlayerController {
    fun syncHeldItem()
    fun hasBrokenBlock(): Boolean
    fun onPlayerDamageBlock(pos: BlockPos, side: Direction): Boolean
    fun resetBlockRemoving()
    fun windowClick(windowId: Int, slotId: Int, mouseButton: Int, type: ContainerInput, player: Player)
    fun getGameType(): GameType
    fun processRightClickBlock(player: LocalPlayer, world: Level, hand: InteractionHand, result: BlockHitResult): InteractionResult
    fun processRightClick(player: LocalPlayer, world: Level, hand: InteractionHand): InteractionResult
    fun clickBlock(loc: BlockPos, face: Direction): Boolean
    fun setHittingBlock(hittingBlock: Boolean)
    fun getBlockReachDistance(): Double = if (getGameType().isCreative) 5.0 else BaritoneAPI.getSettings().blockReachDistance.value.toDouble()
}
