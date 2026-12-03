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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.cache.IWorldData
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.utils.IPlayerController
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RayTraceUtils
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult

class BaritonePlayerContext(private val baritone: Baritone, private val mc: Minecraft) : IPlayerContext {
    private val playerController: IPlayerController = BaritonePlayerController(mc)

    override fun minecraft(): Minecraft = mc
    override fun player(): LocalPlayer = nullablePlatform(mc.player)
    override fun playerController(): IPlayerController = playerController
    override fun world(): Level = nullablePlatform(mc.level)
    override fun worldData(): IWorldData = nullablePlatform(baritone.getWorldProvider().getCurrentWorld())

    override fun viewerPos(): BetterBlockPos {
        val entity: Entity? = mc.getCameraEntity()
        return if (entity == null) playerFeet() else BetterBlockPos.from(entity.blockPosition())!!
    }

    override fun playerRotations(): Rotation = baritone.getLookBehavior().getEffectiveRotation().orElseGet { super<IPlayerContext>.playerRotations() }
    override fun objectMouseOver(): HitResult = RayTraceUtils.rayTraceTowards(player(), playerRotations(), playerController().getBlockReachDistance())

    @Suppress("UNCHECKED_CAST")
    private fun <T> nullablePlatform(value: T?): T = value as T
}
