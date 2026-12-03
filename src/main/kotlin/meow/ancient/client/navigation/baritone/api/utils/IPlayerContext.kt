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

import meow.ancient.client.navigation.baritone.api.cache.IWorldData
import meow.ancient.client.navigation.baritone.api.utils.IPlayerController
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.SlabBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.Optional
import java.util.stream.Stream
import java.util.stream.StreamSupport

interface IPlayerContext {
    fun minecraft(): Minecraft
    fun player(): LocalPlayer
    fun playerController(): IPlayerController
    fun world(): Level

    fun entities(): Iterable<Entity> = (world() as ClientLevel).entitiesForRendering()
    fun entitiesStream(): Stream<Entity> = StreamSupport.stream(entities().spliterator(), false)
    fun worldData(): IWorldData
    fun objectMouseOver(): HitResult?

    fun playerFeet(): BetterBlockPos {
        val feet = BetterBlockPos(player().position().x, player().position().y + 0.1251, player().position().z)
        try {
            if (world().getBlockState(feet).block is SlabBlock) return feet.above()
        } catch (_: NullPointerException) {
        }
        return feet
    }

    fun playerFeetAsVec(): Vec3 = Vec3(player().position().x, player().position().y, player().position().z)
    fun playerHead(): Vec3 = Vec3(player().position().x, player().position().y + player().eyeHeight, player().position().z)
    fun playerMotion(): Vec3 = player().deltaMovement
    fun viewerPos(): BetterBlockPos
    fun playerRotations(): Rotation = Rotation(player().yRot, player().xRot)

    fun getSelectedBlock(): Optional<BlockPos> {
        val result = objectMouseOver()
        if (result != null && result.type == HitResult.Type.BLOCK) return Optional.of((result as BlockHitResult).blockPos)
        return Optional.empty()
    }

    fun isLookingAt(pos: BlockPos): Boolean = getSelectedBlock() == Optional.of(pos)

    companion object {
        @Deprecated("")
        @JvmStatic fun eyeHeight(ifSneaking: Boolean): Double = if (ifSneaking) 1.27 else 1.62
    }
}
