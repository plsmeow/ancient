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
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_OVER_SOUL_SAND_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.SNEAK_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.SPRINT_MULTIPLIER
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.JUMP_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.FALL_N_BLOCKS_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.CENTER_AFTER_FALL_COST
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import meow.ancient.module.modules.movement.StepModule
import com.google.common.collect.ImmutableSet
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.DoorHingeSide
import java.util.ArrayList

open class MovementDiagonal : Movement {
    constructor(baritone: IBaritone, start: BetterBlockPos, dir1: Direction, dir2: Direction, dy: Int) : this(baritone, start, start.relative(dir1), start.relative(dir2), dir2, dy)
    private constructor(baritone: IBaritone, start: BetterBlockPos, dir1: BetterBlockPos, dir2: BetterBlockPos, drr2: Direction, dy: Int) : this(baritone, start, dir1.relative(drr2).above(dy), dir1, dir2)
    private constructor(baritone: IBaritone, start: BetterBlockPos, end: BetterBlockPos, dir1: BetterBlockPos, dir2: BetterBlockPos) : super(baritone, start, end, arrayOf(dir1, dir1.above(), dir2, dir2.above(), end, end.above()))

    override fun safeToCancel(state: MovementState): Boolean {
        val player = ctx.player()
        val offset = 0.25
        val x = player.position().x
        val y = player.position().y - 1
        val z = player.position().z
        if (ctx.playerFeet().equals(src)) return true
        if (MovementHelper.canWalkOn(ctx, BlockPos(src.x, src.y - 1, dest.z)) && MovementHelper.canWalkOn(ctx, BlockPos(dest.x, src.y - 1, src.z))) return true
        if (ctx.playerFeet().equals(BetterBlockPos(src.x, src.y, dest.z)) || ctx.playerFeet().equals(BetterBlockPos(dest.x, src.y, src.z))) {
            return MovementHelper.canWalkOn(ctx, BetterBlockPos(x + offset, y, z + offset)) || MovementHelper.canWalkOn(ctx, BetterBlockPos(x + offset, y, z - offset)) || MovementHelper.canWalkOn(ctx, BetterBlockPos(x - offset, y, z + offset)) || MovementHelper.canWalkOn(ctx, BetterBlockPos(x - offset, y, z - offset))
        }
        return true
    }

    override fun calculateCost(context: CalculationContext): Double {
        val result = MutableMoveResult()
        cost(context, src.x, src.y, src.z, dest.x, dest.z, result)
        if (result.y != dest.y) return COST_INF
        return result.cost
    }

