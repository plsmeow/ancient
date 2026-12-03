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
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.SPRINT_ONE_BLOCK_COST
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.WALK_ONE_BLOCK_COST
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
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.StairBlock
import net.minecraft.world.level.material.WaterFluid
import java.util.HashSet

open class MovementParkour private constructor(baritone: IBaritone, src: BetterBlockPos, private val dist: Int, private val direction: Direction, private val ascend: Boolean) : Movement(baritone, src, src.relative(direction, dist).above(if (ascend) 1 else 0), EMPTY, src.relative(direction, dist).below(if (ascend) 0 else 1)) {
    override fun calculateCost(context: CalculationContext): Double {
        val res = MutableMoveResult()
        cost(context, src.x, src.y, src.z, direction, res)
        if (res.x != dest.x || res.y != dest.y || res.z != dest.z) return COST_INF
        return res.cost
    }

    override fun calculateValidPositions(): Set<BetterBlockPos> {
        val set = HashSet<BetterBlockPos>()
        var i = 0
        while (i <= dist) {
            var y = 0
            while (y < 2) {
                set.add(src.relative(direction, i).above(y))
                y++
            }
            i++
        }
        return set
    }

    public override fun safeToCancel(state: MovementState): Boolean = state.getStatus() != MovementStatus.RUNNING

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        if (ctx.playerFeet().y < src.y) {
            logDebug("sorry")
            return state.setStatus(MovementStatus.UNREACHABLE)
        }
        if (!MovementHelper.openDoors(ctx, state, src, src.relative(direction))) return state
        if (dist >= 4 || ascend) state.setInput(Input.SPRINT, true)
        if (Baritone.settings().allowWalkOnMagmaBlocks.value && ctx.world().getBlockState(ctx.playerFeet().below()).`is`(Blocks.MAGMA_BLOCK)) state.setInput(Input.SNEAK, true)
        MovementHelper.moveTowards(ctx, state, dest)
        if (ctx.playerFeet().equals(dest)) {
            val d = BlockStateInterface.getBlock(ctx, dest)
            if (d === Blocks.VINE || d === Blocks.LADDER) return state.setStatus(MovementStatus.SUCCESS)
            if (ctx.player().position().y - ctx.playerFeet().y < 0.094) state.setStatus(MovementStatus.SUCCESS)
        } else if (!ctx.playerFeet().equals(src)) {
            if (ctx.playerFeet().equals(src.relative(direction)) || ctx.player().position().y - src.y > 0.0001) {
                if (Baritone.settings().allowPlace.value && (baritone as Baritone).getInventoryBehavior().hasGenericThrowaway() && !MovementHelper.canWalkOn(ctx, dest.below()) && !ctx.player().onGround() && MovementHelper.attemptToPlaceABlock(state, baritone, dest.below(), true, false) == PlaceResult.READY_TO_PLACE) state.setInput(Input.CLICK_RIGHT, true)
                if (dist == 3 && !ascend) {
                    val xDiff = src.x + 0.5 - ctx.player().position().x
                    val zDiff = src.z + 0.5 - ctx.player().position().z
                    val distFromStart = Math.max(Math.abs(xDiff), Math.abs(zDiff))
                    if (distFromStart < 0.7) return state
                }
                state.setInput(Input.JUMP, true)
            } else if (!ctx.playerFeet().equals(dest.relative(direction, -1))) {
                state.setInput(Input.SPRINT, false)
                if (ctx.playerFeet().equals(src.relative(direction, -1))) MovementHelper.moveTowards(ctx, state, src)
                else MovementHelper.moveTowards(ctx, state, src.relative(direction, -1))
            }
        }
        return state
    }

    companion object {
        private val EMPTY = emptyArray<BetterBlockPos>()

        @JvmStatic
        fun cost(context: CalculationContext, src: BetterBlockPos, direction: Direction): MovementParkour {
            val res = MutableMoveResult()
            cost(context, src.x, src.y, src.z, direction, res)
            val dist = Math.abs(res.x - src.x) + Math.abs(res.z - src.z)
            return MovementParkour(context.getBaritone(), src, dist, direction, res.y > src.y)
        }

        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, dir: Direction, res: MutableMoveResult) {
            if (!context.allowParkour) return
            if (!context.allowJumpAtBuildLimit && y >= context.maxY) return
            val xDiff = dir.stepX
            val zDiff = dir.stepZ
            if (!MovementHelper.fullyPassable(context, x + xDiff, y, z + zDiff)) return
            val adj = context.get(x + xDiff, y - 1, z + zDiff)
            if (MovementHelper.canWalkOn(context, x + xDiff, y - 1, z + zDiff, adj)) return
            if (MovementHelper.avoidWalkingInto(adj) && adj.fluidState.type !is WaterFluid) return
            if (!MovementHelper.fullyPassable(context, x + xDiff, y + 1, z + zDiff)) return
            if (!MovementHelper.fullyPassable(context, x + xDiff, y + 2, z + zDiff)) return
            if (!MovementHelper.fullyPassable(context, x, y + 2, z)) return
            val standingOn = context.get(x, y - 1, z)
            if (MovementHelper.isClimbable(standingOn.block) || standingOn.block is StairBlock || MovementHelper.isBottomSlab(standingOn)) return
            if (context.assumeWalkOnWater && !standingOn.fluidState.isEmpty && !MovementHelper.isWaterloggedSolidTop(standingOn)) return
            if (!context.get(x, y, z).fluidState.isEmpty) return
            val maxJump: Int
            if (context.allowWalkOnMagmaBlocks && standingOn.`is`(Blocks.MAGMA_BLOCK)) maxJump = 2
            else if (standingOn.block === Blocks.SOUL_SAND) maxJump = 2
            else if (context.canSprint) maxJump = 4
            else maxJump = 3
            var verifiedMaxJump = 1
            var i = 2
            while (i <= maxJump) {
                val destX = x + xDiff * i
                val destZ = z + zDiff * i
                if (!MovementHelper.fullyPassable(context, destX, y + 1, destZ)) break
                if (!MovementHelper.fullyPassable(context, destX, y + 2, destZ)) break
                val destInto = context.bsi.get0(destX, y, destZ)
                if (!MovementHelper.fullyPassable(context, destX, y, destZ, destInto)) {
                    if (i <= 3 && context.allowParkourAscend && context.canSprint && MovementHelper.canWalkOn(context, destX, y, destZ, destInto) && checkOvershootSafety(context.bsi, destX + xDiff, y + 1, destZ + zDiff)) {
                        res.x = destX
                        res.y = y + 1
                        res.z = destZ
                        res.cost = i * SPRINT_ONE_BLOCK_COST + context.jumpPenalty
                        return
                    }
                    break
                }
                val landingOn = context.bsi.get0(destX, y - 1, destZ)
                if ((landingOn.block !== Blocks.FARMLAND && MovementHelper.canWalkOn(context, destX, y - 1, destZ, landingOn)) || (Math.min(16, context.frostWalker + 2) >= i && MovementHelper.canUseFrostWalker(context, landingOn))) {
                    if (checkOvershootSafety(context.bsi, destX + xDiff, y, destZ + zDiff)) {
                        res.x = destX
                        res.y = y
                        res.z = destZ
                        res.cost = costFromJumpDistance(i) + context.jumpPenalty
                        return
                    }
                    break
                }
                if (!MovementHelper.fullyPassable(context, destX, y + 3, destZ)) break
                verifiedMaxJump = i
                i++
            }
            if (!context.allowParkourPlace) return
            i = verifiedMaxJump
            while (i > 1) {
                val destX = x + i * xDiff
                val destZ = z + i * zDiff
                val toReplace = context.get(destX, y - 1, destZ)
                val placeCost = context.costOfPlacingAt(destX, y - 1, destZ, toReplace)
                i--
                if (placeCost >= COST_INF) continue
                if (!MovementHelper.isReplaceable(destX, y - 1, destZ, toReplace, context.bsi)) continue
                if (!checkOvershootSafety(context.bsi, destX + xDiff, y, destZ + zDiff)) continue
                var j = 0
                while (j < 5) {
                    val againstX = destX + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[j].stepX
                    val againstY = y - 1 + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[j].stepY
                    val againstZ = destZ + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[j].stepZ
                    j++
                    if (againstX == destX - xDiff && againstZ == destZ - zDiff) continue
                    if (MovementHelper.canPlaceAgainst(context, againstX, againstY, againstZ)) {
                        res.x = destX
                        res.y = y
                        res.z = destZ
                        res.cost = costFromJumpDistance(i + 1) + placeCost + context.jumpPenalty
                        return
                    }
                }
            }
        }

        private fun checkOvershootSafety(bsi: BlockStateInterface, x: Int, y: Int, z: Int): Boolean = !MovementHelper.avoidWalkingInto(bsi.get0(x, y, z)) && !MovementHelper.avoidWalkingInto(bsi.get0(x, y + 1, z))

        private fun costFromJumpDistance(dist: Int): Double = when (dist) {
            2 -> WALK_ONE_BLOCK_COST * 2
            3 -> WALK_ONE_BLOCK_COST * 3
            4 -> SPRINT_ONE_BLOCK_COST * 4
            else -> throw IllegalStateException("LOL " + dist)
        }
    }
}
