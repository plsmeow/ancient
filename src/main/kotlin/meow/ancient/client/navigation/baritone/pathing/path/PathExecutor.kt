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

package meow.ancient.client.navigation.baritone.pathing.path

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus.*
import meow.ancient.client.navigation.baritone.api.pathing.path.IPathExecutor
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.behavior.PathingBehavior
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.pathing.movement.movements.*
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.module.modules.movement.SpeedModule
import meow.ancient.module.modules.movement.StepModule
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Vec3i
import net.minecraft.world.phys.Vec3
import java.util.Collections
import java.util.HashSet

open class PathExecutor(private val behavior: PathingBehavior, private val path: IPath) : IPathExecutor, Helper {
    private var pathPosition = 0
    private var ticksAway = 0
    private var ticksOnCurrent = 0
    private var currentMovementOriginalCostEstimate: Double? = null
    private var costEstimateIndex: Int? = null
    private var failed = false
    private var recalcBP = true
    private var toBreak = HashSet<BlockPos>()
    private var toPlace = HashSet<BlockPos>()
    private var toWalkInto = HashSet<BlockPos>()
    private val ctx = behavior.ctx
    private var sprintNextTick = false
    private var flight: SprintJump? = null

    open fun onTick(): Boolean {
        if (flight != null && fly()) return false
        if (pathPosition == path.length() - 1) pathPosition++
        if (pathPosition >= path.length()) return true
        val movement = path.movements()[pathPosition] as Movement
        val whereAmI = ctx.playerFeet()
        if (!movement.getValidPositions().contains(whereAmI)) {
            var i = 0
            while (i < pathPosition && i < path.movements().size) {
                if ((path.movements()[i] as Movement).getValidPositions().contains(whereAmI)) {
                    val previousPos = pathPosition
                    pathPosition = i
                    for (j in i..previousPos.coerceAtMost(path.movements().lastIndex)) path.movements()[j].reset()
                    onChangeInPathPosition()
                    onTick()
                    return false
                }
                i++
            }
            i = pathPosition + 1
            while (i < path.length() - 1) {
                val future = path.movements()[i] as Movement
                if (future.getValidPositions().contains(whereAmI)) {
                    if (i - pathPosition > 2) logDebug("Skipping forward " + (i - pathPosition) + " steps, to " + i)
                    pathPosition = if (whereAmI == future.getDest()) i + 1 else i
                    onChangeInPathPosition()
                    onTick()
                    return false
                }
                i++
            }
        }
        val status = closestPathPos(path)
        if (possiblyOffPath(status, MAX_DIST_FROM_PATH)) {
            ticksAway++
            println("FAR AWAY FROM PATH FOR " + ticksAway + " TICKS. Current distance: " + status.first() + ". Threshold: " + MAX_DIST_FROM_PATH)
            if (ticksAway > MAX_TICKS_AWAY) {
                logDebug("Too far away from path for too long, cancelling path")
                cancel()
                return false
            }
        } else {
            ticksAway = 0
        }
        if (possiblyOffPath(status, MAX_MAX_DIST_FROM_PATH)) {
            logDebug("too far from path")
            cancel()
            return false
        }
        val bsi = BlockStateInterface(ctx)
        for (i in pathPosition - 10 until pathPosition + 10) {
            if (i < 0 || i >= path.movements().size) continue
            val m = path.movements()[i] as Movement
            val prevBreak = m.toBreak(bsi)
            val prevPlace = m.toPlace(bsi)
            val prevWalkInto = m.toWalkInto(bsi)
            m.resetBlockCache()
            if (prevBreak != m.toBreak(bsi)) recalcBP = true
            if (prevPlace != m.toPlace(bsi)) recalcBP = true
            if (prevWalkInto != m.toWalkInto(bsi)) recalcBP = true
        }
        if (recalcBP) {
            val newBreak = HashSet<BlockPos>()
            val newPlace = HashSet<BlockPos>()
            val newWalkInto = HashSet<BlockPos>()
            for (i in pathPosition until path.movements().size) {
                val m = path.movements()[i] as Movement
                newBreak.addAll(m.toBreak(bsi))
                newPlace.addAll(m.toPlace(bsi))
                newWalkInto.addAll(m.toWalkInto(bsi))
            }
            toBreak = newBreak
            toPlace = newPlace
            toWalkInto = newWalkInto
            recalcBP = false
        }
        if (pathPosition < path.movements().size - 1) {
            val next = path.movements()[pathPosition + 1]
            if (!behavior.baritone.bsi!!.worldContainsLoadedChunk(next.getDest().x, next.getDest().z)) {
                logDebug("Pausing since destination is at edge of loaded chunks")
                clearKeys()
                return true
            }
        }
        val canCancel = movement.safeToCancel()
        if (costEstimateIndex == null || costEstimateIndex != pathPosition) {
            costEstimateIndex = pathPosition
            currentMovementOriginalCostEstimate = movement.getCost()
            var i = 1
            while (i < Baritone.settings().costVerificationLookahead.value && pathPosition + i < path.length() - 1) {
                if ((path.movements()[pathPosition + i] as Movement).calculateCost(behavior.secretInternalGetCalculationContext()!!) >= COST_INF && canCancel) {
                    logDebug("Something has changed in the world and a future movement has become impossible. Cancelling.")
                    cancel()
                    return true
                }
                i++
            }
        }
        val currentCost = movement.recalculateCost(behavior.secretInternalGetCalculationContext()!!)
        if (currentCost >= COST_INF && canCancel) {
            logDebug("Something has changed in the world and this movement has become impossible. Cancelling.")
            cancel()
            return true
        }
        if (!movement.calculatedWhileLoaded() && currentCost - currentMovementOriginalCostEstimate!! > Baritone.settings().maxCostIncrease.value && canCancel) {
            logDebug("Original cost " + currentMovementOriginalCostEstimate + " current cost " + currentCost + ". Cancelling.")
            cancel()
            return true
        }
        if (shouldPause()) {
            logDebug("Pausing since current best path is a backtrack")
            clearKeys()
            return true
        }
        val movementStatus = movement.update()
        if (movementStatus == UNREACHABLE || movementStatus == FAILED) {
            logDebug("Movement returns status " + movementStatus)
            cancel()
            return true
        }
        if (movementStatus == SUCCESS) {
            pathPosition++
            onChangeInPathPosition()
            onTick()
            return true
        } else {
            sprintNextTick = shouldSprintNextTick()
            if (!sprintNextTick) ctx.player().isSprinting = false
            ticksOnCurrent++
            if (ticksOnCurrent > currentMovementOriginalCostEstimate!! + Baritone.settings().movementTimeoutTicks.value) {
                logDebug("This movement has taken too long (" + ticksOnCurrent + " ticks, expected " + currentMovementOriginalCostEstimate + "). Cancelling.")
                cancel()
                return true
            }
        }
        return canCancel && flight == null
    }

