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

import meow.ancient.client.navigation.baritone.api.cache.IWaypoint
import meow.ancient.client.navigation.baritone.api.cache.IWaypointCollection
import meow.ancient.client.navigation.baritone.api.cache.Waypoint
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.Comparator
import java.util.HashMap
import java.util.HashSet
import java.util.Locale
import java.util.stream.Collectors

open class WaypointCollection internal constructor(private val directory: Path) : IWaypointCollection {
    private val waypoints: MutableMap<IWaypoint.Tag, MutableSet<IWaypoint>>

    init {
        if (!Files.exists(directory)) {
            try {
                Files.createDirectories(directory)
            } catch (_: IOException) {
            }
        }
        System.out.println("Would save waypoints to " + directory)
        waypoints = HashMap()
        load()
    }

    private fun load() {
        for (tag in IWaypoint.Tag.values()) {
            load(tag)
        }
    }

    @Synchronized
    private fun load(tag: IWaypoint.Tag) {
        waypoints[tag] = HashSet()
        val fileName = directory.resolve(tag.name.lowercase(Locale.getDefault()) + ".mp4")
        if (!Files.exists(fileName)) {
            return
        }
        try {
            FileInputStream(fileName.toFile()).use { fileIn ->
                BufferedInputStream(fileIn).use { bufIn ->
                    DataInputStream(bufIn).use { input ->
                        val magic = input.readLong()
                        if (magic != WAYPOINT_MAGIC_VALUE) {
                            throw IOException("Bad magic value " + magic)
                        }
                        var length = input.readLong()
                        while (length-- > 0) {
                            val name = input.readUTF()
                            val creationTimestamp = input.readLong()
                            val x = input.readInt()
                            val y = input.readInt()
                            val z = input.readInt()
                            waypoints[tag]!!.add(Waypoint(name, tag, BetterBlockPos(x, y, z), creationTimestamp))
                        }
                    }
                }
            }
        } catch (_: IOException) {
        }
    }

    @Synchronized
    private fun save(tag: IWaypoint.Tag) {
        val fileName = directory.resolve(tag.name.lowercase(Locale.getDefault()) + ".mp4")
        val tempFile = fileName.resolveSibling(fileName.fileName.toString() + ".tmp")
        try {
            FileOutputStream(tempFile.toFile()).use { fileOut ->
                BufferedOutputStream(fileOut).use { bufOut ->
                    DataOutputStream(bufOut).use { output ->
                        output.writeLong(WAYPOINT_MAGIC_VALUE)
                        output.writeLong(waypoints[tag]!!.size.toLong())
                        for (waypoint in waypoints[tag]!!) {
                            output.writeUTF(waypoint.getName())
                            output.writeLong(waypoint.getCreationTimestamp())
                            output.writeInt(waypoint.getLocation().x)
                            output.writeInt(waypoint.getLocation().y)
                            output.writeInt(waypoint.getLocation().z)
                        }
                    }
                }
            }
        } catch (ex: IOException) {
            ex.printStackTrace()
            return
        }
        try {
            CacheFiles.moveIntoPlace(tempFile, fileName)
        } catch (ex: IOException) {
            ex.printStackTrace()
        }
    }

    override fun addWaypoint(waypoint: IWaypoint) {
        if (waypoints[waypoint.getTag()]!!.add(waypoint)) {
            save(waypoint.getTag())
        }
    }

    override fun removeWaypoint(waypoint: IWaypoint) {
        if (waypoints[waypoint.getTag()]!!.remove(waypoint)) {
            save(waypoint.getTag())
        }
    }

    override fun getMostRecentByTag(tag: IWaypoint.Tag): IWaypoint? = waypoints[tag]!!.stream()
        .min(Comparator.comparingLong<IWaypoint> { -it.getCreationTimestamp() }).orElse(null)

    override fun getByTag(tag: IWaypoint.Tag): Set<IWaypoint> = Collections.unmodifiableSet(waypoints[tag]!!)

    override fun getAllWaypoints(): Set<IWaypoint> = waypoints.values.stream()
        .flatMap { it.stream() }.collect(Collectors.toSet())

    companion object {
        private const val WAYPOINT_MAGIC_VALUE: Long = 121977993584L
    }
}
