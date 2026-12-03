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

package meow.ancient.client.navigation.baritone.cache

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.cache.ICachedWorld
import meow.ancient.client.navigation.baritone.api.cache.IWaypointCollection
import meow.ancient.client.navigation.baritone.api.cache.IWorldData
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import net.minecraft.world.level.dimension.DimensionType
import java.nio.file.Path

open class WorldData internal constructor(
    @JvmField val directory: Path,
    dimension: DimensionType,
    dimensionId: ResourceKey<Level>
) : IWorldData {
    @JvmField val cache: CachedWorld = CachedWorld(directory.resolve("cache"), dimension, dimensionId)
    private val waypoints = WaypointCollection(directory.resolve("waypoints"))
    @JvmField val dimension: DimensionType = dimension

    open fun onClose() {
        Baritone.getExecutor().execute {
            System.out.println("Started saving the world in a new thread")
            cache.save()
        }
    }

    override fun getCachedWorld(): ICachedWorld = cache
    override fun getWaypoints(): IWaypointCollection = waypoints
}
