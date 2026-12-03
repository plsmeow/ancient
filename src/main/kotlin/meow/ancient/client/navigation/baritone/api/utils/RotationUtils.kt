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

package meow.ancient.client.navigation.baritone.api.utils

import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.BaseFireBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.Shapes
import java.util.Optional

class RotationUtils private constructor() {
    companion object {
        @JvmField val DEG_TO_RAD: Double = Math.PI / 180.0
        @JvmField val DEG_TO_RAD_F: Float = DEG_TO_RAD.toFloat()
        @JvmField val RAD_TO_DEG: Double = 180.0 / Math.PI
        @JvmField val RAD_TO_DEG_F: Float = RAD_TO_DEG.toFloat()
        private val BLOCK_SIDE_MULTIPLIERS = arrayOf(
            Vec3(0.5, 0.0, 0.5), Vec3(0.5, 1.0, 0.5), Vec3(0.5, 0.5, 0.0),
            Vec3(0.5, 0.5, 1.0), Vec3(0.0, 0.5, 0.5), Vec3(1.0, 0.5, 0.5)
        )

        @JvmStatic fun calcRotationFromCoords(orig: BlockPos, dest: BlockPos): Rotation =
            calcRotationFromVec3d(Vec3(orig.x.toDouble(), orig.y.toDouble(), orig.z.toDouble()), Vec3(dest.x.toDouble(), dest.y.toDouble(), dest.z.toDouble()))

        @JvmStatic fun wrapAnglesToRelative(current: Rotation, target: Rotation): Rotation {
            if (current.yawIsReallyClose(target)) return Rotation(current.getYaw(), target.getPitch())
            return target.subtract(current).normalize().add(current)
        }

        @JvmStatic fun calcRotationFromVec3d(orig: Vec3, dest: Vec3, current: Rotation): Rotation =
            wrapAnglesToRelative(current, calcRotationFromVec3d(orig, dest))

        private fun calcRotationFromVec3d(orig: Vec3, dest: Vec3): Rotation {
            val delta = doubleArrayOf(orig.x - dest.x, orig.y - dest.y, orig.z - dest.z)
            val yaw = Mth.atan2(delta[0], -delta[2])
            val dist = Math.sqrt(delta[0] * delta[0] + delta[2] * delta[2])
            val pitch = Mth.atan2(delta[1], dist)
            return Rotation((yaw * RAD_TO_DEG).toFloat(), (pitch * RAD_TO_DEG).toFloat())
        }

        @JvmStatic fun calcLookDirectionFromRotation(rotation: Rotation): Vec3 {
            val flatZ = Mth.cos(((-rotation.getYaw() * DEG_TO_RAD_F) - Math.PI.toFloat()).toDouble())
            val flatX = Mth.sin(((-rotation.getYaw() * DEG_TO_RAD_F) - Math.PI.toFloat()).toDouble())
            val pitchBase = -Mth.cos((-rotation.getPitch() * DEG_TO_RAD_F).toDouble())
            val pitchHeight = Mth.sin((-rotation.getPitch() * DEG_TO_RAD_F).toDouble())
            return Vec3((flatX * pitchBase).toDouble(), pitchHeight.toDouble(), (flatZ * pitchBase).toDouble())
        }

        @Deprecated("")
        @JvmStatic fun calcVec3dFromRotation(rotation: Rotation): Vec3 = calcLookDirectionFromRotation(rotation)

        @JvmStatic fun reachable(ctx: IPlayerContext, pos: BlockPos): Optional<Rotation> = reachable(ctx, pos, false)
        @JvmStatic fun reachable(ctx: IPlayerContext, pos: BlockPos, wouldSneak: Boolean): Optional<Rotation> =
            reachable(ctx, pos, ctx.playerController().getBlockReachDistance(), wouldSneak)
        @JvmStatic fun reachable(ctx: IPlayerContext, pos: BlockPos, blockReachDistance: Double): Optional<Rotation> =
            reachable(ctx, pos, blockReachDistance, false)

        @JvmStatic fun reachable(ctx: IPlayerContext, inputPos: BlockPos, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> {
            val pos = if (inputPos is BetterBlockPos) BlockPos(inputPos.x, inputPos.y, inputPos.z) else inputPos
            if (BaritoneAPI.getSettings().remainWithExistingLookDirection.value && ctx.isLookingAt(pos)) {
                val hypothetical = ctx.playerRotations().add(Rotation(0f, 0.0001f))
                if (wouldSneak) {
                    val result = RayTraceUtils.rayTraceTowards(ctx.player(), hypothetical, blockReachDistance, true)
                    if (result.type == HitResult.Type.BLOCK && (result as BlockHitResult).blockPos == pos) return Optional.of(hypothetical)
                } else return Optional.of(hypothetical)
            }
            var possibleRotation = reachableCenter(ctx, pos, blockReachDistance, wouldSneak)
            if (possibleRotation.isPresent) return possibleRotation
            val state: BlockState = ctx.world().getBlockState(pos)
            var shape = state.getShape(ctx.world(), pos)
            if (shape.isEmpty) shape = Shapes.block()
            for (sideOffset in BLOCK_SIDE_MULTIPLIERS) {
                val xDiff = shape.min(Direction.Axis.X) * sideOffset.x + shape.max(Direction.Axis.X) * (1 - sideOffset.x)
                val yDiff = shape.min(Direction.Axis.Y) * sideOffset.y + shape.max(Direction.Axis.Y) * (1 - sideOffset.y)
                val zDiff = shape.min(Direction.Axis.Z) * sideOffset.z + shape.max(Direction.Axis.Z) * (1 - sideOffset.z)
                possibleRotation = reachableOffset(ctx, pos, Vec3(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble()).add(xDiff, yDiff, zDiff), blockReachDistance, wouldSneak)
                if (possibleRotation.isPresent) return possibleRotation
            }
            return Optional.empty()
        }

        @JvmStatic fun reachableOffset(ctx: IPlayerContext, pos: BlockPos, offsetPos: Vec3, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> {
            val eyes = if (wouldSneak) RayTraceUtils.inferSneakingEyePosition(ctx.player()) else ctx.player().getEyePosition(1.0f)
            val rotation = calcRotationFromVec3d(eyes, offsetPos, ctx.playerRotations())
            val actualRotation = BaritoneAPI.getProvider().getBaritoneForPlayer(ctx.player())!!.getLookBehavior().getAimProcessor().peekRotation(rotation)
            val result = RayTraceUtils.rayTraceTowards(ctx.player(), actualRotation, blockReachDistance, wouldSneak)
            if (result.type == HitResult.Type.BLOCK) {
                val hitPos = (result as BlockHitResult).blockPos
                if (hitPos == pos) return Optional.of(rotation)
                if (ctx.world().getBlockState(pos).block is BaseFireBlock && hitPos == pos.below()) return Optional.of(rotation)
            }
            return Optional.empty()
        }

        @JvmStatic fun reachableCenter(ctx: IPlayerContext, pos: BlockPos, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> =
            reachableOffset(ctx, pos, VecUtils.calculateBlockCenter(ctx.world(), pos), blockReachDistance, wouldSneak)

        @Deprecated("")
        @JvmStatic fun reachable(entity: LocalPlayer, pos: BlockPos, blockReachDistance: Double): Optional<Rotation> =
            reachable(entity, pos, blockReachDistance, false)
        @Deprecated("")
        @JvmStatic fun reachable(entity: LocalPlayer, pos: BlockPos, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> {
            val baritone: IBaritone? = BaritoneAPI.getProvider().getBaritoneForPlayer(entity)
            return reachable(baritone!!.getPlayerContext(), pos, blockReachDistance, wouldSneak)
        }

        @Deprecated("")
        @JvmStatic fun reachableOffset(entity: Entity, pos: BlockPos, offsetPos: Vec3, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> {
            val eyes = if (wouldSneak) RayTraceUtils.inferSneakingEyePosition(entity) else entity.getEyePosition(1.0f)
            val rotation = calcRotationFromVec3d(eyes, offsetPos, Rotation(entity.yRot, entity.xRot))
            val result = RayTraceUtils.rayTraceTowards(entity, rotation, blockReachDistance, wouldSneak)
            if (result.type == HitResult.Type.BLOCK) {
                val hitPos = (result as BlockHitResult).blockPos
                if (hitPos == pos) return Optional.of(rotation)
                if (entity.level().getBlockState(pos).block is BaseFireBlock && hitPos == pos.below()) return Optional.of(rotation)
            }
            return Optional.empty()
        }

        @Deprecated("")
        @JvmStatic fun reachableCenter(entity: Entity, pos: BlockPos, blockReachDistance: Double, wouldSneak: Boolean): Optional<Rotation> =
            reachableOffset(entity, pos, VecUtils.calculateBlockCenter(entity.level(), pos), blockReachDistance, wouldSneak)
    }
}
