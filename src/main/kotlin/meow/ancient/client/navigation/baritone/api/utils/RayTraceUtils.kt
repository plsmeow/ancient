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

import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

class RayTraceUtils private constructor() {
    companion object {
        @JvmStatic fun rayTraceTowards(entity: Entity, rotation: Rotation, blockReachDistance: Double): HitResult =
            rayTraceTowards(entity, rotation, blockReachDistance, false)

        @JvmStatic fun rayTraceTowards(entity: Entity, rotation: Rotation, blockReachDistance: Double, wouldSneak: Boolean): HitResult {
            val start = if (wouldSneak) inferSneakingEyePosition(entity) else entity.getEyePosition(1.0f)
            val direction = RotationUtils.calcLookDirectionFromRotation(rotation)
            val end = start.add(direction.x * blockReachDistance, direction.y * blockReachDistance, direction.z * blockReachDistance)
            return entity.level().clip(ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity))
        }

        @JvmStatic fun inferSneakingEyePosition(entity: Entity): Vec3 =
            Vec3(entity.x, entity.y + entity.getEyeHeight(Pose.CROUCHING), entity.z)
    }
}
