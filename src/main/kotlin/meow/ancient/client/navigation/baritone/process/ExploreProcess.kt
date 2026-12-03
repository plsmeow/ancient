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

package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.cache.ICachedWorld
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalYLevel
import meow.ancient.client.navigation.baritone.api.process.IExploreProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.MyChunkPos
import meow.ancient.client.navigation.baritone.cache.CachedWorld
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.Path
import java.util.ArrayList
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ChunkPos

class ExploreProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), IExploreProcess {

    private var explorationOrigin: BlockPos? = null

    private var filter: IChunkFilter? = null

    private var distanceCompleted: Int = 0

    override fun isActive(): Boolean {
        return explorationOrigin !== null
    }

    override fun explore(centerX: Int, centerZ: Int) {
        explorationOrigin = BlockPos(centerX, 0, centerZ)
        distanceCompleted = 0
    }

    @Throws(Exception::class)
    override fun applyJsonFilter(path: Path, invert: Boolean) {
        filter = JsonChunkFilter(path, invert)
    }

    @Suppress("EXPOSED_FUNCTION_RETURN_TYPE")
    open fun calcFilter(): IChunkFilter {
        val filter: IChunkFilter
        if (this.filter !== null) {
            filter = EitherChunk(this.filter, BaritoneChunkCache())
        } else {
            filter = BaritoneChunkCache()
        }
        return filter
    }

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand? {
        if (calcFailed) {
            logDirect("Failed")
            if (Baritone.settings().notificationOnExploreFinished.value) {
                logNotification("Exploration failed", true)
            }
            onLostControl()
            return null
        }
        val filter: IChunkFilter = calcFilter()
        if (!Baritone.settings().disableCompletionCheck.value && filter.countRemain() == 0) {
            logDirect("Explored all chunks")
            if (Baritone.settings().notificationOnExploreFinished.value) {
                logNotification("Explored all chunks", false)
            }
            onLostControl()
            return null
        }
        val closestUncached: Array<Goal>? = closestUncachedChunks(explorationOrigin, filter)
        if (closestUncached === null) {
            logDebug("awaiting region load from disk")
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }
        return PathingCommand(
            GoalComposite(closestUncached),
            PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun closestUncachedChunks(center: BlockPos?, filter: IChunkFilter): Array<Goal>? {
        val chunkX: Int = center!!.getX() shr 4
        val chunkZ: Int = center.getZ() shr 4
        var count: Int = Math.min(
            filter.countRemain(),
            Baritone.settings().exploreChunkSetMinimumSize.value
        )
        val centers = ArrayList<BlockPos>()
        val renderDistance: Int = Baritone.settings().worldExploringChunkOffset.value
        var dist: Int = distanceCompleted
        while (true) {
            var dx: Int = -dist
            while (dx <= dist) {
                val zval: Int = dist - Math.abs(dx)
                multLoop@ for (mult in 0 until 2) {
                    val dz: Int = (mult * 2 - 1) * zval
                    val trueDist: Int = Math.abs(dx) + Math.abs(dz)
                    if (trueDist != dist) {
                        throw IllegalStateException(
                            String.format(
                                "Offset %s %s has distance %s, expected %s",
                                dx, dz, trueDist, dist
                            )
                        )
                    }
                    when (filter.isAlreadyExplored(chunkX + dx, chunkZ + dz)) {
                        Status.UNKNOWN -> return null
                        Status.NOT_EXPLORED -> {}
                        Status.EXPLORED -> continue@multLoop
                        else -> {}
                    }
                    var centerX: Int = ((chunkX + dx) shl 4) + 8
                    var centerZ: Int = ((chunkZ + dz) shl 4) + 8
                    val offset: Int = renderDistance shl 4
                    if (dx < 0) {
                        centerX -= offset
                    } else {
                        centerX += offset
                    }
                    if (dz < 0) {
                        centerZ -= offset
                    } else {
                        centerZ += offset
                    }
                    centers.add(BlockPos(centerX, 0, centerZ))
                }
                dx++
            }
            if (dist % 10 == 0) {
                count = Math.min(
                    filter.countRemain(),
                    Baritone.settings().exploreChunkSetMinimumSize.value
                )
            }
            if (centers.size >= count) {
                return centers.stream()
                    .map { pos: BlockPos -> createGoal(pos.getX(), pos.getZ()) }
                    .toArray { size: Int -> arrayOfNulls<Goal>(size) } as Array<Goal>
            }
            if (centers.isEmpty()) {
                distanceCompleted = dist + 1
            }
            dist++
        }
    }

    private companion object {
        @JvmStatic
        private fun createGoal(x: Int, z: Int): Goal {
            if (Baritone.settings().exploreMaintainY.value == -1) {
                return GoalXZ(x, z)
            }
            return object : GoalXZ(x, z) {
                override fun heuristic(x: Int, y: Int, z: Int): Double {
                    return super.heuristic(x, y, z) +
                        GoalYLevel.calculate(Baritone.settings().exploreMaintainY.value, y)
                }
            }
        }
    }

    private enum class Status {
        EXPLORED, NOT_EXPLORED, UNKNOWN
    }

    private interface IChunkFilter {
        fun isAlreadyExplored(chunkX: Int, chunkZ: Int): Status

        fun countRemain(): Int
    }

    private open inner class BaritoneChunkCache : IChunkFilter {

        private val cache: ICachedWorld? =
            baritone.getWorldProvider().getCurrentWorld()!!.getCachedWorld()

        override fun isAlreadyExplored(chunkX: Int, chunkZ: Int): Status {
            val centerX: Int = chunkX shl 4
            val centerZ: Int = chunkZ shl 4
            if (cache!!.isCached(centerX, centerZ)) {
                return Status.EXPLORED
            }
            if (!(cache as CachedWorld).regionLoaded(centerX, centerZ)) {
                (cache as CachedWorld).tryLoadFromDiskAsync(centerX shr 9, centerZ shr 9)
                return Status.UNKNOWN
            }
            return Status.NOT_EXPLORED
        }

        override fun countRemain(): Int {
            return Int.MAX_VALUE
        }
    }

    private open inner class JsonChunkFilter @Throws(Exception::class) constructor(
        path: Path,
        private val invert: Boolean
    ) : IChunkFilter {

        private val inFilter: LongOpenHashSet
        private val positions: Array<MyChunkPos?>?

        init {
            val gson: Gson = GsonBuilder().create()
            positions = InputStreamReader(Files.newInputStream(path)).use { reader: InputStreamReader ->
                gson.fromJson(reader, Array<MyChunkPos?>::class.java)
            }
            logDirect("Loaded " + positions!!.size + " positions")
            inFilter = LongOpenHashSet()
            for (mcp in positions) {
                inFilter.add(ChunkPos.pack(mcp!!.x, mcp.z))
            }
        }

        override fun isAlreadyExplored(chunkX: Int, chunkZ: Int): Status {
            if (inFilter.contains(ChunkPos.pack(chunkX, chunkZ)) xor invert) {
                return Status.EXPLORED
            } else {
                return Status.UNKNOWN
            }
        }

        override fun countRemain(): Int {
            if (!invert) {
                return Int.MAX_VALUE
            }
            var countRemain: Int = 0
            val bcc = BaritoneChunkCache()
            for (pos in positions!!) {
                if (bcc.isAlreadyExplored(pos!!.x, pos.z) !== Status.EXPLORED) {
                    countRemain++
                    if (countRemain >= Baritone.settings().exploreChunkSetMinimumSize.value) {
                        return countRemain
                    }
                }
            }
            return countRemain
        }
    }

    private open inner class EitherChunk(
        private val a: IChunkFilter?,
        private val b: IChunkFilter?
    ) : IChunkFilter {

        override fun isAlreadyExplored(chunkX: Int, chunkZ: Int): Status {
            if (a!!.isAlreadyExplored(chunkX, chunkZ) === Status.EXPLORED) {
                return Status.EXPLORED
            }
            return b!!.isAlreadyExplored(chunkX, chunkZ)
        }

        override fun countRemain(): Int {
            return Math.min(a!!.countRemain(), b!!.countRemain())
        }
    }

    override fun onLostControl() {
        explorationOrigin = null
    }

    override fun displayName0(): String {
        return "Exploring around " + explorationOrigin +
            ", distance completed " + distanceCompleted +
            ", currently going to " +
            GoalComposite(closestUncachedChunks(explorationOrigin, calcFilter()))
    }
}