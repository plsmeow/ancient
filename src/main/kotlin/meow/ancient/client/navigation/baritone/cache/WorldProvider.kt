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
import meow.ancient.client.navigation.baritone.api.cache.IWorldProvider
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.utils.Pair
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.LevelResource
import org.apache.commons.lang3.SystemUtils
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HashMap
import java.util.HexFormat
import java.util.Optional

open class WorldProvider(private val baritone: Baritone) : IWorldProvider {
    private val ctx: IPlayerContext = baritone.getPlayerContext()
    private var currentWorld: WorldData? = null
    private var mcWorld: Level? = null

    final override fun getCurrentWorld(): WorldData? {
        detectAndHandleBrokenLoading()
        return currentWorld
    }

    fun initWorld(world: Level) {
        getSaveDirectories(world).ifPresent { dirs ->
            val worldDir = dirs.first()
            val readmeDir = dirs.second()
            try {
                Files.createDirectories(readmeDir)
                Files.write(readmeDir.resolve("readme.txt"), "https://github.com/cabaletta/baritone\n".toByteArray(StandardCharsets.US_ASCII))
            } catch (_: IOException) {
            }
            val worldDataDir = getWorldDataDirectory(worldDir, world)
            try {
                Files.createDirectories(worldDataDir)
            } catch (_: IOException) {
            }
            System.out.println("Baritone world data dir: " + worldDataDir)
            synchronized(worldCache) {
                currentWorld = worldCache.computeIfAbsent(worldDataDir) { d -> WorldData(d, world.dimensionType(), world.dimension()) }
            }
            mcWorld = ctx.world()
        }
    }

    fun closeWorld() {
        val world = currentWorld
        currentWorld = null
        mcWorld = null
        if (world == null) {
            return
        }
        world.onClose()
    }

    private fun getWorldDataDirectory(parent: Path, world: Level): Path {
        val dimId = world.dimension().identifier()
        val type = world.dimensionType()
        val height = type.height().coerceAtLeast(1)
        val minY = type.minY()
        val suffix = when {
            world.dimension() === Level.NETHER && (height == 128 || height == 256) && minY == 0 -> "128"
            world.dimension() === Level.OVERWORLD && height == 384 && minY == -64 -> "384"
            world.dimension() === Level.END && height == 256 && minY == 0 -> "256"
            else -> "${height}_$minY"
        }
        return parent.resolve(dimId.namespace).resolve(dimId.path + "_" + suffix)
    }

    private fun getSaveDirectories(world: Level): Optional<Pair<Path, Path>> {
        val worldDir: Path
        val readmeDir: Path
        if (ctx.minecraft().hasSingleplayerServer()) {
            val savePath = ctx.minecraft().singleplayerServer!!.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
            val saveHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(savePath.toString().toByteArray(StandardCharsets.UTF_8)))
            worldDir = baritone.getDirectory().resolve("singleplayer").resolve(saveHash)
            readmeDir = worldDir
        } else {
            var folderName: String
            val serverData = ctx.minecraft().currentServer
            if (serverData != null) {
                folderName = if (serverData.isRealm) "realms" else serverData.ip
            } else {
                System.out.println("World seems to be a replay. Not loading Baritone cache.")
                currentWorld = null
                mcWorld = ctx.world()
                return Optional.empty()
            }
            if (SystemUtils.IS_OS_WINDOWS) {
                folderName = folderName.replace(":", "_")
            }
            worldDir = baritone.getDirectory().resolve(folderName)
            readmeDir = baritone.getDirectory()
        }
        return Optional.of(Pair(worldDir, readmeDir))
    }

    private fun detectAndHandleBrokenLoading() {
        if (mcWorld !== ctx.world()) {
            if (currentWorld != null) {
                System.out.println("mc.world unloaded unnoticed! Unloading Baritone cache now.")
                closeWorld()
            }
            if (ctx.world() != null) {
                System.out.println("mc.world loaded unnoticed! Loading Baritone cache now.")
                initWorld(ctx.world())
            }
        } else if (currentWorld == null && ctx.world() != null && (ctx.minecraft().hasSingleplayerServer() || ctx.minecraft().currentServer != null)) {
            System.out.println("Retrying to load Baritone cache")
            initWorld(ctx.world())
        }
    }

    companion object {
        private val worldCache: MutableMap<Path, WorldData> = HashMap()

        internal fun saveAll() {
            val worlds = synchronized(worldCache) { worldCache.values.toList() }
            worlds.forEach { it.cache.save() }
        }
    }
}
