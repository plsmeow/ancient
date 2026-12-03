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
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.JUMP_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.SPRINT_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_OVER_SOUL_SAND_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.SNEAK_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.Movement.Companion.HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper.PlaceResult
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import meow.ancient.module.modules.movement.StepModule
import com.google.common.collect.ImmutableSet
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FallingBlock

open class MovementAscend(baritone: IBaritone, src: BetterBlockPos, dest: BetterBlockPos) : Movement(baritone, src, dest, if (dest.y > src.y + 1) EMPTY else arrayOf(dest, src.above(2), dest.above()), if (dest.y > src.y + 1) null else dest.below()) {
    private var ticksWithoutPlacement = 0

    override fun reset() {
        super.reset()
        ticksWithoutPlacement = 0
    }

    override fun calculateCost(context: CalculationContext): Double {
        val res = MutableMoveResult()
        cost(context, src.x, src.y, src.z, dest.x, dest.z, res)
        if (res.y != dest.y) return COST_INF
        return res.cost
    }

    override fun calculateValidPositions(): Set<BetterBlockPos> {
        if (dest.y > src.y + 1) {
            val set = HashSet<BetterBlockPos>()
            for (dy in 0..(dest.y - src.y)) set.add(src.above(dy))
            set.add(dest)
            return set
        }
        val prior = BetterBlockPos(src.subtract(getDirection()).above())
        return ImmutableSet.of(src, src.above(), dest, prior, prior.above())
    }

    override fun updateState(state: MovementState): MovementState {
        if (ctx.playerFeet().y < src.y) return state.setStatus(MovementStatus.UNREACHABLE)
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        if (dest.y > src.y + 1) {
            if (StepModule.effectiveStepHeight() < (dest.y - src.y)) return state.setStatus(MovementStatus.UNREACHABLE)
            if (ctx.playerFeet().equals(dest) || ctx.playerFeet().equals(dest.offset(dest.x - src.x, 0, dest.z - src.z))) {
                return state.setStatus(MovementStatus.SUCCESS)
            }
            MovementHelper.moveTowards(ctx, state, dest)
            if (!MovementHelper.isLiquid(ctx, ctx.playerFeet()) || Baritone.settings().sprintInWater.value) {
                state.setInput(Input.SPRINT, true)
            }
            return state
        }
        if (ctx.playerFeet().equals(dest) || ctx.playerFeet().equals(dest.offset(getDirection().below()))) {
            return state.setStatus(MovementStatus.SUCCESS)
        }
        if (!MovementHelper.openDoors(ctx, state, src.above(), dest)) return state
        val jumpingOnto = BlockStateInterface.get(ctx, positionToPlace!!)
        if (!MovementHelper.canWalkOn(ctx, positionToPlace!!, jumpingOnto)) {
            ticksWithoutPlacement++
            if (MovementHelper.attemptToPlaceABlock(state, baritone, dest.below(), false, true) == PlaceResult.READY_TO_PLACE) {
                state.setInput(Input.SNEAK, true)
                if (ctx.player().isCrouching) state.setInput(Input.CLICK_RIGHT, true)
            }
            if (ticksWithoutPlacement > 10) state.setInput(Input.MOVE_BACK, true)
            return state
        }
        MovementHelper.moveTowards(ctx, state, dest)
        state.setInput(Input.SNEAK, Baritone.settings().allowWalkOnMagmaBlocks.value && jumpingOnto.`is`(Blocks.MAGMA_BLOCK) && !MovementHelper.hasFrostWalker(ctx))
        if (MovementHelper.isBottomSlab(jumpingOnto) && !MovementHelper.isBottomSlab(BlockStateInterface.get(ctx, src.below()))) return state
        if (Baritone.settings().assumeStep.value || StepModule.effectiveStepHeight() >= 1.0) {
            val magmaSneak = Baritone.settings().allowWalkOnMagmaBlocks.value && jumpingOnto.`is`(Blocks.MAGMA_BLOCK) && !MovementHelper.hasFrostWalker(ctx)
            if (!magmaSneak && (!MovementHelper.isLiquid(ctx, ctx.playerFeet()) || Baritone.settings().sprintInWater.value)) {
                state.setInput(Input.SPRINT, true)
            }
            return state
        }
        if (ctx.playerFeet().equals(src.above())) return state
        val xAxis = Math.abs(src.x - dest.x)
        val zAxis = Math.abs(src.z - dest.z)
        val flatDistToNext = xAxis * Math.abs(dest.x + 0.5 - ctx.player().position().x) + zAxis * Math.abs(dest.z + 0.5 - ctx.player().position().z)
        val sideDist = zAxis * Math.abs(dest.x + 0.5 - ctx.player().position().x) + xAxis * Math.abs(dest.z + 0.5 - ctx.player().position().z)
        val lateralMotion = xAxis * ctx.player().deltaMovement.z + zAxis * ctx.player().deltaMovement.x
        if (Math.abs(lateralMotion) > 0.1) return state
        if (headBonkClear()) return state.setInput(Input.JUMP, true)
        if (flatDistToNext > 1.2 || sideDist > 0.2) return state
        return state.setInput(Input.JUMP, true)
    }

