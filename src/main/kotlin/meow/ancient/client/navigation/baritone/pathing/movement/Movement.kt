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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.behavior.PathingBehavior
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import java.util.ArrayList
import java.util.Objects
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.entity.item.FallingBlockEntity
import net.minecraft.world.phys.AABB

abstract class Movement protected constructor(
    @JvmField protected val baritone: IBaritone,
    @JvmField protected val src: BetterBlockPos,
    @JvmField protected val dest: BetterBlockPos,
    @JvmField protected val positionsToBreak: Array<BetterBlockPos>,
    @JvmField protected val positionToPlace: BetterBlockPos?
) : IMovement, MovementHelper {
    @JvmField protected val ctx: IPlayerContext = baritone.getPlayerContext()
    private var currentState = MovementState().setStatus(MovementStatus.PREPPING)
    private var cost: Double? = null
    @JvmField var toBreakCached: List<BlockPos>? = null
    @JvmField var toPlaceCached: List<BlockPos>? = null
    @JvmField var toWalkIntoCached: List<BlockPos>? = null
    private var validPositionsCached: Set<BetterBlockPos>? = null
    private var calculatedWhileLoaded: Boolean? = null

    protected constructor(baritone: IBaritone, src: BetterBlockPos, dest: BetterBlockPos, toBreak: Array<BetterBlockPos>) : this(baritone, src, dest, toBreak, null)
    override fun getCost(): Double = cost!!
    open fun getCost(context: CalculationContext): Double {
        if (cost == null) cost = calculateCost(context)
        return cost!!
    }
    abstract fun calculateCost(context: CalculationContext): Double
    open fun recalculateCost(context: CalculationContext): Double { cost = null; return getCost(context) }
    open fun override(cost: Double) { this.cost = cost }
    protected abstract fun calculateValidPositions(): Set<BetterBlockPos>
    open fun getValidPositions(): Set<BetterBlockPos> {
        if (validPositionsCached == null) {
            validPositionsCached = calculateValidPositions()
            Objects.requireNonNull(validPositionsCached)
        }
        return validPositionsCached!!
    }
    protected open fun playerInValidPosition(): Boolean = getValidPositions().contains(ctx.playerFeet()) || getValidPositions().contains((baritone.getPathingBehavior() as PathingBehavior).pathStart())

    override fun update(): MovementStatus {
        ctx.player().getAbilities().flying = false
        currentState = updateState(currentState)
        if (MovementHelper.isLiquid(ctx, ctx.playerFeet()) || ctx.player().isInWater()) {
            if (shouldSwim()) {
                currentState.setInput(Input.SPRINT, true)
                ctx.player().setSprinting(true)
                if (currentState.getStatus() == MovementStatus.RUNNING && ctx.player().isSwimming() && !ctx.player().onGround()) {
                    holdWaterline()
                    preTurnIntoTheBend()
                } else if (!ctx.player().isSwimming() && ctx.player().onGround() && ctx.player().position().y < dest.y + 0.6) {
                    currentState.setInput(Input.JUMP, true)
                }
            } else {
                if (Baritone.settings().allowSwimming.value && ctx.player().isSwimming()) {
                    currentState.setInput(Input.SPRINT, false)
                    ctx.player().setSprinting(false)
                }
                if (ctx.player().position().y < dest.y + 0.6) currentState.setInput(Input.JUMP, true)
            }
        }
        if (ctx.player().isInWall()) {
            ctx.getSelectedBlock().ifPresent { pos -> MovementHelper.switchToBestToolFor(ctx, BlockStateInterface.get(ctx, pos)) }
            currentState.setInput(Input.CLICK_LEFT, true)
        }
        currentState.getTarget().getRotation().ifPresent { rotation -> baritone.getLookBehavior().updateTarget(rotation, currentState.getTarget().hasToForceRotations()) }
        baritone.getInputOverrideHandler().clearAllKeys()
        currentState.getInputStates().forEach { (input, forced) -> baritone.getInputOverrideHandler().setInputForceState(input, forced) }
        currentState.getInputStates().clear()
        if (currentState.getStatus()!!.isComplete()) baritone.getInputOverrideHandler().clearAllKeys()
        return currentState.getStatus()!!
    }

    private fun shouldSwim(): Boolean {
        if (!Baritone.settings().allowSwimming.value || !ctx.player().isInWater() || !Baritone.settings().allowSprint.value || ctx.player().getFoodData().getFoodLevel() <= 6) return false
        if (currentState.getStatus() == MovementStatus.PREPPING) return false
        if (!ctx.player().onGround()) return true
        val air = ctx.player().getAirSupply()
        if (ctx.player().isUnderWater()) return air >= SURFACE_AT_AIR
        return ctx.player().isSwimming() || air >= ctx.player().getMaxAirSupply()
    }
    private fun holdWaterline() {
        val feetY = ctx.player().position().y
        val surfaceY = feetY + ctx.player().getFluidHeight(FluidTags.WATER)
        val targetY = Math.max(surfaceY - WATERLINE_DEPTH, dest.y + DEST_CLEARANCE)
        val wanted = WATERLINE_GAIN * (targetY - feetY) - WATERLINE_DAMPING * ctx.player().getDeltaMovement().y
        var pitch = pitchForSwimVelocity(wanted)
        if (pitch == ctx.playerRotations().getPitch()) pitch += 0.0001F
        val swimPitch = pitch
        currentState.getTarget().getRotation().ifPresent { rotation -> currentState.setTarget(MovementState.MovementTarget(rotation.withPitch(swimPitch), false)) }
        currentState.setInput(Input.JUMP, true)
    }
    private fun preTurnIntoTheBend() {
        if (!MovementHelper.isWater(BlockStateInterface.get(ctx, dest))) return
        if (dest.x == src.x && dest.z == src.z) return
        val current = baritone.getPathingBehavior().getCurrent() ?: return
        val positions = current.getPath().positions()
        val pos = current.getPosition()
        if (pos + 2 >= positions.size) return
        val next = positions[pos + 2]
        val ax = (dest.x - src.x).toDouble()
        val az = (dest.z - src.z).toDouble()
        val bx = (next.x - dest.x).toDouble()
        val bz = (next.z - dest.z).toDouble()
        if (bx == 0.0 && bz == 0.0) return
        if (ax * bx + az * bz >= 0.99 * Math.hypot(ax, az) * Math.hypot(bx, bz)) return
        val speed = Math.hypot(ctx.player().getDeltaMovement().x, ctx.player().getDeltaMovement().z)
        val dist = Math.hypot(dest.x + 0.5 - ctx.player().position().x, dest.z + 0.5 - ctx.player().position().z)
        if (dist < speed * WATER_COAST_TICKS) {
            val yaw = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(next), ctx.playerRotations()).getYaw()
            currentState.getTarget().getRotation().ifPresent { rotation -> currentState.setTarget(MovementState.MovementTarget(Rotation(yaw, rotation.getPitch()), false)) }
        }
    }

    protected open fun prepared(state: MovementState): Boolean {
        if (state.getStatus() == MovementStatus.WAITING) return true
        var somethingInTheWay = false
        for (blockPos in positionsToBreak) {
            if (!ctx.world().getEntitiesOfClass(FallingBlockEntity::class.java, AABB(0.0, 0.0, 0.0, 1.0, 1.1, 1.0).move(blockPos)).isEmpty() && Baritone.settings().pauseMiningForFallingBlocks.value) return false
            if (!MovementHelper.canWalkThrough(ctx, blockPos)) {
                somethingInTheWay = true
                MovementHelper.switchToBestToolFor(ctx, BlockStateInterface.get(ctx, blockPos))
                val reachable = RotationUtils.reachable(ctx, blockPos, ctx.playerController().getBlockReachDistance())
                if (reachable.isPresent) {
                    val rotTowardsBlock = reachable.get()
                    state.setTarget(MovementState.MovementTarget(rotTowardsBlock, true))
                    if (ctx.isLookingAt(blockPos) || ctx.playerRotations().isReallyCloseTo(rotTowardsBlock)) state.setInput(Input.CLICK_LEFT, true)
                    return false
                }
                state.setTarget(MovementState.MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(blockPos), ctx.playerRotations()), true))
                state.setInput(Input.CLICK_LEFT, true)
                return false
            }
        }
        if (somethingInTheWay) { state.setStatus(MovementStatus.UNREACHABLE); return true }
        return true
    }
    override fun safeToCancel(): Boolean = safeToCancel(currentState)
    protected open fun safeToCancel(currentState: MovementState): Boolean = true
    override fun getSrc(): BetterBlockPos = src
    override fun getDest(): BetterBlockPos = dest
    override fun reset() { currentState = MovementState().setStatus(MovementStatus.PREPPING) }
    open fun updateState(state: MovementState): MovementState {
        if (!prepared(state)) return state.setStatus(MovementStatus.PREPPING)
        else if (state.getStatus() == MovementStatus.PREPPING) state.setStatus(MovementStatus.WAITING)
        if (state.getStatus() == MovementStatus.WAITING) state.setStatus(MovementStatus.RUNNING)
        return state
    }
    override fun getDirection(): BlockPos = getDest().subtract(getSrc())
    open fun checkLoadedChunk(context: CalculationContext) { calculatedWhileLoaded = context.bsi.worldContainsLoadedChunk(dest.x, dest.z) }
    override fun calculatedWhileLoaded(): Boolean = calculatedWhileLoaded!!
    override fun resetBlockCache() { toBreakCached = null; toPlaceCached = null; toWalkIntoCached = null }
    open fun toBreak(bsi: BlockStateInterface): List<BlockPos> {
        if (toBreakCached != null) return toBreakCached!!
        val result = ArrayList<BlockPos>()
        for (positionToBreak in positionsToBreak) {
            if (!MovementHelper.canWalkThrough(bsi, positionToBreak.x, positionToBreak.y, positionToBreak.z)) result.add(positionToBreak)
        }
        toBreakCached = result
        return result
    }
    open fun toPlace(bsi: BlockStateInterface): List<BlockPos> {
        if (toPlaceCached != null) return toPlaceCached!!
        val result = ArrayList<BlockPos>()
        if (positionToPlace != null && !MovementHelper.canWalkOn(bsi, positionToPlace.x, positionToPlace.y, positionToPlace.z)) result.add(positionToPlace)
        toPlaceCached = result
        return result
    }
    open fun toWalkInto(bsi: BlockStateInterface): List<BlockPos> {
        if (toWalkIntoCached == null) toWalkIntoCached = ArrayList()
        return toWalkIntoCached!!
    }
    open fun toBreakAll(): Array<out BlockPos> = positionsToBreak

    companion object {
        @JvmField val HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP = arrayOf(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN)
        private const val WATERLINE_DEPTH = 0.15
        private const val DEST_CLEARANCE = 0.3
        private const val SURFACE_AT_AIR = 100
        private const val SWIM_JUMP_BOOST = 0.04
        private const val SWIM_PULL = 0.06
        private const val SWIM_PULL_STEEP = 0.085
        private const val SWIM_STEEP_LOOK = -0.2
        private const val WATER_DRAG_Y = 0.8
        private const val WATERLINE_GAIN = 0.3
        private const val WATERLINE_DAMPING = 0.9
        private const val WATER_COAST_TICKS = 5.0
        private fun pitchForSwimVelocity(velocity: Double): Float {
            var look = lookForSwimVelocity(velocity, SWIM_PULL)
            if (look < SWIM_STEEP_LOOK) look = Math.min(SWIM_STEEP_LOOK, lookForSwimVelocity(velocity, SWIM_PULL_STEEP))
            look = Math.max(-1.0, Math.min(1.0, look))
            return (-Math.toDegrees(Math.asin(look))).toFloat()
        }
        private fun lookForSwimVelocity(velocity: Double, pull: Double): Double {
            val carry = WATER_DRAG_Y * (1 - pull)
            return (velocity * (1 - carry) - carry * SWIM_JUMP_BOOST) / (WATER_DRAG_Y * pull)
        }
    }
}
