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

package meow.ancient.client.navigation.baritone.utils.pathing

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.monster.Enderman
import net.minecraft.world.entity.monster.spider.Spider
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin
import meow.ancient.client.navigation.baritone.Baritone
import java.util.ArrayList
import java.util.Collections

class Avoidance {
    private val centerX: Int
    private val centerY: Int
    private val centerZ: Int
    private val coefficient: Double
    private val radius: Int
    private val radiusSq: Int

    constructor(center: BlockPos, coefficient: Double, radius: Int) : this(center.x, center.y, center.z, coefficient, radius)

    constructor(centerX: Int, centerY: Int, centerZ: Int, coefficient: Double, radius: Int) {
        this.centerX = centerX
        this.centerY = centerY
        this.centerZ = centerZ
        this.coefficient = coefficient
        this.radius = radius
        this.radiusSq = radius * radius
    }

    fun coefficient(x: Int, y: Int, z: Int): Double {
        val xDiff = x - centerX
        val yDiff = y - centerY
        val zDiff = z - centerZ
        return if (xDiff * xDiff + yDiff * yDiff + zDiff * zDiff <= radiusSq) coefficient else 1.0
    }

    fun applySpherical(map: Long2DoubleOpenHashMap) {
        for (x in -radius..radius) {
            for (y in -radius..radius) {
                for (z in -radius..radius) {
                    if (x * x + y * y + z * z <= radius * radius) {
                        val hash = BetterBlockPos.longHash(centerX + x, centerY + y, centerZ + z)
                        map.put(hash, map.get(hash) * coefficient)
                    }
                }
            }
        }
    }

    companion object {
        @JvmStatic
        fun create(ctx: IPlayerContext): List<Avoidance> {
            if (!Baritone.settings().avoidance.value) return Collections.emptyList()
            val res = ArrayList<Avoidance>()
            val mobSpawnerCoeff = Baritone.settings().mobSpawnerAvoidanceCoefficient.value
            val mobCoeff = Baritone.settings().mobAvoidanceCoefficient.value
            if (mobSpawnerCoeff != 1.0) {
                ctx.worldData().getCachedWorld().getLocationsOf("mob_spawner", 1, ctx.playerFeet().x, ctx.playerFeet().z, 2)
                    .forEach { mobspawner -> res.add(Avoidance(mobspawner, mobSpawnerCoeff, Baritone.settings().mobSpawnerAvoidanceRadius.value)) }
            }
            if (mobCoeff != 1.0) {
                ctx.entitiesStream()
                    .filter { it is Mob }
                    .filter { it !is Spider || ctx.player().getLightLevelDependentMagicValue() < 0.5 }
                    .filter { it !is ZombifiedPiglin || it.lastHurtByMob != null }
                    .filter { it !is Enderman || it.isCreepy }
                    .forEach { entity -> res.add(Avoidance(entity.blockPosition(), mobCoeff, Baritone.settings().mobAvoidanceRadius.value)) }
            }
            return res
        }
    }
}
