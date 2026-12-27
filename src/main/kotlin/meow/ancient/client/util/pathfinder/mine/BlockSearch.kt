package meow.ancient.client.util.pathfinder.mine

import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.chunk.status.ChunkStatus

internal class BlockSearch(
    private val level: ClientLevel,
    private val origin: BlockPos,
    private val block: Block,
    private val excluded: Set<BlockPos>
) {
    private class Section(val x: Int, val y: Int, val z: Int, val distance: Int)
    private val sections = ArrayList<Section>()
    private var cursor = 0
    private var bestDistance = PathFinderModule.mineRadius.toInt().let { it * it + 1 }
    var result: BlockPos? = null
        private set

    init {
        val radius = PathFinderModule.mineRadius.toInt()
        fun axisDistance(value: Int, section: Int): Int {
            val delta = value - value.coerceIn(section * 16, section * 16 + 15)
            return delta * delta
        }
        val minY = maxOf(level.minY, origin.y - radius) shr 4
        val maxY = minOf(level.maxY, origin.y + radius) shr 4
        for (x in ((origin.x - radius) shr 4)..((origin.x + radius) shr 4)) {
            for (z in ((origin.z - radius) shr 4)..((origin.z + radius) shr 4)) {
                if (!level.hasChunk(x, z)) continue
                for (y in minY..maxY) {
                    val d = axisDistance(origin.x, x) + axisDistance(origin.y, y) + axisDistance(origin.z, z)
                    if (d < bestDistance) sections.add(Section(x, y, z, d))
                }
            }
        }
        sections.sortBy { it.distance }
    }

    fun advance(): Boolean {
        val deadline = System.nanoTime() + 1_500_000L
        while (cursor < sections.size) {
            if (System.nanoTime() >= deadline) return false
            val next = sections[cursor++]
            if (next.distance >= bestDistance) break
            val chunk = level.getChunk(next.x, next.z, ChunkStatus.FULL, false) ?: continue
            val section = chunk.getSection(level.getSectionIndexFromSectionY(next.y))
            if (!section.maybeHas { it.block === block }) continue
            for (y in 0..15) for (z in 0..15) for (x in 0..15) {
                if (section.getBlockState(x, y, z).block !== block) continue
                val bx = next.x * 16 + x
                val by = next.y * 16 + y
                val bz = next.z * 16 + z
                val dx = bx - origin.x
                val dy = by - origin.y
                val dz = bz - origin.z
                val distance = dx * dx + dy * dy + dz * dz
                if (distance >= bestDistance || dx == 0 && dz == 0 && dy == -1) continue
                val pos = BlockPos(bx, by, bz)
                if (pos in excluded || !level.worldBorder.isWithinBounds(pos)) continue
                bestDistance = distance
                result = pos
            }
        }
        return true
    }
}
