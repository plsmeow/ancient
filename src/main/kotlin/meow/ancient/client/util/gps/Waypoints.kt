package meow.ancient.client.util.gps

import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import meow.ancient.client.config.ClientStorage
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.LevelResource
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

internal data class Waypoint(val name: String, val x: Double, val y: Double, val z: Double, val dimension: String) {
    fun describeIn(target: String): String {
        val original = "$name: $x $y $z (${dimension.substringAfter(':')})"
        if (dimension == target) return original
        val scale = Waypoints.scale(dimension, target) ?: return original
        return "$original → ${x * scale} $y ${z * scale} (${target.substringAfter(':')})"
    }
}

object Waypoints {
    private val overworld = Level.OVERWORLD.identifier().toString()
    private val nether = Level.NETHER.identifier().toString()
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val coordinate = Regex("""(?<![\w.~-])(-?\d{1,8}(?:\.\d+)?)\s*[,; ]\s*(?:[yY]:?\s*)?(-?\d{1,8}(?:\.\d+)?)\s*[,; ]\s*(?:[zZ]:?\s*)?(-?\d{1,8}(?:\.\d+)?)(?![\w.])""")
    private class Data {
        val points = linkedMapOf<String, Waypoint>()
    }

    private var data = Data()
    private var file: File? = null
    private var session: WeakReference<Any>? = null
    internal val dimension get() = mc.level?.dimension()?.identifier()?.toString()
    internal val points: Collection<Waypoint> get() = current().points.values
    internal val scope: File? get() {
        current()
        return file
    }

    internal fun scale(from: String, to: String): Double? = when {
        from == to -> 1.0
        from == overworld && to == nether -> 0.125
        from == nether && to == overworld -> 8.0
        else -> null
    }

    private fun current(): Data {
        val server = mc.singleplayerServer
        val active = server ?: mc.currentServer ?: return data
        if (session?.get() === active) return data
        session = WeakReference(active)
        val key = if (server != null) "local:${server.getWorldPath(LevelResource.ROOT).normalize()}"
            else "remote:${mc.currentServer!!.ip.lowercase()}"
        val target = File(ClientStorage.root, "waypoints/${UUID.nameUUIDFromBytes(key.toByteArray())}.json")
        file = target
        data = try {
            if (target.exists()) target.reader().use { gson.fromJson(it, Data::class.java) } ?: Data() else Data()
        } catch (e: JsonParseException) {
            file = null
            ChatUtil.error("Не удалось прочитать метки: ${e.message}")
            Data()
        } catch (e: IOException) {
            file = null
            ChatUtil.error("Не удалось открыть метки: ${e.message}")
            Data()
        }
        return data
    }

    private fun save() {
        val target = file ?: return
        try {
            target.parentFile.mkdirs()
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writer().use { gson.toJson(data, it) }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            ChatUtil.error("Метки не сохранены: ${e.message}")
        }
    }

    internal fun get(name: String) = current().points[name.lowercase()]

    internal fun put(point: Waypoint) {
        if (current().points.put(point.name.lowercase(), point) != point) save()
    }

    internal fun remove(name: String): Boolean {
        if (current().points.remove(name.lowercase()) == null) return false
        save()
        return true
    }

    internal fun clear() {
        current().points.clear()
        save()
    }

    private fun nextName(prefix: String): String {
        var index = 1
        while (get("$prefix $index") != null) index++
        return "$prefix $index"
    }

    @JvmStatic
    fun addFromChat(text: String): Boolean {
        val dim = dimension ?: return false
        val match = coordinate.find(text) ?: return false
        val (_, x, y, z) = match.groupValues
        val point = Waypoint(nextName("Chat"), x.toDouble(), y.toDouble(), z.toDouble(), dim)
        put(point)
        ChatUtil.success(point.describeIn(dim))
        return true
    }
}
