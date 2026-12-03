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

package meow.ancient.client.navigation.baritone.pathing.movement

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.pathing.movement.movements.*
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import net.minecraft.core.Direction

enum class Moves(@JvmField val xOffset: Int, @JvmField val yOffset: Int, @JvmField val zOffset: Int,
    @JvmField val dynamicXZ: Boolean, @JvmField val dynamicY: Boolean) {
    DOWNWARD(0, -1, 0) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementDownward(context.getBaritone(), src, src.below())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementDownward.cost(context, x, y, z)
    },
    PILLAR(0, 1, 0) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementPillar(context.getBaritone(), src, src.above())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementPillar.cost(context, x, y, z)
    },
    TRAVERSE_NORTH(0, 0, -1) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementTraverse(context.getBaritone(), src, src.north())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementTraverse.cost(context, x, y, z, x, z - 1)
    },
    TRAVERSE_SOUTH(0, 0, 1) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementTraverse(context.getBaritone(), src, src.south())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementTraverse.cost(context, x, y, z, x, z + 1)
    },
    TRAVERSE_EAST(1, 0, 0) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementTraverse(context.getBaritone(), src, src.east())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementTraverse.cost(context, x, y, z, x + 1, z)
    },
    TRAVERSE_WEST(-1, 0, 0) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementTraverse(context.getBaritone(), src, src.west())
        override fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = MovementTraverse.cost(context, x, y, z, x - 1, z)
    },
    ASCEND_NORTH(0, 1, -1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementAscend.create(context, src, src.x, src.z - 1)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementAscend.cost(context, x, y, z, x, z - 1, result) }
    },
    ASCEND_SOUTH(0, 1, 1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementAscend.create(context, src, src.x, src.z + 1)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementAscend.cost(context, x, y, z, x, z + 1, result) }
    },
    ASCEND_EAST(1, 1, 0, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementAscend.create(context, src, src.x + 1, src.z)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementAscend.cost(context, x, y, z, x + 1, z, result) }
    },
    ASCEND_WEST(-1, 1, 0, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementAscend.create(context, src, src.x - 1, src.z)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementAscend.cost(context, x, y, z, x - 1, z, result) }
    },
    DESCEND_EAST(1, -1, 0, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return if (res.y == src.y - 1) MovementDescend(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
            else MovementFall(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDescend.cost(context, x, y, z, x + 1, z, result) }
    },
    DESCEND_WEST(-1, -1, 0, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return if (res.y == src.y - 1) MovementDescend(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
            else MovementFall(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDescend.cost(context, x, y, z, x - 1, z, result) }
    },
    DESCEND_NORTH(0, -1, -1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return if (res.y == src.y - 1) MovementDescend(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
            else MovementFall(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDescend.cost(context, x, y, z, x, z - 1, result) }
    },
    DESCEND_SOUTH(0, -1, 1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return if (res.y == src.y - 1) MovementDescend(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
            else MovementFall(context.getBaritone(), src, BetterBlockPos(res.x, res.y, res.z))
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDescend.cost(context, x, y, z, x, z + 1, result) }
    },
    DIAGONAL_NORTHEAST(1, 0, -1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return MovementDiagonal(context.getBaritone(), src, Direction.NORTH, Direction.EAST, res.y - src.y)
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDiagonal.cost(context, x, y, z, x + 1, z - 1, result) }
    },
    DIAGONAL_NORTHWEST(-1, 0, -1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return MovementDiagonal(context.getBaritone(), src, Direction.NORTH, Direction.WEST, res.y - src.y)
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDiagonal.cost(context, x, y, z, x - 1, z - 1, result) }
    },
    DIAGONAL_SOUTHEAST(1, 0, 1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return MovementDiagonal(context.getBaritone(), src, Direction.SOUTH, Direction.EAST, res.y - src.y)
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDiagonal.cost(context, x, y, z, x + 1, z + 1, result) }
    },
    DIAGONAL_SOUTHWEST(-1, 0, 1, false, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement {
            val res = MutableMoveResult()
            apply(context, src.x, src.y, src.z, res)
            return MovementDiagonal(context.getBaritone(), src, Direction.SOUTH, Direction.WEST, res.y - src.y)
        }
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementDiagonal.cost(context, x, y, z, x - 1, z + 1, result) }
    },
    PARKOUR_NORTH(0, 0, -4, true, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementParkour.cost(context, src, Direction.NORTH)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementParkour.cost(context, x, y, z, Direction.NORTH, result) }
    },
    PARKOUR_SOUTH(0, 0, 4, true, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementParkour.cost(context, src, Direction.SOUTH)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementParkour.cost(context, x, y, z, Direction.SOUTH, result) }
    },
    PARKOUR_EAST(4, 0, 0, true, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementParkour.cost(context, src, Direction.EAST)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementParkour.cost(context, x, y, z, Direction.EAST, result) }
    },
    PARKOUR_WEST(-4, 0, 0, true, true) {
        override fun apply0(context: CalculationContext, src: BetterBlockPos): Movement = MovementParkour.cost(context, src, Direction.WEST)
        override fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) { MovementParkour.cost(context, x, y, z, Direction.WEST, result) }
    };

    constructor(x: Int, y: Int, z: Int) : this(x, y, z, false, false)
    abstract fun apply0(context: CalculationContext, src: BetterBlockPos): Movement
    open fun apply(context: CalculationContext, x: Int, y: Int, z: Int, result: MutableMoveResult) {
        if (dynamicXZ || dynamicY) throw UnsupportedOperationException("Movements with dynamic offset must override `apply`")
        result.x = x + xOffset
        result.y = y + yOffset
        result.z = z + zOffset
        result.cost = cost(context, x, y, z)
    }
    open fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double = throw UnsupportedOperationException("Movements must override `cost` or `apply`")
}