    private fun closestPathPos(path: IPath): Pair<Double, BlockPos?> {
        var best = -1.0
        var bestPos: BlockPos? = null
        for (movement in path.movements()) {
            for (pos in (movement as Movement).getValidPositions()) {
                val dist = VecUtils.entityDistanceToCenter(ctx.player(), pos)
                if (dist < best || best == -1.0) {
                    best = dist
                    bestPos = pos
                }
            }
        }
        return Pair(best, bestPos)
    }

    private fun shouldPause(): Boolean {
        val current = behavior.getInProgress()
        if (!current.isPresent) return false
        if (!ctx.player().onGround()) return false
        if (!MovementHelper.canWalkOn(ctx, ctx.playerFeet().below())) return false
        if (!MovementHelper.canWalkThrough(ctx, ctx.playerFeet()) || !MovementHelper.canWalkThrough(ctx, ctx.playerFeet().above())) return false
        if (!path.movements()[pathPosition].safeToCancel()) return false
        val currentBest = current.get().bestPathSoFar()
        if (!currentBest.isPresent) return false
        var positions = currentBest.get().positions()
        if (positions.size < 3) return false
        positions = positions.subList(1, positions.size)
        return positions.contains(ctx.playerFeet())
    }

    private fun possiblyOffPath(status: Pair<Double, BlockPos?>, leniency: Double): Boolean {
        val distanceFromPath = status.first()
        if (distanceFromPath > leniency) {
            if (path.movements()[pathPosition] is MovementFall) {
                val fallDest = path.positions()[pathPosition + 1]
                return VecUtils.entityFlatDistanceToCenter(ctx.player(), fallDest) >= leniency
            }
            return true
        }
        return false
    }

