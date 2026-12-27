package meow.ancient.client.util.pathfinder.ground

import net.minecraft.core.BlockPos
import kotlin.math.floor
import kotlin.math.hypot

internal class JumpSearch(
    private val loaded: (BlockPos) -> Boolean,
    private val clear: (BlockPos) -> Boolean,
    private val supported: (BlockPos) -> Boolean
) {
    fun expand(from: BlockPos, offer: (BlockPos, Double) -> Unit) {
        if (!clear(from.above(2)) || !clear(from.above(3))) return
        for ((dx, dz) in directions) {
            val edge = from.offset(dx, 0, dz)
            if (!loaded(edge) || supported(edge.below()) || !clear(edge)) continue
            for (offset in offsets.getValue(dx to dz)) {
                val end = from.offset(offset.x, 0, offset.z)
                if (!loaded(end)) continue
                val landing = when {
                    supported(end.below()) && clear(end) -> end
                    offset.length <= 3.0 && supported(end) -> end.above()
                    supported(end.below(2)) && clear(end.below()) && clear(end) -> end.below()
                    else -> continue
                }
                if (!clear(landing.above()) || !clear(landing.above(2))) continue
                if (clearArc(from, landing)) offer(landing, offset.length + 1.4 + (offset.length - 2.0) * 0.4)
            }
        }
    }

    private fun clearArc(from: BlockPos, to: BlockPos): Boolean {
        for (i in 1..16) {
            val x = from.x + 0.5 + (to.x - from.x) * (i / 16.0)
            val z = from.z + 0.5 + (to.z - from.z) * (i / 16.0)
            for (bx in floor(x - 0.3).toInt()..floor(x + 0.3).toInt()) {
                for (bz in floor(z - 0.3).toInt()..floor(z + 0.3).toInt()) {
                    val feet = BlockPos(bx, from.y, bz)
                    if (!loaded(feet)) return false
                    if (feet != to.below() && !clear(feet)) return false
                    if (!clear(feet.above()) || !clear(feet.above(2)) || !clear(feet.above(3))) return false
                }
            }
        }
        return true
    }

    private companion object {
        class Offset(val x: Int, val z: Int, val length: Double)
        val offsets = buildList {
            for (x in -4..4) for (z in -4..4) {
                val length = hypot(x.toDouble(), z.toDouble())
                if (length in 2.0..4.0) add(Offset(x, z, length))
            }
        }.groupBy { it.x.compareTo(0) to it.z.compareTo(0) }
        val directions = offsets.keys
    }
}
