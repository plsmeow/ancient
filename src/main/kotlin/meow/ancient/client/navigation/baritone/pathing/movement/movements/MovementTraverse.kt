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
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.VecUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.module.modules.movement.ScaffoldModule
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.Movement.Companion.HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper.PlaceResult
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import com.google.common.collect.ImmutableSet
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CarpetBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.SlabBlock
import net.minecraft.world.level.block.state.properties.SlabType
import net.minecraft.world.phys.Vec3

open class MovementTraverse(baritone: IBaritone, from: BetterBlockPos, to: BetterBlockPos) : Movement(baritone, from, to, arrayOf(to.above(), to), to.below()) {
    private var wasTheBridgeBlockAlwaysThere = true

    override fun reset() {
        super.reset()
        wasTheBridgeBlockAlwaysThere = true
    }

    override fun calculateCost(context: CalculationContext): Double = cost(context, src.x, src.y, src.z, dest.x, dest.z)
    override fun calculateValidPositions(): Set<BetterBlockPos> = ImmutableSet.of(src, dest)

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        val pb0 = BlockStateInterface.get(ctx, positionsToBreak[0])
        val pb1 = BlockStateInterface.get(ctx, positionsToBreak[1])
        if (state.getStatus() != MovementStatus.RUNNING) {
            if (!Baritone.settings().walkWhileBreaking.value) return state
            if (state.getStatus() != MovementStatus.PREPPING) return state
            if (MovementHelper.avoidWalkingInto(pb0)) return state
            if (MovementHelper.avoidWalkingInto(pb1)) return state
            val dist = Math.max(Math.abs(ctx.player().position().x - (dest.x + 0.5)), Math.abs(ctx.player().position().z - (dest.z + 0.5)))
            if (dist < 0.83) return state
            if (!state.getTarget().getRotation().isPresent) return state
            val yawToDest = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.calculateBlockCenter(ctx.world(), dest), ctx.playerRotations()).getYaw()
            var pitchToBreak = state.getTarget().getRotation().get().getPitch()
            if (MovementHelper.isBlockNormalCube(pb0) || pb0.block is AirBlock && (MovementHelper.isBlockNormalCube(pb1) || pb1.block is AirBlock)) pitchToBreak = 26f
            return state.setTarget(MovementState.MovementTarget(Rotation(yawToDest, pitchToBreak), true)).setInput(Input.MOVE_FORWARD, true).setInput(Input.SPRINT, true)
        }
        val fd = BlockStateInterface.get(ctx, src.below()).block
        val ladder = MovementHelper.isClimbable(fd)
        state.setInput(Input.SNEAK, Baritone.settings().allowWalkOnMagmaBlocks.value && MovementHelper.steppingOnBlocks(ctx).stream().anyMatch { block -> ctx.world().getBlockState(block).`is`(Blocks.MAGMA_BLOCK) } && !MovementHelper.hasFrostWalker(ctx))
        if (!MovementHelper.openDoors(ctx, state, src, dest)) return state
        if (pb0.block is FenceGateBlock || pb1.block is FenceGateBlock) {
            val blocked: BlockPos? = if (!MovementHelper.isGatePassable(ctx, positionsToBreak[0], src.above())) positionsToBreak[0]
            else if (!MovementHelper.isGatePassable(ctx, positionsToBreak[1], src)) positionsToBreak[1]
            else null
            if (blocked != null) {
                val rotation = RotationUtils.reachable(ctx, blocked)
                if (rotation.isPresent) return state.setTarget(MovementState.MovementTarget(rotation.get(), true)).setInput(Input.CLICK_RIGHT, true)
            }
        }
        val isTheBridgeBlockThere = MovementHelper.canWalkOn(ctx, positionToPlace!!) || ladder || MovementHelper.canUseFrostWalker(ctx, positionToPlace!!)
        val feet = ctx.playerFeet()
        if (feet.y != dest.y && !ladder) {
            logDebug("Wrong Y coordinate")
            if (feet.y < dest.y) {
                System.out.println("In movement traverse")
                return state.setInput(Input.JUMP, true)
            }
            return state
        }
        if (isTheBridgeBlockThere) {
            if (feet.equals(dest)) return state.setStatus(MovementStatus.SUCCESS)
            if (Baritone.settings().overshootTraverse.value && (feet.equals(dest.offset(getDirection())) || feet.equals(dest.offset(getDirection()).offset(getDirection())))) return state.setStatus(MovementStatus.SUCCESS)
            val low = BlockStateInterface.get(ctx, src).block
            val high = BlockStateInterface.get(ctx, src.above()).block
            if (ctx.player().position().y > src.y + 0.1 && !ctx.player().onGround() && !ctx.player().isInWater && (MovementHelper.isClimbable(low) || MovementHelper.isClimbable(high))) return state
            val into = dest.subtract(src).offset(dest)
            val intoBelow = BlockStateInterface.get(ctx, into)
            val intoAbove = BlockStateInterface.get(ctx, into.above())
            if (wasTheBridgeBlockAlwaysThere && (!MovementHelper.isLiquid(ctx, feet) || Baritone.settings().sprintInWater.value) && (!MovementHelper.avoidWalkingInto(intoBelow) || MovementHelper.isWater(intoBelow)) && !MovementHelper.avoidWalkingInto(intoAbove)) state.setInput(Input.SPRINT, true)
            val destDown = BlockStateInterface.get(ctx, dest.below())
            if (feet.y != dest.y && ladder && MovementHelper.isClimbable(destDown.block)) state.setInput(Input.JUMP, true)
            MovementHelper.moveTowards(ctx, state, positionsToBreak[0])
            return state
        } else {
            wasTheBridgeBlockAlwaysThere = false
            val standingOn = BlockStateInterface.get(ctx, feet.below()).block
            if (standingOn.equals(Blocks.SOUL_SAND) || standingOn is SlabBlock) {
                val dist = Math.max(Math.abs(dest.x + 0.5 - ctx.player().position().x), Math.abs(dest.z + 0.5 - ctx.player().position().z))
                if (dist < 0.85) {
                    MovementHelper.moveTowards(ctx, state, dest)
                    return state.setInput(Input.MOVE_FORWARD, false).setInput(Input.MOVE_BACK, true)
                }
            }
            val dist1 = Math.max(Math.abs(ctx.player().position().x - (dest.x + 0.5)), Math.abs(ctx.player().position().z - (dest.z + 0.5)))
            val safeWalk = Baritone.settings().assumeSafeWalk.value || ScaffoldModule.isSafeWalkActive()
            val p = MovementHelper.attemptToPlaceABlock(state, baritone, dest.below(), false, !safeWalk)
            if ((p == PlaceResult.READY_TO_PLACE || dist1 < 0.6) && !safeWalk) state.setInput(Input.SNEAK, true)
            when (p) {
                PlaceResult.READY_TO_PLACE -> {
                    if (ctx.player().isCrouching || safeWalk) state.setInput(Input.CLICK_RIGHT, true)
                    return state
                }
                PlaceResult.ATTEMPTING -> {
                    if (dist1 > 0.83) {
                        val yaw = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(dest), ctx.playerRotations()).getYaw()
                        if (Math.abs(state.getTarget().rotation!!.getYaw() - yaw) < 0.1) return state.setInput(Input.MOVE_FORWARD, true)
                    } else if (ctx.playerRotations().isReallyCloseTo(state.getTarget().rotation!!)) return state.setInput(Input.CLICK_LEFT, true)
                    return state
                }
                else -> {}
            }
            if (feet.equals(dest)) {
                val faceX = (dest.x + src.x + 1.0) * 0.5
                val faceY = (dest.y + src.y - 1.0) * 0.5
                val faceZ = (dest.z + src.z + 1.0) * 0.5
                val goalLook = src.below()
                val backToFace = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), Vec3(faceX, faceY, faceZ), ctx.playerRotations())
                val pitch = backToFace.getPitch()
                val dist2 = Math.max(Math.abs(ctx.player().position().x - faceX), Math.abs(ctx.player().position().z - faceZ))
                if (dist2 < 0.29) {
                    val yaw = RotationUtils.calcRotationFromVec3d(VecUtils.getBlockPosCenter(dest), ctx.playerHead(), ctx.playerRotations()).getYaw()
                    state.setTarget(MovementState.MovementTarget(Rotation(yaw, pitch), true))
                    state.setInput(Input.MOVE_BACK, true)
                } else state.setTarget(MovementState.MovementTarget(backToFace, true))
                if (ctx.isLookingAt(goalLook)) return state.setInput(Input.CLICK_RIGHT, true)
                if (ctx.playerRotations().isReallyCloseTo(state.getTarget().rotation!!)) state.setInput(Input.CLICK_LEFT, true)
                return state
            }
            MovementHelper.moveTowardsWithSlightRotation(ctx, state, dest)
            return state
        }
    }

    public override fun safeToCancel(state: MovementState): Boolean = state.getStatus() != MovementStatus.RUNNING || MovementHelper.canWalkOn(ctx, dest.below())

    override fun prepared(state: MovementState): Boolean {
        if (ctx.playerFeet().equals(src) || ctx.playerFeet().equals(src.below())) {
            val block = BlockStateInterface.getBlock(ctx, src.below())
            if (MovementHelper.isClimbable(block)) state.setInput(Input.SNEAK, true)
        }
        return super.prepared(state)
    }

    companion object {
        @JvmStatic
        fun cost(context: CalculationContext, x: Int, y: Int, z: Int, destX: Int, destZ: Int): Double {
            val pb0 = context.get(destX, y + 1, destZ)
            val pb1 = context.get(destX, y, destZ)
            val destOn = context.get(destX, y - 1, destZ)
            val srcDown = context.get(x, y - 1, z)
            val srcDownBlock = srcDown.block
            val standingOnABlock = MovementHelper.mustBeSolidToWalkOn(context, x, y - 1, z, srcDown)
            val frostWalker = standingOnABlock && !context.assumeWalkOnWater && MovementHelper.canUseFrostWalker(context, destOn)
            if (frostWalker || MovementHelper.canWalkOn(context, destX, y - 1, destZ, destOn)) {
                val inWeb = context.noWeb && (pb0.block === Blocks.COBWEB || pb1.block === Blocks.COBWEB)
                var WC = if (inWeb) context.noWebWalkCost else if (context.speedWalkCost > 0.0) context.speedWalkCost else WALK_ONE_BLOCK_COST
                var water = false
                var sneaking = false
                if (MovementHelper.isWater(pb0) || MovementHelper.isWater(pb1)) {
                    WC = context.waterWalkSpeed
                    water = true
                } else if (!inWeb) {
                    if (destOn.block === Blocks.SOUL_SAND && context.speedWalkCost <= 0.0) WC += (WALK_ONE_OVER_SOUL_SAND_COST - WALK_ONE_BLOCK_COST) / 2
                    else if (frostWalker) {
                    } else if (destOn.block === Blocks.WATER) WC += context.walkOnWaterOnePenalty
                    if (srcDownBlock === Blocks.SOUL_SAND && context.speedWalkCost <= 0.0) WC += (WALK_ONE_OVER_SOUL_SAND_COST - WALK_ONE_BLOCK_COST) / 2
                    else if (context.allowWalkOnMagmaBlocks && srcDownBlock.equals(Blocks.MAGMA_BLOCK)) {
                        if (context.frostWalker == 0) sneaking = true
                        WC += if (sneaking) (SNEAK_ONE_BLOCK_COST - WC) / 2 else 0.0
                    }
                }
                var hardness1 = MovementHelper.getMiningDurationTicks(context, destX, y, destZ, pb1, false)
                if (hardness1 >= COST_INF) return COST_INF
                var hardness2 = MovementHelper.getMiningDurationTicks(context, destX, y + 1, destZ, pb0, true)
                if (hardness1 == 0.0 && hardness2 == 0.0) {
                    if (!water && !sneaking && !inWeb && context.canSprint && context.speedWalkCost <= 0.0) WC *= SPRINT_MULTIPLIER
                    return WC
                }
                if (MovementHelper.isClimbable(srcDownBlock)) {
                    hardness1 *= 5
                    hardness2 *= 5
                }
                return WC + hardness1 + hardness2
            } else {
                if (MovementHelper.isClimbable(srcDownBlock)) return COST_INF
                if (MovementHelper.isReplaceable(destX, y - 1, destZ, destOn, context.bsi)) {
                    val throughWater = MovementHelper.isWater(pb0) || MovementHelper.isWater(pb1)
                    if (MovementHelper.isWater(destOn) && throughWater) return COST_INF
                    val placeCost = context.costOfPlacingAt(destX, y - 1, destZ, destOn)
                    if (placeCost >= COST_INF) return COST_INF
                    val hardness1 = MovementHelper.getMiningDurationTicks(context, destX, y, destZ, pb1, false)
                    if (hardness1 >= COST_INF) return COST_INF
                    val hardness2 = MovementHelper.getMiningDurationTicks(context, destX, y + 1, destZ, pb0, true)
                    var WC = if (throughWater) context.waterWalkSpeed else WALK_ONE_BLOCK_COST
                    var i = 0
                    while (i < 5) {
                        val againstX = destX + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepX
                        val againstY = y - 1 + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepY
                        val againstZ = destZ + HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i].stepZ
                        i++
                        if (againstX == x && againstZ == z) continue
                        if (MovementHelper.canPlaceAgainst(context, againstX, againstY, againstZ)) return WC + placeCost + hardness1 + hardness2
                    }
                    if (srcDownBlock === Blocks.SOUL_SAND || (srcDownBlock is SlabBlock && srcDown.getValue(SlabBlock.TYPE) != SlabType.DOUBLE)) return COST_INF
                    if (!standingOnABlock) return COST_INF
                    val blockSrc = context.getBlock(x, y, z)
                    if ((blockSrc === Blocks.LILY_PAD || blockSrc is CarpetBlock) && !srcDown.fluidState.isEmpty) return COST_INF
                    WC = WC * (SNEAK_ONE_BLOCK_COST / WALK_ONE_BLOCK_COST)
                    return WC + placeCost + hardness1 + hardness2
                }
                return COST_INF
            }
        }
    }
}
