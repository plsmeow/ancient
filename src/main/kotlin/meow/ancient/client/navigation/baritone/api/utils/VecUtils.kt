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

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BaseFireBlock
import net.minecraft.world.phys.Vec3

class VecUtils private constructor() {
    companion object {
        @JvmStatic fun calculateBlockCenter(world: Level, pos: BlockPos): Vec3 {
            val cleanPos = if (pos is BetterBlockPos) BlockPos(pos.x, pos.y, pos.z) else pos
            val state = world.getBlockState(cleanPos)
            val shape = state.getCollisionShape(world, cleanPos)
            if (shape.isEmpty) return getBlockPosCenter(cleanPos)
            val xDiff = (shape.min(Direction.Axis.X) + shape.max(Direction.Axis.X)) / 2.0
            var yDiff = (shape.min(Direction.Axis.Y) + shape.max(Direction.Axis.Y)) / 2.0
            val zDiff = (shape.min(Direction.Axis.Z) + shape.max(Direction.Axis.Z)) / 2.0
            if (xDiff.isNaN() || yDiff.isNaN() || zDiff.isNaN()) throw IllegalStateException("$state $cleanPos $shape")
            if (state.block is BaseFireBlock) yDiff = 0.0
            return Vec3(cleanPos.x + xDiff, cleanPos.y + yDiff, cleanPos.z + zDiff)
        }
        @JvmStatic fun getBlockPosCenter(pos: BlockPos): Vec3 = Vec3(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5)
        @JvmStatic fun distanceToCenter(pos: BlockPos, x: Double, y: Double, z: Double): Double {
            val dx = pos.x + 0.5 - x
            val dy = pos.y + 0.5 - y
            val dz = pos.z + 0.5 - z
            return Math.sqrt(dx * dx + dy * dy + dz * dz)
        }
        @JvmStatic fun entityDistanceToCenter(entity: Entity, pos: BlockPos): Double =
            distanceToCenter(pos, entity.position().x, entity.position().y, entity.position().z)
        @JvmStatic fun entityFlatDistanceToCenter(entity: Entity, pos: BlockPos): Double =
            distanceToCenter(pos, entity.position().x, pos.y + 0.5, entity.position().z)
    }
}