    open fun snipsnapifpossible(): Boolean {
        if (!ctx.player().onGround() && ctx.world().getFluidState(ctx.playerFeet()).isEmpty) return false
        else if (ctx.player().deltaMovement.y < -0.1) return false
        val index = path.positions().indexOf(ctx.playerFeet())
        if (index == -1) return false
        pathPosition = index
        clearKeys()
        return true
    }

    private fun shouldSprintNextTick(): Boolean {
        val requested = behavior.baritone.getInputOverrideHandler().isInputForcedDown(Input.SPRINT)
        behavior.baritone.getInputOverrideHandler().setInputForceState(Input.SPRINT, false)
        if (!CalculationContext.canSprintNow(ctx.player())) return false
        val current = path.movements()[pathPosition]
        if (Baritone.settings().sprintJumping.value && !SpeedModule.isOverridingHorizontalSpeed() && !behavior.baritone.getInputOverrideHandler().isInputForcedDown(Input.SNEAK)) {
            flight = SprintJump.plan(ctx, path, pathPosition)
            if (flight != null) {
                steer(true)
                return true
            }
        }
        if (current is MovementTraverse && !Baritone.settings().assumeStep.value && StepModule.effectiveStepHeight() < 1.0 && pathPosition < path.length() - 3) {
            val next = path.movements()[pathPosition + 1]
            if (next is MovementAscend && sprintableAscend(ctx, current, next, path.movements()[pathPosition + 2])) {
                if (skipNow(ctx, current)) {
                    logDebug("Skipping traverse to straight ascend")
                    pathPosition++
                    onChangeInPathPosition()
                    onTick()
                    behavior.baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, true)
                    return true
                } else logDebug("Too far to the side to safely sprint ascend")
            }
        }
        if (requested) {
            if (Baritone.settings().headHitters.value && !SpeedModule.isOverridingHorizontalSpeed()) headHitJump(current)
            return true
        }
        if (current is MovementDescend) {
            if (pathPosition < path.length() - 2) {
                val next = path.movements()[pathPosition + 1]
                if (MovementHelper.canUseFrostWalker(ctx, next.getDest().below())) {
                    if (next is MovementTraverse || next is MovementParkour) {
                        val couldPlaceInstead = Baritone.settings().allowPlace.value && behavior.baritone.getInventoryBehavior().hasGenericThrowaway() && next is MovementParkour
                        val sameFlatDirection = current.getDirection().above().offset(next.getDirection()) != BlockPos.ZERO && current.getDirection().above().cross(next.getDirection()) == BlockPos.ZERO
                        if (sameFlatDirection && !couldPlaceInstead) current.forceSafeMode()
                    }
                }
            }
            if (current.safeMode() && !current.skipToAscend()) {
                logDebug("Sprinting would be unsafe")
                return false
            }
            if (pathPosition < path.length() - 2) {
                val next = path.movements()[pathPosition + 1]
                if (next is MovementAscend && current.getDirection().above() == next.getDirection().below()) {
                    pathPosition++
                    onChangeInPathPosition()
                    onTick()
                    logDebug("Skipping descend to straight ascend")
                    return true
                }
                if (canSprintFromDescendInto(ctx, current, next)) {
                    if (next is MovementDescend && pathPosition < path.length() - 3) {
                        val nextNext = path.movements()[pathPosition + 2]
                        if (nextNext is MovementDescend && !canSprintFromDescendInto(ctx, next, nextNext)) return false
                    }
                    if (ctx.playerFeet() == current.getDest()) {
                        pathPosition++
                        onChangeInPathPosition()
                        onTick()
                    }
                    return true
                }
            }
        }
        if (current is MovementAscend && pathPosition != 0) {
            val prev = path.movements()[pathPosition - 1]
            if (prev is MovementDescend && prev.getDirection().above() == current.getDirection().below()) {
                val center = current.getSrc().above()
                if (ctx.player().position().y >= center.y - 0.07) {
                    behavior.baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, false)
                    return true
                }
            }
            if (pathPosition < path.length() - 2 && prev is MovementTraverse && sprintableAscend(ctx, prev, current, path.movements()[pathPosition + 1])) return true
        }
        if (current is MovementFall) {
            val data = overrideFall(current)
            if (data != null) {
                val fallDest = BetterBlockPos(data.second())
                if (!path.positions().contains(fallDest)) {
                    throw IllegalStateException(String.format("Fall override at %s %s %s returned illegal destination %s %s %s", current.getSrc(), fallDest))
                }
                if (ctx.playerFeet() == fallDest) {
                    pathPosition = path.positions().indexOf(fallDest)
                    onChangeInPathPosition()
                    onTick()
                    return true
                }
                clearKeys()
                val src = current.getSrc()
                val dest = current.getDest()
                val fakeState = MovementState()
                if (!MovementHelper.openDoors(ctx, fakeState, src, BetterBlockPos(dest.x, src.y, dest.z))) {
                    val forceRotations = fakeState.getTarget().hasToForceRotations()
                    fakeState.getTarget().getRotation().ifPresent { behavior.baritone.getLookBehavior().updateTarget(it, forceRotations) }
                    fakeState.getInputStates().forEach { input, state -> behavior.baritone.getInputOverrideHandler().setInputForceState(input, state) }
                    fakeState.getInputStates().clear()
                    return true
                }
                behavior.baritone.getLookBehavior().updateTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), data.first(), ctx.playerRotations()), false)
                behavior.baritone.getInputOverrideHandler().setInputForceState(Input.MOVE_FORWARD, true)
                return true
            }
        }
        return false
    }

    private fun fly(): Boolean {
        val flight = flight!!
        if (!ctx.player().onGround() && !ctx.player().isInWater && !ctx.player().isInLava && !ctx.player().onClimbable() && flight.ticks < SprintJump.MAX_TICKS && Baritone.settings().sprintJumping.value) {
            steer(false)
            sprintNextTick = true
            return true
        }
        var i = pathPosition
        while (i < Math.min(path.movements().size, pathPosition + flight.floors.size)) {
            if ((path.movements()[i] as Movement).getValidPositions().contains(ctx.playerFeet())) {
                pathPosition = i
                break
            }
            i++
        }
        this.flight = null
        onChangeInPathPosition()
        return false
    }

    private fun steer(takeoff: Boolean) {
        clearKeys()
        behavior.baritone.getLookBehavior().updateTarget(flight!!.steer(ctx), false)
        behavior.baritone.getInputOverrideHandler().setInputForceState(Input.MOVE_FORWARD, true)
        behavior.baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, takeoff)
    }

    private fun headHitJump(current: IMovement) {
        if (!canStartHeadHitting(current) || !underHeadBonkCeiling(current.getDirection(), ctx.playerFeet()) || !clearOfLedgesAhead(current.getDirection())) return
        behavior.baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, true)
    }

    private fun canStartHeadHitting(current: IMovement): Boolean {
        if (!(current is MovementTraverse || current is MovementDiagonal) || current.getDirection().y != 0) return false
        if (current is MovementDiagonal && !Baritone.settings().headHittersDiagonal.value) return false
        if (!ctx.player().onGround() || MovementHelper.isLiquid(ctx, ctx.playerFeet())) return false
        if (!ctx.player().onGround() || MovementHelper.isLiquid(ctx, ctx.playerFeet()) || ctx.player().isInWater) return false
        if ((current as Movement).toBreakCached == null || current.toBreakCached!!.isNotEmpty()) return false
        return !behavior.baritone.getInputOverrideHandler().isInputForcedDown(Input.SNEAK)
    }

    private fun underHeadBonkCeiling(dir: BlockPos, feet: BetterBlockPos): Boolean {
        val ceiling = feet.above(2)
        if (MovementHelper.fullyPassable(ctx, ceiling) || !MovementHelper.isBlockNormalCube(ctx.world().getBlockState(ceiling))) return false
        return clearOfCeilingEntrance(feet, dir.x, 0) && clearOfCeilingEntrance(feet, 0, dir.z)
    }

    private fun clearOfCeilingEntrance(feet: BetterBlockPos, dx: Int, dz: Int): Boolean {
        if (dx == 0 && dz == 0) return true
        val behind = feet.offset(-dx, 0, -dz).above(2)
        if (MovementHelper.fullyPassable(ctx, behind)) {
            val flatDist = Math.abs(dx * (behind.x + 0.5 - ctx.player().position().x)) + Math.abs(dz * (behind.z + 0.5 - ctx.player().position().z))
            return flatDist >= 0.8
        }
        return true
    }

    private fun clearOfLedgesAhead(dir: BlockPos): Boolean {
        for (i in 1..2) {
            if (pathPosition + i > path.length() - 2 || path.movements()[pathPosition + i].getDirection() != dir) return false
            val next = path.movements()[pathPosition + i] as Movement
            if (next.toPlaceCached != null && next.toPlaceCached!!.isNotEmpty()) return false
            val floor = next.getDest().below()
            if (MovementHelper.isLiquid(ctx, floor) || !MovementHelper.canWalkOn(ctx, floor)) return false
        }
        return true
    }

    private fun overrideFall(movement: MovementFall): Pair<Vec3, BlockPos>? {
        val dir: Vec3i = movement.getDirection()
        if (dir.y < -3) return null
        if (movement.toBreakCached!!.isNotEmpty()) return null
        val flatDir = Vec3i(dir.x, 0, dir.z)
        var i = pathPosition + 1
        outer@ while (i < path.length() - 1 && i < pathPosition + 3) {
            val next = path.movements()[i]
            if (next !is MovementTraverse) break
            if (flatDir != next.getDirection()) break
            for (y in next.getDest().y..movement.getSrc().y + 1) {
                val chk = BlockPos(next.getDest().x, y, next.getDest().z)
                if (!MovementHelper.fullyPassable(ctx, chk)) break@outer
            }
            if (!MovementHelper.canWalkOn(ctx, next.getDest().below())) break
            i++
        }
        i--
        if (i == pathPosition) return null
        val len = i - pathPosition - 0.4
        return Pair(Vec3(flatDir.x * len + movement.getDest().x + 0.5, movement.getDest().y.toDouble(), flatDir.z * len + movement.getDest().z + 0.5), movement.getDest().offset(flatDir.x * (i - pathPosition), 0, flatDir.z * (i - pathPosition)))
    }

    private fun onChangeInPathPosition() {
        clearKeys()
        ticksOnCurrent = 0
    }

    private fun clearKeys() {
        behavior.baritone.getInputOverrideHandler().clearAllKeys()
    }

    private fun cancel() {
        clearKeys()
        behavior.baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock()
        pathPosition = path.length() + 3
        failed = true
    }

    override fun getPosition(): Int = pathPosition

    open fun trySplice(next: PathExecutor?): PathExecutor {
        if (next == null) return cutIfTooLong()
        return SplicedPath.trySplice(path, next.path, false).map { spliced ->
            if (spliced.getDest() != next.getPath().getDest()) throw IllegalStateException(String.format("Path has end %s instead of %s after splicing", spliced.getDest(), next.getPath().getDest()))
            val ret = PathExecutor(behavior, spliced)
            ret.pathPosition = pathPosition
            ret.currentMovementOriginalCostEstimate = currentMovementOriginalCostEstimate
            ret.costEstimateIndex = costEstimateIndex
            ret.ticksOnCurrent = ticksOnCurrent
            ret.flight = flight
            ret
        }.orElseGet(this::cutIfTooLong)
    }

    private fun cutIfTooLong(): PathExecutor {
        if (pathPosition > Baritone.settings().maxPathHistoryLength.value) {
            val cutoffAmt = Baritone.settings().pathHistoryCutoffAmount.value
            val newPath = CutoffPath(path, cutoffAmt, path.length() - 1)
            if (newPath.getDest() != path.getDest()) throw IllegalStateException(String.format("Path has end %s instead of %s after trimming its start", newPath.getDest(), path.getDest()))
            logDebug("Discarding earliest segment movements, length cut from " + path.length() + " to " + newPath.length())
            val ret = PathExecutor(behavior, newPath)
            ret.pathPosition = pathPosition - cutoffAmt
            ret.currentMovementOriginalCostEstimate = currentMovementOriginalCostEstimate
            if (costEstimateIndex != null) ret.costEstimateIndex = costEstimateIndex!! - cutoffAmt
            ret.ticksOnCurrent = ticksOnCurrent
            ret.flight = flight
            return ret
        }
        return this
    }

    override fun getPath(): IPath = path
    open fun failed(): Boolean = failed
    open fun finished(): Boolean = pathPosition >= path.length()
    open fun toBreak(): Set<BlockPos> = Collections.unmodifiableSet(toBreak)
    open fun toPlace(): Set<BlockPos> = Collections.unmodifiableSet(toPlace)
    open fun toWalkInto(): Set<BlockPos> = Collections.unmodifiableSet(toWalkInto)
    open fun isSprinting(): Boolean = sprintNextTick

    companion object {
        private const val MAX_MAX_DIST_FROM_PATH = 3.0
        private const val MAX_DIST_FROM_PATH = 2.0
        private const val MAX_TICKS_AWAY = 200.0

        private fun skipNow(ctx: IPlayerContext, current: IMovement): Boolean {
            val offTarget = Math.abs(current.getDirection().x * (current.getSrc().z + 0.5 - ctx.player().position().z)) + Math.abs(current.getDirection().z * (current.getSrc().x + 0.5 - ctx.player().position().x))
            if (offTarget > 0.1) return false
            val headBonk = current.getSrc().subtract(current.getDirection()).above(2)
            if (MovementHelper.fullyPassable(ctx, headBonk)) return true
            val flatDist = Math.abs(current.getDirection().x * (headBonk.x + 0.5 - ctx.player().position().x)) + Math.abs(current.getDirection().z * (headBonk.z + 0.5 - ctx.player().position().z))
            return flatDist > 0.8
        }

        private fun sprintableAscend(ctx: IPlayerContext, current: MovementTraverse, next: MovementAscend, nextnext: IMovement): Boolean {
            if (!Baritone.settings().sprintAscends.value) return false
            if (Baritone.settings().assumeStep.value || StepModule.effectiveStepHeight() >= 1.0) return false
            if (current.getDirection() != next.getDirection().below()) return false
            if (nextnext.getDirection().x != next.getDirection().x || nextnext.getDirection().z != next.getDirection().z) return false
            if (!MovementHelper.canWalkOn(ctx, current.getDest().below())) return false
            if (!MovementHelper.canWalkOn(ctx, next.getDest().below())) return false
            if (next.toBreakCached!!.isNotEmpty()) return false
            for (x in 0 until 2) {
                for (y in 0 until 3) {
                    var chk: BlockPos = current.getSrc().above(y)
                    if (x == 1) chk = chk.offset(current.getDirection())
                    if (!MovementHelper.fullyPassable(ctx, chk)) return false
                }
            }
            if (MovementHelper.avoidWalkingInto(ctx.world().getBlockState(current.getSrc().above(3)))) return false
            return !MovementHelper.avoidWalkingInto(ctx.world().getBlockState(next.getDest().above(2)))
        }

        private fun canSprintFromDescendInto(ctx: IPlayerContext, current: IMovement, next: IMovement): Boolean {
            if (next is MovementDescend && next.getDirection() == current.getDirection()) return true
            if (!MovementHelper.canWalkOn(ctx, current.getDest().offset(current.getDirection()))) return false
            if (next is MovementTraverse && next.getDirection() == current.getDirection()) return true
            return next is MovementDiagonal && Baritone.settings().allowOvershootDiagonalDescend.value
        }
    }
}
