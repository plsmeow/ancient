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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.LADDER_UP_ONE_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.JUMP_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.VecUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.module.modules.movement.NoWebModule
import meow.ancient.module.modules.movement.ScaffoldModule
import com.google.common.collect.ImmutableSet
import net.minecraft.world.level.block.*
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.SlabType

open class MovementPillar(baritone: IBaritone, start: BetterBlockPos, end: BetterBlockPos) : Movement(baritone, start, end, arrayOf(start.above(2)), start) {
    override fun calculateCost(context: CalculationContext): Double = cost(context, src.x, src.y, src.z)
    override fun calculateValidPositions(): Set<BetterBlockPos> = ImmutableSet.of(src, dest)

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        if (ctx.playerFeet().y < src.y) return state.setStatus(MovementStatus.UNREACHABLE)
        val fromDown = BlockStateInterface.get(ctx, src)
        if (MovementHelper.isWater(fromDown) && MovementHelper.isWater(ctx, dest)) {
            state.setTarget(MovementState.MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(dest), ctx.playerRotations()), false))
            val destCenter = VecUtils.getBlockPosCenter(dest)
            if (Math.abs(ctx.player().position().x - destCenter.x) > 0.2 || Math.abs(ctx.player().position().z - destCenter.z) > 0.2) state.setInput(Input.MOVE_FORWARD, true)
            if (ctx.playerFeet().equals(dest)) return state.setStatus(MovementStatus.SUCCESS)
            return state
        }
        if (NoWebModule.isEnabled() && fromDown.block === Blocks.COBWEB) {
            if (ctx.playerFeet().equals(dest)) return state.setStatus(MovementStatus.SUCCESS)
            MovementHelper.moveTowards(ctx, state, dest)
            state.setInput(Input.JUMP, true)
            return state
        }
        val ladder = MovementHelper.isClimbable(fromDown.block)
        val rotation = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(positionToPlace!!), ctx.playerRotations())
        if (!ladder) state.setTarget(MovementState.MovementTarget(ctx.playerRotations().withPitch(rotation.getPitch()), true))
        var blockIsThere = MovementHelper.canWalkOn(ctx, src) || ladder
        if (ladder) {
            if (ctx.playerFeet().equals(dest)) return state.setStatus(MovementStatus.SUCCESS)
            MovementHelper.moveTowards(ctx, state, dest)
            state.setInput(Input.JUMP, true)
            return state
        } else {
            if (!(baritone as Baritone).getInventoryBehavior().selectThrowawayForLocation(true, src.x, src.y, src.z) && !ScaffoldModule.selectBlockSlot(true)) return state.setStatus(MovementStatus.UNREACHABLE)
            state.setInput(Input.SNEAK, true)
            val diffX = ctx.player().position().x - (dest.x + 0.5)
            val diffZ = ctx.player().position().z - (dest.z + 0.5)
            val dist = Math.sqrt(diffX * diffX + diffZ * diffZ)
            val flatMotion = Math.sqrt(ctx.player().deltaMovement.x * ctx.player().deltaMovement.x + ctx.player().deltaMovement.z * ctx.player().deltaMovement.z)
            if (dist > 0.17) {
                state.setInput(Input.MOVE_FORWARD, true)
                state.setTarget(MovementState.MovementTarget(rotation, true))
            } else if (flatMotion < 0.05) {
                state.setInput(Input.JUMP, ctx.player().position().y < dest.y)
            }
            if (!blockIsThere) {
                val frState = BlockStateInterface.get(ctx, src)
                val fr = frState.block
                if (!(fr is AirBlock || frState.canBeReplaced())) {
                    RotationUtils.reachable(ctx, src, ctx.playerController().getBlockReachDistance()).map { rot -> MovementState.MovementTarget(rot, true) }.ifPresent(state::setTarget)
                    state.setInput(Input.JUMP, false)
                    state.setInput(Input.CLICK_LEFT, true)
                    blockIsThere = false
                } else if (ctx.player().isCrouching && (ctx.isLookingAt(src.below()) || ctx.isLookingAt(src)) && ctx.player().position().y > dest.y + 0.1) {
                    state.setInput(Input.CLICK_RIGHT, true)
                }
            }
        }
        if (ctx.playerFeet().equals(dest) && blockIsThere) return state.setStatus(MovementStatus.SUCCESS)
        return state
    }

    override fun prepared(state: MovementState): Boolean {
        if (ctx.playerFeet().equals(src) || ctx.playerFeet().equals(src.below())) {
            val block = BlockStateInterface.getBlock(ctx, src.below())
            if (MovementHelper.isClimbable(block)) state.setInput(Input.SNEAK, true)
        }
        if (MovementHelper.isWater(ctx, dest.above())) return true
        return super.prepared(state)
    }

    companion object {
        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int): Double {
            val fromState = context.get(x, y, z)
            val from = fromState.block
            val ladder = MovementHelper.isClimbable(from)
            val fromDown = context.get(x, y - 1, z)
            if (!ladder) {
                if (MovementHelper.isClimbable(fromDown.block)) return COST_INF
                if (fromDown.block is SlabBlock && fromDown.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) return COST_INF
            }
            val toBreak = context.get(x, y + 2, z)
            val toBreakBlock = toBreak.block
            if (toBreakBlock is FenceGateBlock) return COST_INF
            var srcUp: BlockState? = null
            if (MovementHelper.isWater(toBreak) && MovementHelper.isWater(fromState)) {
                srcUp = context.get(x, y + 1, z)
                if (MovementHelper.isWater(srcUp)) return LADDER_UP_ONE_COST
            }
            if (context.noWeb && from === Blocks.COBWEB) {
                if (toBreakBlock === Blocks.COBWEB || MovementHelper.canWalkThrough(context, x, y + 2, z, toBreak)) {
                    return context.noWebUpCost
                }
            }
            var placeCost = 0.0
            if (!ladder) {
                placeCost = context.costOfPlacingAt(x, y, z, fromState)
                if (placeCost >= COST_INF) return COST_INF
                if (fromDown.block is AirBlock) placeCost += 0.1
            }
            if ((MovementHelper.isLiquid(fromState) && !MovementHelper.canPlaceAgainst(context, x, y - 1, z, fromDown)) || (MovementHelper.isLiquid(fromDown) && !MovementHelper.isWaterloggedSolidTop(fromDown) && context.assumeWalkOnWater)) return COST_INF
            if ((from === Blocks.LILY_PAD || from is CarpetBlock) && !fromDown.fluidState.isEmpty) return COST_INF
            var hardness = MovementHelper.getMiningDurationTicks(context, x, y + 2, z, toBreak, true)
            if (hardness >= COST_INF) return COST_INF
            if (hardness != 0.0) {
                if (MovementHelper.isClimbable(toBreakBlock)) {
                    hardness = 0.0
                } else {
                    val check = context.get(x, y + 3, z)
                    if (check.block is FallingBlock) {
                        if (srcUp == null) srcUp = context.get(x, y + 1, z)
                        if (toBreakBlock !is FallingBlock || srcUp.block !is FallingBlock) return COST_INF
                    }
                }
            }
            return if (ladder) LADDER_UP_ONE_COST + hardness * 5 else JUMP_ONE_BLOCK_COST + placeCost + context.jumpPenalty + hardness
        }
    }
}
