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
package meow.ancient.client.navigation.baritone.pathing.movement.movements

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.LADDER_DOWN_ONE_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.FALL_N_BLOCKS_COST
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.module.modules.movement.NoWebModule
import com.google.common.collect.ImmutableSet
import net.minecraft.world.level.block.Blocks

open class MovementDownward(baritone: IBaritone, start: BetterBlockPos, end: BetterBlockPos) : Movement(baritone, start, end, arrayOf(end)) {
    private var numTicks = 0

    override fun reset() {
        super.reset()
        numTicks = 0
    }

    override fun calculateCost(context: CalculationContext): Double = cost(context, src.x, src.y, src.z)

    override fun calculateValidPositions(): Set<BetterBlockPos> = ImmutableSet.of(src, dest)

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        if (ctx.playerFeet().equals(dest)) {
            return state.setStatus(MovementStatus.SUCCESS)
        } else if (!playerInValidPosition()) {
            return state.setStatus(MovementStatus.UNREACHABLE)
        }
        val diffX = ctx.player().position().x - (dest.x + 0.5)
        val diffZ = ctx.player().position().z - (dest.z + 0.5)
        val ab = Math.sqrt(diffX * diffX + diffZ * diffZ)
        if (NoWebModule.isEnabled() && BlockStateInterface.getBlock(ctx, dest) === Blocks.COBWEB) {
            state.setInput(Input.SNEAK, true)
        } else if (numTicks++ < 10 && ab < 0.2) return state
        MovementHelper.moveTowards(ctx, state, positionsToBreak[0])
        return state
    }

    companion object {
        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double {
            if (!context.allowDownward) return COST_INF
            if (!MovementHelper.canWalkOn(context, x, y - 2, z)) return COST_INF
            val down = context.get(x, y - 1, z)
            val downBlock = down.block
            return if (downBlock === Blocks.LADDER || downBlock === Blocks.VINE) {
                LADDER_DOWN_ONE_COST
            } else if (context.noWeb && downBlock === Blocks.COBWEB) {
                context.noWebDownCost
            } else {
                FALL_N_BLOCKS_COST[1] + MovementHelper.getMiningDurationTicks(context, x, y - 1, z, down, false)
            }
        }
    }
}
