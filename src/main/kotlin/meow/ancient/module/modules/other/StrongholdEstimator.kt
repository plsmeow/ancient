package meow.ancient.module.modules.other

import it.unimi.dsi.fastutil.ints.Int2DoubleOpenHashMap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.minecraft.world.phys.Vec3
import java.util.SplittableRandom
import kotlin.math.*

internal data class EyeBearing(val origin: Vec3, val angle: Double) {
    val end: Vec3 = origin.add(2048 * cos(angle), 0.0, 2048 * sin(angle))
}

internal data class StrongholdCandidate(val x: Int, val z: Int, val probability: Double)

internal class StrongholdEstimator(private val count: Int) {
    private val rings = intArrayOf(3, 6, 10, 15, 21, 28, 36, 10)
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

    suspend fun estimate(samples: List<EyeBearing>, sigma: Double, same: Boolean, limit: Int): List<StrongholdCandidate> {
        val context = currentCoroutineContext()
        val scale = -0.5 / Math.toRadians(sigma).pow(2)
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
                val angle = atan2(chunk.toShort() * 16 + 8 - origin.z, (chunk shr 16) * 16 + 8 - origin.x)
                val delta = Math.IEEEremainder(angle - sample.angle, 2 * PI)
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
