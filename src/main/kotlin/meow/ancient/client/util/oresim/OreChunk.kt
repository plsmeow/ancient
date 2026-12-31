package meow.ancient.client.util.oresim

import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
import net.minecraft.util.RandomSource
import java.util.EnumMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class Ore(val label: String, val rgb: Int) {
    COAL("Coal", 0x57575B),
    IRON("Iron", 0xE6BA9B),
    COPPER("Copper", 0xE67A4D),
    GOLD("Gold", 0xFFD83D),
    REDSTONE("Redstone", 0xFF3030),
    LAPIS("Lapis", 0x3879FF),
    DIAMOND("Diamond", 0x43F4F1),
    EMERALD("Emerald", 0x28E875),
    QUARTZ("Quartz", 0xFFF3E6),
    NETHER_GOLD("Nether Gold", 0xFFB51F),
    ANCIENT_DEBRIS("Ancient Debris", 0xB47B67)
}

internal enum class OreBiome {
    NORMAL, BADLANDS, MOUNTAINS, DRIPSTONE, ICE_CAVES, BASALT, CRIMSON, WARPED, DESERT, PLAINS, FOREST, TAIGA, SAVANNA
}

internal enum class OreProfile(vararg val versions: String) {
    CLASSIC("1.12.2"),
    NETHER_UPDATE("1.16.5"),
    CAVES("1.18.2"),
    WILD("1.19.4", "1.20.1"),
    MEDIUM_DIAMONDS("1.20.4", "1.21.1", "1.21.4", "1.21.8"),
    DOUBLE_ANGLES("1.21.11", "26.1.2", "26.2", "26.3"),
    ICE_CAVES("26.4", "26.4.1");

    fun radiusSin(angle: Float): Float {
        if (this == ICE_CAVES) return Mth.sin(angle.toDouble())
        val index = if (this == DOUBLE_ANGLES) (angle * 10430.378350470453).toInt() else (angle * 10430.378f).toInt()
        return sin(index * (2 * PI / 65536)).toFloat()
    }
}

internal class OreChunk(
    val seed: Long,
    val x: Int,
    val z: Int,
    val nether: Boolean,
    val selected: Set<Ore>,
    val profile: OreProfile,
    val biome: (Int, Int, Int) -> OreBiome,
    val surface: (Int, Int) -> Int
) {
    private val positions = EnumMap<Ore, LongOpenHashSet>(Ore::class.java)
    private val minY = if (nether || profile < OreProfile.CAVES) 0 else -64
    private val maxY = when {
        nether -> 127
        profile < OreProfile.CAVES -> 255
        else -> 319
    }

    fun generate(): Map<Ore, LongArray> {
        when (profile) {
            OreProfile.CLASSIC -> generate112()
            OreProfile.NETHER_UPDATE -> generate116()
            else -> generateModern()
        }
        return positions.mapValues { it.value.toLongArray() }
    }

    fun add(ore: Ore, x: Int, y: Int, z: Int): Boolean {
        if (y !in minY..maxY || !nether && y > surface(x, z)) return false
        return positions.getOrPut(ore) { LongOpenHashSet() }.add(BlockPos.asLong(x, y, z))
    }

    fun reachesGround(x: Int, y: Int, z: Int, size: Int): Boolean {
        if (nether) return true
        val padding = Mth.ceil(size / 16f + 0.5f)
        val bottom = y - 2 - padding
        if (bottom <= surface(x, z) + 1) return true
        val radius = Mth.ceil(size / 8f) + padding
        val end = if (profile == OreProfile.ICE_CAVES) radius - 1 else radius
        for (px in x - radius..x + end) for (pz in z - radius..z + end) {
            if (bottom <= surface(px, pz) + 1) return true
        }
        return false
    }
}

internal fun OreChunk.scatter(random: RandomSource, ore: Ore, x: Int, y: Int, z: Int, size: Int) {
    fun offset(distance: Int) = Math.round((random.nextFloat() - random.nextFloat()) * distance)
    repeat(random.nextInt(size + 1)) { i ->
        val distance = minOf(i, 7)
        add(ore, x + offset(distance), y + offset(distance), z + offset(distance))
    }
}

internal fun OreChunk.vein(random: RandomSource, ore: Ore, x: Int, y: Int, z: Int, size: Int, discard: Float = 0f) {
    val angle = (random.nextFloat() * PI.toFloat()).toDouble()
    val dx = sin(angle) * size / 8.0
    val dz = cos(angle) * size / 8.0
    val startY = y + random.nextInt(3) - 2
    val endY = y + random.nextInt(3) - 2
    if (!reachesGround(x, y, z, size)) return

    var placed = 0
    repeat(size) { i ->
        val t = i.toFloat() / size
        val cx = Mth.lerp(t.toDouble(), x + dx, x - dx)
        val cy = Mth.lerp(t.toDouble(), startY.toDouble(), endY.toDouble())
        val cz = Mth.lerp(t.toDouble(), z + dz, z - dz)
        val scale = random.nextDouble() * size / 16.0
        val radius = ((profile.radiusSin(PI.toFloat() * t) + 1f) * scale + 1) / 2
        placed += sphere(ore, cx, cy, cz, radius)
    }
    if (discard > 0f && discard < 1f) repeat(placed) { random.nextFloat() }
}

internal fun OreChunk.sphere(ore: Ore, cx: Double, cy: Double, cz: Double, radius: Double): Int {
    var placed = 0
    for (px in Mth.floor(cx - radius)..Mth.floor(cx + radius)) {
        val rx = (px + 0.5 - cx) / radius
        if (rx * rx >= 1) continue
        for (py in Mth.floor(cy - radius)..Mth.floor(cy + radius)) {
            val ry = (py + 0.5 - cy) / radius
            val xy = rx * rx + ry * ry
            if (xy >= 1) continue
            for (pz in Mth.floor(cz - radius)..Mth.floor(cz + radius)) {
                val rz = (pz + 0.5 - cz) / radius
                if (xy + rz * rz < 1 && add(ore, px, py, pz)) placed++
            }
        }
    }
    return placed
}