    open fun headBonkClear(): Boolean {
        val startUp = src.above(2)
        var i = 0
        while (i < 4) {
            val check = startUp.relative(Direction.from2DDataValue(i))
            if (!MovementHelper.canWalkThrough(ctx, check)) return false
            i++
        }
        return true
    }

    public override fun safeToCancel(state: MovementState): Boolean = state.getStatus() != MovementStatus.RUNNING || ticksWithoutPlacement == 0

    companion object {
        private val EMPTY = emptyArray<BetterBlockPos>()

        @JvmStatic
        fun create(context: CalculationContext, src: BetterBlockPos, destX: Int, destZ: Int): MovementAscend {
            val res = MutableMoveResult()
            cost(context, src.x, src.y, src.z, destX, destZ, res)
            val destY = if (res.cost < COST_INF) res.y else src.y + 1
            return MovementAscend(context.getBaritone(), src, BetterBlockPos(destX, destY, destZ))
        }

        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int, res: MutableMoveResult) {
            val cost1 = cost(context, x, y, z, destX, destZ)
            val freeOne = cost1 < COST_INF &&
                MovementHelper.canWalkThrough(context, x, y + 2, z) &&
                MovementHelper.canWalkThrough(context, destX, y + 1, destZ) &&
                MovementHelper.canWalkThrough(context, destX, y + 2, destZ) &&
                MovementHelper.canWalkOn(context, destX, y, destZ)
            if (freeOne) {
                res.x = destX
                res.y = y + 1
                res.z = destZ
                res.cost = cost1
                return
            }
            val maxStep = Math.floor(context.maxStepHeight).toInt().coerceAtMost(10)
            if (maxStep >= 2) {
                val srcDown = context.get(x, y - 1, z)
                if (!MovementHelper.isClimbable(srcDown.block) && !MovementHelper.isBottomSlab(srcDown)) {
                    if (!MovementHelper.canWalkThrough(context, x, y + 2, z)) {
                        if (cost1 < COST_INF) {
                            res.x = destX
                            res.y = y + 1
                            res.z = destZ
                            res.cost = cost1
                        }
                        return
                    }
                    var h = 2
                    while (h <= maxStep) {
                        if (y + h + 1 > context.maxY) break
                        if (!MovementHelper.canWalkThrough(context, x, y + h, z) ||
                            !MovementHelper.canWalkThrough(context, x, y + h + 1, z)) break
                        val stepOn = context.get(destX, y + h - 1, destZ)
                        if (MovementHelper.canWalkOn(context, destX, y + h - 1, destZ, stepOn) &&
                            !MovementHelper.isClimbable(stepOn.block) &&
                            !MovementHelper.isBottomSlab(stepOn) &&
                            MovementHelper.canWalkThrough(context, destX, y + h, destZ) &&
                            MovementHelper.canWalkThrough(context, destX, y + h + 1, destZ)) {
                            val stepCost = when {
                                stepOn.`is`(Blocks.SOUL_SAND) && context.speedWalkCost <= 0.0 -> WALK_ONE_OVER_SOUL_SAND_COST
                                stepOn.`is`(Blocks.MAGMA_BLOCK) && context.frostWalker == 0 -> SNEAK_ONE_BLOCK_COST
                                context.speedWalkCost > 0.0 -> context.speedWalkCost
                                context.canSprint -> SPRINT_ONE_BLOCK_COST
                                else -> WALK_ONE_BLOCK_COST
                            }
                            res.x = destX
                            res.y = y + h
                            res.z = destZ
                            res.cost = stepCost
                            return
                        }
                        h++
                    }
                }
            }
            if (cost1 < COST_INF) {
                res.x = destX
                res.y = y + 1
                res.z = destZ
                res.cost = cost1
            }
        }

        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int): Double {
            val toPlace = context.get(destX, y, destZ)
            var additionalPlacementCost = 0.0
            if (!MovementHelper.canWalkOn(context, destX, y, destZ, toPlace)) {
                additionalPlacementCost = context.costOfPlacingAt(destX, y, destZ, toPlace)
                if (additionalPlacementCost >= COST_INF) return COST_INF
                if (!MovementHelper.isReplaceable(destX, y, destZ, toPlace, context.bsi)) return COST_INF
                var foundPlaceOption = false
                var i = 0
                while (i < 5) {
                    val againstX = destX + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepX
                    val againstY = y + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepY
                    val againstZ = destZ + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepZ
                    i++
                    if (againstX == x && againstZ == z) continue
                    if (MovementHelper.canPlaceAgainst(context, againstX, againstY, againstZ)) {
                        foundPlaceOption = true
                        break
                    }
                }
                if (!foundPlaceOption) return COST_INF
            }
            val srcUp2 = context.get(x, y + 2, z)
            if (context.get(x, y + 3, z).block is FallingBlock && (MovementHelper.canWalkThrough(context, x, y + 1, z) || srcUp2.block !is FallingBlock)) return COST_INF
            val srcDown = context.get(x, y - 1, z)
            if (MovementHelper.isClimbable(srcDown.block)) return COST_INF
            val jumpingFromBottomSlab = MovementHelper.isBottomSlab(srcDown)
            val jumpingToBottomSlab = MovementHelper.isBottomSlab(toPlace)
            if (jumpingFromBottomSlab && !jumpingToBottomSlab) return COST_INF
            var walk: Double
            val stepWalk = if (context.speedWalkCost > 0.0) context.speedWalkCost else if (context.canSprint) SPRINT_ONE_BLOCK_COST else WALK_ONE_BLOCK_COST
            if (jumpingToBottomSlab) {
                if (jumpingFromBottomSlab) {
                    walk = if (context.assumeStep) stepWalk else Math.max(JUMP_ONE_BLOCK_COST, WALK_ONE_BLOCK_COST) + context.jumpPenalty
                } else {
                    walk = if (context.speedWalkCost > 0.0) context.speedWalkCost else WALK_ONE_BLOCK_COST
                }
            } else if (context.assumeStep) {
                walk = if (toPlace.`is`(Blocks.SOUL_SAND) && context.speedWalkCost <= 0.0) {
                    WALK_ONE_OVER_SOUL_SAND_COST
                } else if (toPlace.`is`(Blocks.MAGMA_BLOCK) && context.frostWalker == 0) {
                    SNEAK_ONE_BLOCK_COST
                } else {
                    stepWalk
                }
            } else {
                walk = if (toPlace.`is`(Blocks.SOUL_SAND)) {
                    WALK_ONE_OVER_SOUL_SAND_COST
                } else if (toPlace.`is`(Blocks.MAGMA_BLOCK)) {
                    if (context.frostWalker == 0) SNEAK_ONE_BLOCK_COST else WALK_ONE_BLOCK_COST
                } else {
                    Math.max(JUMP_ONE_BLOCK_COST, WALK_ONE_BLOCK_COST)
                }
                walk += context.jumpPenalty
            }
            var totalCost = walk + additionalPlacementCost
            totalCost += MovementHelper.getMiningDurationTicks(context, x, y + 2, z, srcUp2, false)
            if (totalCost >= COST_INF) return COST_INF
            totalCost += MovementHelper.getMiningDurationTicks(context, destX, y + 1, destZ, false)
            if (totalCost >= COST_INF) return COST_INF
            totalCost += MovementHelper.getMiningDurationTicks(context, destX, y + 2, destZ, true)
            return totalCost
        }
    }
}
