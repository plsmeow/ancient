package meow.ancient.module.modules.other

import it.unimi.dsi.fastutil.ints.Int2DoubleOpenHashMap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.minecraft.world.phys.Vec3
import java.util.SplittableRandom
import kotlin.math.*

internal data class EyeBearing(val origin: Vec3, val angle: Double) {
    val dx = cos(angle)
    val dz = sin(angle)

    fun error(x: Int, z: Int): Double {
        val xOffset = x * 16 - origin.x
        val zOffset = z * 16 - origin.z
        return atan2(dx * zOffset - dz * xOffset, dx * xOffset + dz * zOffset)
    }
}

internal data class StrongholdCandidate(val x: Int, val z: Int, val probability: Double) {
    val blockX get() = x * 16
    val blockZ get() = z * 16
}

internal class StrongholdEstimator(private val count: Int) {
    private val rings = intArrayOf(3, 6, 10, 15, 21, 28, 36, 10)
    private val maxChunk = 128 + 192 * (rings.size - 1) + 40 + 11
    private val layouts = IntArray(count * 128)
    private var generated = 0

    private fun generate(index: Int) {
        val random = SplittableRandom(0x51F15EEDL + index)
        var angle = random.nextDouble() * 2 * PI
        var offset = index * 128
        for ((ring, spread) in rings.withIndex()) {
            repeat(spread) {
                val radius = 128 + 192 * ring + random.nextDouble(-40.0, 40.0)
                val x = (cos(angle) * radius).roundToInt() + random.nextInt(-7, 8)
                val z = (sin(angle) * radius).roundToInt() + random.nextInt(-7, 8)
                layouts[offset++] = (x shl 16) or (z and 0xffff)
                if (offset == (index + 1) * 128) return
                angle += 2 * PI / spread
            }
            angle += random.nextDouble() * 2 * PI
        }
    }

    private fun nearest(offset: Int, origin: Vec3): Int {
        var best = 0
        var distance = Double.POSITIVE_INFINITY
        for (i in 0 until 128) {
            val chunk = layouts[offset + i]
            val dx = (chunk shr 16) * 16 + 8 - origin.x
            val dz = chunk.toShort() * 16 + 8 - origin.z
            val squared = dx * dx + dz * dz
            if (squared < distance) {
                distance = squared
                best = i
            }
        }
        return best
    }

    private suspend fun triangulate(samples: List<EyeBearing>, deviation: Double, limit: Int): List<StrongholdCandidate> {
        val context = currentCoroutineContext()
        val ray = samples.last()
        val alongX = abs(ray.dx) >= abs(ray.dz)
        val start = (if (alongX) ray.origin.x else ray.origin.z) / 16
        val side = (if (alongX) ray.origin.z else ray.origin.x) / 16
        val forward = if (alongX) ray.dx else ray.dz
        val slope = if (alongX) ray.dz / ray.dx else ray.dx / ray.dz
        val spread = tan(4 * deviation)
        val slopeLow = (slope - spread) / (1 + slope * spread)
        val slopeHigh = (slope + spread) / (1 - slope * spread)
        val matches = ArrayList<StrongholdCandidate>()
        var total = 0.0
        for (axis in -maxChunk..maxChunk) {
            if (axis % 128 == 0) context.ensureActive()
            val offset = axis - start
            if (offset * forward <= 0.0) continue
            val a = side + offset * slopeLow
            val b = side + offset * slopeHigh
            val low = ceil(min(a, b)).toInt().coerceAtLeast(-maxChunk)
            val high = floor(max(a, b)).toInt().coerceAtMost(maxChunk)
            candidate@ for (cross in low..high) {
                val x = if (alongX) axis else cross
                val z = if (alongX) cross else axis
                var score = 0.0
                for (sample in samples) {
                    val error = sample.error(x, z) / deviation
                    if (abs(error) > 4) continue@candidate
                    score += error * error
                }
                val weight = exp(-0.5 * score)
                matches.add(StrongholdCandidate(x, z, weight))
                total += weight
            }
        }
        if (total == 0.0) return emptyList()
        matches.sortByDescending { it.probability }
        return matches.take(limit).map { it.copy(probability = it.probability / total) }
    }

    suspend fun estimate(samples: List<EyeBearing>, sigma: Double, same: Boolean, limit: Int): List<StrongholdCandidate> {
        val context = currentCoroutineContext()
        val deviation = Math.toRadians(sigma)
        if (same && samples.any { abs(sin(it.angle - samples.last().angle)) > 4 * deviation }) {
            return triangulate(samples, deviation, limit)
        }
        val scale = -0.5 / deviation.pow(2)
        val scores = DoubleArray(count)
        val targets = IntArray(count)
        val votes = IntArray(128)
        var valid = 0
        var peak = Double.NEGATIVE_INFINITY
        layout@ for (index in 0 until count) {
            if (index % 128 == 0) context.ensureActive()
            if (index == generated) generate(generated++)
            val offset = index * 128
            var chosen = -1
            var score = 0.0
            if (!same) votes.fill(0)
            for (sample in samples) {
                val origin = sample.origin
                val i = nearest(offset, origin)
                if (same) {
                    if (chosen != -1 && chosen != i) continue@layout
                    chosen = i
                } else {
                    votes[i]++
                    if (chosen == -1 || votes[i] > votes[chosen] || votes[i] == votes[chosen] && i < chosen) chosen = i
                }
                val chunk = layouts[offset + i]
                val delta = sample.error(chunk shr 16, chunk.toShort().toInt())
                score += delta * delta * scale
            }
            peak = max(peak, score)
            scores[valid] = score
            targets[valid++] = layouts[offset + chosen]
        }
        val weights = Int2DoubleOpenHashMap()
        var total = 0.0
        for (i in 0 until valid) {
            val weight = exp(scores[i] - peak)
            if (weight == 0.0) continue
            weights.addTo(targets[i], weight)
            total += weight
        }
        return weights.int2DoubleEntrySet().sortedByDescending { it.doubleValue }.take(limit).map {
            StrongholdCandidate(it.intKey shr 16, it.intKey.toShort().toInt(), it.doubleValue / total)
        }
    }
}