    override fun calculateValidPositions(): Set<BetterBlockPos> {
        val diagA = BetterBlockPos(src.x, src.y, dest.z)
        val diagB = BetterBlockPos(dest.x, src.y, src.z)
        if (dest.y < src.y) return ImmutableSet.of(src, dest.above(), diagA, diagB, dest, diagA.below(), diagB.below())
        if (dest.y > src.y) return ImmutableSet.of(src, src.above(), diagA, diagB, dest, diagA.above(), diagB.above())
        return ImmutableSet.of(src, dest, diagA, diagB)
    }

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        if (ctx.playerFeet().equals(dest)) return state.setStatus(MovementStatus.SUCCESS)
        else if (!playerInValidPosition() && !(MovementHelper.isLiquid(ctx, src) && getValidPositions().contains(ctx.playerFeet().above()))) return state.setStatus(MovementStatus.UNREACHABLE)
        if (!isBlockingDoor(BlockStateInterface.get(ctx, BetterBlockPos(src.x, src.y, dest.z)), src.x, dest.z, dest.x, src.z) && (!MovementHelper.openDoors(ctx, state, src, BetterBlockPos(src.x, src.y, dest.z)) || !MovementHelper.openDoors(ctx, state, BetterBlockPos(src.x, dest.y, dest.z), dest))) return state
        if (!isBlockingDoor(BlockStateInterface.get(ctx, BetterBlockPos(dest.x, src.y, src.z)), dest.x, src.z, src.x, dest.z) && (!MovementHelper.openDoors(ctx, state, src, BetterBlockPos(dest.x, src.y, src.z)) || !MovementHelper.openDoors(ctx, state, BetterBlockPos(dest.x, dest.y, src.z), dest))) return state
        if (dest.y > src.y && !Baritone.settings().assumeStep.value && StepModule.effectiveStepHeight() < 1.0 && ctx.player().position().y < src.y + 0.1 && ctx.player().horizontalCollision) state.setInput(Input.JUMP, true)
        if (sprint()) state.setInput(Input.SPRINT, true)
        state.setInput(Input.SNEAK, Baritone.settings().allowWalkOnMagmaBlocks.value && MovementHelper.steppingOnBlocks(ctx).stream().anyMatch { block -> ctx.world().getBlockState(block).`is`(Blocks.MAGMA_BLOCK) } && !MovementHelper.hasFrostWalker(ctx))
        MovementHelper.moveTowards(ctx, state, dest)
        return state
    }

    private fun sprint(): Boolean {
        if (MovementHelper.isLiquid(ctx, ctx.playerFeet()) && !Baritone.settings().sprintInWater.value) return false
        var i = 0
        while (i < 4) {
            if (!MovementHelper.canWalkThrough(ctx, positionsToBreak[i])) return false
            i++
        }
        return true
    }

    override fun prepared(state: MovementState): Boolean = true

    override fun toBreak(bsi: BlockStateInterface): List<BlockPos> {
        if (toBreakCached != null) return toBreakCached!!
        val result = ArrayList<BlockPos>()
        var i = 4
        while (i < 6) {
            if (!MovementHelper.canWalkThrough(bsi, positionsToBreak[i].x, positionsToBreak[i].y, positionsToBreak[i].z)) result.add(positionsToBreak[i])
            i++
        }
        toBreakCached = result
        return result
    }

    override fun toWalkInto(bsi: BlockStateInterface): List<BlockPos> {
        if (toWalkIntoCached == null) toWalkIntoCached = ArrayList()
        val result = ArrayList<BlockPos>()
        var i = 0
        while (i < 4) {
            if (!MovementHelper.canWalkThrough(bsi, positionsToBreak[i].x, positionsToBreak[i].y, positionsToBreak[i].z)) result.add(positionsToBreak[i])
            i++
        }
        toWalkIntoCached = result
        return toWalkIntoCached!!
    }

    companion object {
        private val SQRT_2 = Math.sqrt(2.0)

        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int, res: MutableMoveResult) {
            val destIntoUpper = context.get(destX, y + 1, destZ)
            if (!MovementHelper.canWalkThrough(context, destX, y + 1, destZ, destIntoUpper)) return
            val destInto = context.get(destX, y, destZ)
            val fromDown: BlockState
            var ascend = false
            val destWalkOn: BlockState
            var descend = false
            var frostWalker = false
            var sneaking = false
            if (!MovementHelper.canWalkThrough(context, destX, y, destZ, destInto)) {
                ascend = true
                if (!context.allowDiagonalAscend || !MovementHelper.canWalkThrough(context, x, y + 2, z) || !MovementHelper.canWalkOn(context, destX, y, destZ, destInto) || !MovementHelper.canWalkThrough(context, destX, y + 2, destZ)) return
                destWalkOn = destInto
                fromDown = context.get(x, y - 1, z)
            } else {
                destWalkOn = context.get(destX, y - 1, destZ)
                fromDown = context.get(x, y - 1, z)
                val standingOnABlock = MovementHelper.mustBeSolidToWalkOn(context, x, y - 1, z, fromDown)
                frostWalker = standingOnABlock && MovementHelper.canUseFrostWalker(context, destWalkOn)
                if (!frostWalker && !MovementHelper.canWalkOn(context, destX, y - 1, destZ, destWalkOn)) {
                    descend = true
                    if (!context.allowDiagonalDescend || !MovementHelper.canWalkOn(context, destX, y - 2, destZ) || !MovementHelper.canWalkThrough(context, destX, y - 1, destZ, destWalkOn)) return
                }
                frostWalker = frostWalker and !context.assumeWalkOnWater
            }
            val startState = context.get(x, y, z)
            if (isBlockingDoor(startState, x, z, destX, destZ) || isBlockingDoor(if (ascend) destIntoUpper else destInto, destX, destZ, x, y)) return
            val inWeb = context.noWeb && (destInto.block === Blocks.COBWEB || destIntoUpper.block === Blocks.COBWEB)
            var multiplier = if (inWeb) context.noWebWalkCost else if (context.speedWalkCost > 0.0) context.speedWalkCost else WALK_ONE_BLOCK_COST
            if (!inWeb) {
                if (destWalkOn.`is`(Blocks.SOUL_SAND) && context.speedWalkCost <= 0.0) multiplier += (WALK_ONE_OVER_SOUL_SAND_COST - WALK_ONE_BLOCK_COST) / 2
                else if (context.allowWalkOnMagmaBlocks && destWalkOn.`is`(Blocks.MAGMA_BLOCK)) {
                    if (context.frostWalker == 0) sneaking = true
                    multiplier += if (sneaking) (SNEAK_ONE_BLOCK_COST - multiplier) / 2 else 0.0
                } else if (frostWalker) {
                } else if (destWalkOn.block === Blocks.WATER) multiplier += context.walkOnWaterOnePenalty * SQRT_2
            }
            val fromDownBlock = fromDown.block
            if (MovementHelper.isClimbable(fromDownBlock)) return
            if (!inWeb) {
                if (fromDownBlock === Blocks.SOUL_SAND && context.speedWalkCost <= 0.0) multiplier += (WALK_ONE_OVER_SOUL_SAND_COST - WALK_ONE_BLOCK_COST) / 2
                else if (context.allowWalkOnMagmaBlocks && fromDownBlock.equals(Blocks.MAGMA_BLOCK)) {
                    if (context.frostWalker == 0) sneaking = true
                    multiplier += if (sneaking) (SNEAK_ONE_BLOCK_COST - multiplier) / 2 else 0.0
                }
            }
            val cuttingOver1 = context.get(x, y - 1, destZ)
            if ((!context.allowWalkOnMagmaBlocks && cuttingOver1.`is`(Blocks.MAGMA_BLOCK)) || MovementHelper.isLava(cuttingOver1)) return
            val cuttingOver2 = context.get(destX, y - 1, z)
            if ((!context.allowWalkOnMagmaBlocks && cuttingOver2.`is`(Blocks.MAGMA_BLOCK)) || MovementHelper.isLava(cuttingOver2)) return
            var water = false
            val startIn = startState.block
            if (MovementHelper.isWater(startState) || MovementHelper.isWater(destInto)) {
                if (ascend) return
                multiplier = context.waterWalkSpeed
                water = true
            }
            val pb0 = context.get(x, y, destZ)
            val pb2 = context.get(destX, y, z)
            if (ascend) {
                val ATop = MovementHelper.canWalkThrough(context, x, y + 2, destZ)
                val AMid = MovementHelper.canWalkThrough(context, x, y + 1, destZ)
                var ALow = MovementHelper.canWalkThrough(context, x, y, destZ, pb0)
                val BTop = MovementHelper.canWalkThrough(context, destX, y + 2, z)
                val BMid = MovementHelper.canWalkThrough(context, destX, y + 1, z)
                var BLow = MovementHelper.canWalkThrough(context, destX, y, z, pb2)
                ALow = ALow and !isBlockingDoor(pb0, x, destZ, destX, z)
                BLow = BLow and !isBlockingDoor(pb2, destX, z, x, destZ)
                if ((!(ATop && AMid && ALow) && !(BTop && BMid && BLow)) || MovementHelper.avoidWalkingInto(pb0) || MovementHelper.avoidWalkingInto(pb2) || (ATop && AMid && MovementHelper.canWalkOn(context, x, y, destZ, pb0)) || (BTop && BMid && MovementHelper.canWalkOn(context, destX, y, z, pb2)) || (!ATop && AMid && ALow) || (!BTop && BMid && BLow)) return
                res.cost = multiplier * SQRT_2 + if (context.assumeStep) 0.0 else JUMP_ONE_BLOCK_COST + context.jumpPenalty
                res.x = destX
                res.z = destZ
                res.y = y + 1
                return
            }
            var optionA = MovementHelper.getMiningDurationTicks(context, x, y, destZ, pb0, false)
            var optionB = MovementHelper.getMiningDurationTicks(context, destX, y, z, pb2, false)
            optionA += if (isBlockingDoor(pb0, x, destZ, destX, z)) 1 else 0
            optionB += if (isBlockingDoor(pb2, destX, z, x, destZ)) 1 else 0
            if (optionA != 0.0 && optionB != 0.0) return
            val pb1 = context.get(x, y + 1, destZ)
            optionA += MovementHelper.getMiningDurationTicks(context, x, y + 1, destZ, pb1, true)
            if (optionA != 0.0 && optionB != 0.0) return
            val pb3 = context.get(destX, y + 1, z)
            if (optionA == 0.0 && ((MovementHelper.avoidWalkingInto(pb2) && pb2.block !== Blocks.WATER) || MovementHelper.avoidWalkingInto(pb3))) return
            optionB += MovementHelper.getMiningDurationTicks(context, destX, y + 1, z, pb3, true)
            if (optionA != 0.0 && optionB != 0.0) return
            if (optionB == 0.0 && ((MovementHelper.avoidWalkingInto(pb0) && pb0.block !== Blocks.WATER) || MovementHelper.avoidWalkingInto(pb1))) return
            if (optionA != 0.0 || optionB != 0.0) {
                multiplier *= SQRT_2 - 0.001
                if (MovementHelper.isClimbable(startIn)) return
            } else {
                val cornerWeb = context.noWeb && (pb0.block === Blocks.COBWEB || pb1.block === Blocks.COBWEB || pb2.block === Blocks.COBWEB || pb3.block === Blocks.COBWEB)
                if (cornerWeb && !water && !sneaking) multiplier = Math.max(multiplier, context.noWebWalkCost)
                else if (context.canSprint && !water && !sneaking && !inWeb && context.speedWalkCost <= 0.0) multiplier *= SPRINT_MULTIPLIER
            }
            res.cost = multiplier * SQRT_2
            if (descend) {
                res.cost += Math.max(FALL_N_BLOCKS_COST[1], CENTER_AFTER_FALL_COST)
                res.y = y - 1
            } else res.y = y
            res.x = destX
            res.z = destZ
        }

        private fun isBlockingDoor(state: BlockState, doorX: Int, doorZ: Int, otherX: Int, otherZ: Int): Boolean {
            if (state.block !is DoorBlock) return false
            val offset = state.getValue(HorizontalDirectionalBlock.FACING).getUnitVec3i()
            val ox = offset.x
            val oz = offset.z
            val nbrX: Int
            val nbrZ: Int
            if (state.getValue(DoorBlock.HINGE) == DoorHingeSide.LEFT) {
                nbrX = doorX - ox + oz
                nbrZ = doorZ - oz - ox
            } else {
                nbrX = doorX - ox - oz
                nbrZ = doorZ - oz + ox
            }
            return nbrX == otherX && nbrZ == otherZ
        }
    }
}
