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
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_OFF_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_OVER_SOUL_SAND_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.FALL_N_BLOCKS_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.CENTER_AFTER_FALL_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.LADDER_DOWN_ONE_COST
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import com.google.common.collect.ImmutableSet
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FallingBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3

open class MovementDescend(baritone: IBaritone, start: BetterBlockPos, end: BetterBlockPos) : Movement(baritone, start, end, arrayOf(end.above(2), end.above(), end), end.below()) {
    private var numTicks = 0
    @JvmField var forceSafeMode = false

    override fun reset() {
        super.reset()
        numTicks = 0
        forceSafeMode = false
    }

    open fun forceSafeMode() { forceSafeMode = true }

    override fun calculateCost(context: CalculationContext): Double {
        val result = MutableMoveResult()
        cost(context, src.x, src.y, src.z, dest.x, dest.z, result)
        if (result.y != dest.y) return COST_INF
        return result.cost
    }

    override fun calculateValidPositions(): Set<BetterBlockPos> = ImmutableSet.of(src, dest.above(), dest)

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        val playerFeet = ctx.playerFeet()
        val fakeDest = BlockPos(dest.x * 2 - src.x, dest.y, dest.z * 2 - src.z)
        if ((playerFeet.equals(dest) || playerFeet.equals(fakeDest)) && (MovementHelper.isLiquid(ctx, dest) || ctx.player().position().y - dest.y < 0.5)) return state.setStatus(MovementStatus.SUCCESS)
        if (!MovementHelper.openDoors(ctx, state, src, dest.above())) return state
        if (safeMode()) {
            val destX = (src.x + 0.5) * 0.17 + (dest.x + 0.5) * 0.83
            val destZ = (src.z + 0.5) * 0.17 + (dest.z + 0.5) * 0.83
            state.setTarget(MovementState.MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), Vec3(destX, dest.y.toDouble(), destZ), ctx.playerRotations()).withPitch(ctx.playerRotations().getPitch()), false)).setInput(Input.MOVE_FORWARD, true)
            return state
        }
        val diffX = ctx.player().position().x - (dest.x + 0.5)
        val diffZ = ctx.player().position().z - (dest.z + 0.5)
        val ab = Math.sqrt(diffX * diffX + diffZ * diffZ)
        val x = ctx.player().position().x - (src.x + 0.5)
        val z = ctx.player().position().z - (src.z + 0.5)
        val fromStart = Math.sqrt(x * x + z * z)
        state.setInput(Input.SNEAK, Baritone.settings().allowWalkOnMagmaBlocks.value && ctx.world().getBlockState(ctx.player().blockPosition().below()).`is`(Blocks.MAGMA_BLOCK) && !MovementHelper.hasFrostWalker(ctx))
        if (!playerFeet.equals(dest) || ab > 0.25) {
            if (numTicks++ < 20 && fromStart < 1.25) MovementHelper.moveTowards(ctx, state, fakeDest)
            else MovementHelper.moveTowards(ctx, state, dest)
        }
        return state
    }

    open fun safeMode(): Boolean {
        if (forceSafeMode) return true
        val into = dest.subtract(src.below()).offset(dest)
        if (skipToAscend()) return true
        var y = 0
        while (y <= 2) {
            if (MovementHelper.avoidWalkingInto(BlockStateInterface.get(ctx, into.above(y)))) return true
            y++
        }
        return false
    }

    open fun skipToAscend(): Boolean {
        val into = dest.subtract(src.below()).offset(dest)
        return !MovementHelper.canWalkThrough(ctx, BetterBlockPos(into)) && MovementHelper.canWalkThrough(ctx, BetterBlockPos(into).above()) && MovementHelper.canWalkThrough(ctx, BetterBlockPos(into).above(2))
    }

    companion object {
        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int, res: MutableMoveResult) {
            var totalCost = 0.0
            val destDown = context.get(destX, y - 1, destZ)
            totalCost += MovementHelper.getMiningDurationTicks(context, destX, y - 1, destZ, destDown, false)
            if (totalCost >= COST_INF) return
            totalCost += MovementHelper.getMiningDurationTicks(context, destX, y, destZ, false)
            if (totalCost >= COST_INF) return
            totalCost += MovementHelper.getMiningDurationTicks(context, destX, y + 1, destZ, true)
            if (totalCost >= COST_INF) return
            val fromDown = context.get(x, y - 1, z).block
            if (MovementHelper.isClimbable(fromDown)) return
            val below = context.get(destX, y - 2, destZ)
            if (!MovementHelper.canWalkOn(context, destX, y - 2, destZ, below)) {
                dynamicFallCost(context, x, y, z, destX, destZ, totalCost, below, res)
                return
            }
            if (destDown.block === Blocks.LADDER || destDown.block === Blocks.VINE) return
            if (MovementHelper.canUseFrostWalker(context, destDown)) return
            var walk = if (context.speedWalkCost > 0.0) context.speedWalkCost * 0.8 else WALK_OFF_BLOCK_COST
            if (fromDown === Blocks.SOUL_SAND && context.speedWalkCost <= 0.0) walk *= WALK_ONE_OVER_SOUL_SAND_COST / WALK_ONE_BLOCK_COST
            val centerCost = if (context.speedWalkCost > 0.0) context.speedWalkCost * 0.2 else CENTER_AFTER_FALL_COST
            totalCost += walk + Math.max(FALL_N_BLOCKS_COST[1], centerCost)
            res.x = destX
            res.y = y - 1
            res.z = destZ
            res.cost = totalCost
        }

        @JvmStatic
        fun dynamicFallCost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int, frontBreak: Double, below: BlockState, res: MutableMoveResult): Boolean {
            if (frontBreak != 0.0 && context.get(destX, y + 2, destZ).block is FallingBlock) return false
            if (!MovementHelper.canWalkThrough(context, destX, y - 2, destZ, below)) return false
            var costSoFar = 0.0
            var effectiveStartHeight = y
            var fallHeight = 3
            while (true) {
                val newY = y - fallHeight
                if (newY < context.minY) return false
                val reachedMinimum = fallHeight >= context.minFallHeight
                val ontoBlock = context.get(destX, newY, destZ)
                val unprotectedFallHeight = fallHeight - (y - effectiveStartHeight)
                val walkOff = if (context.speedWalkCost > 0.0) context.speedWalkCost * 0.8 else WALK_OFF_BLOCK_COST
                val tentativeCost = walkOff + FALL_N_BLOCKS_COST[unprotectedFallHeight] + frontBreak + costSoFar
                if (reachedMinimum && MovementHelper.isWater(ontoBlock) && !MovementHelper.isWaterloggedSolidTop(ontoBlock)) {
                    if (!MovementHelper.canWalkThrough(context, destX, newY, destZ, ontoBlock)) return false
                    if (context.assumeWalkOnWater) return false
                    if (MovementHelper.isFlowing(destX, newY, destZ, ontoBlock, context.bsi)) return false
                    if (!MovementHelper.canWalkOn(context, destX, newY - 1, destZ)) return false
                    res.x = destX
                    res.y = newY
                    res.z = destZ
                    res.cost = tentativeCost
                    return false
                }
                if (reachedMinimum && context.allowFallIntoLava && MovementHelper.isLava(ontoBlock)) {
                    res.x = destX
                    res.y = newY
                    res.z = destZ
                    res.cost = tentativeCost
                    return false
                }
                if (unprotectedFallHeight <= 11 && MovementHelper.isClimbable(ontoBlock.block)) {
                    costSoFar += FALL_N_BLOCKS_COST[unprotectedFallHeight - 1]
                    costSoFar += LADDER_DOWN_ONE_COST
                    effectiveStartHeight = newY
                    fallHeight++
                    continue
                }
                if (MovementHelper.canWalkThrough(context, destX, newY, destZ, ontoBlock)) {
                    fallHeight++
                    continue
                }
                if (!MovementHelper.canWalkOn(context, destX, newY, destZ, ontoBlock)) return false
                if (MovementHelper.isBottomSlab(ontoBlock)) return false
                if (reachedMinimum && unprotectedFallHeight <= context.maxFallHeightNoWater + 1) {
                    res.x = destX
                    res.y = newY + 1
                    res.z = destZ
                    res.cost = tentativeCost
                    return false
                }
                if (reachedMinimum && context.hasWaterBucket && unprotectedFallHeight <= context.maxFallHeightBucket + 1) {
                    res.x = destX
                    res.y = newY + 1
                    res.z = destZ
                    res.cost = tentativeCost + context.placeBucketCost()
                    return true
                } else return false
            }
        }
    }
}
