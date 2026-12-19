package meow.ancient.module.modules.other

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.EndPortalFrameBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

internal class StrongholdPortal(val blocks: Map<BlockPos, BlockState>) {
    val bounds = blocks.keys.map(::AABB).reduce(AABB::minmax)
    val center: Vec3 = bounds.center
    val position: BlockPos = BlockPos.containing(center)
    val active = blocks.values.any { it.block == Blocks.END_PORTAL }
    val eyes = blocks.values.count { it.block == Blocks.END_PORTAL_FRAME && it.getValue(EndPortalFrameBlock.HAS_EYE) }
    val complete = active || blocks.size == 12 && blocks.keys.all {
        val x = kotlin.math.abs(it.x - position.x)
        val z = kotlin.math.abs(it.z - position.z)
        x == 2 && z <= 1 || z == 2 && x <= 1
    }
}

internal class StrongholdPortals {
    private val blocks = mutableMapOf<BlockPos, BlockState>()
    private var groups = emptyList<StrongholdPortal>()
    private var dirty = false
    private var cursor = 0

    fun clear() {
        blocks.clear()
        groups = emptyList()
        dirty = false
        cursor = 0
    }

    fun forget(chunk: LevelChunk) {
        if (blocks.isNotEmpty() && blocks.keys.removeIf { chunk.pos.contains(it) }) dirty = true
    }

    fun scan(chunk: LevelChunk) {
        forget(chunk)
        chunk.findBlocks({ it.block == Blocks.END_PORTAL || it.block == Blocks.END_PORTAL_FRAME }, ::update)
    }

    fun update(pos: BlockPos, state: BlockState) {
        val changed = when (state.block) {
            Blocks.END_PORTAL, Blocks.END_PORTAL_FRAME -> blocks.put(pos.immutable(), state) != state
            else -> blocks.remove(pos) != null
        }
        if (changed) dirty = true
    }

    fun refresh(level: ClientLevel, center: ChunkPos, radius: Int, initial: Boolean) {
        val width = radius * 2 + 1
        val count = width * width
        repeat(if (initial) count else 4) {
            if (cursor >= count) cursor = 0
            val x = center.x - radius + cursor % width
            val z = center.z - radius + cursor / width
            cursor++
            level.chunkSource.getChunk(x, z, ChunkStatus.FULL, false)?.let(::scan)
        }
    }

    fun nearest(origin: Vec3): StrongholdPortal? {
        if (dirty) {
            val remaining = blocks.keys.toMutableSet()
            groups = buildList {
                while (remaining.isNotEmpty()) {
                    val positions = mutableListOf(remaining.first())
                    remaining.remove(positions.first())
                    var index = 0
                    while (index < positions.size) {
                        val pos = positions[index++]
                        for (dx in -1..1) for (dz in -1..1) {
                            val next = pos.offset(dx, 0, dz)
                            if (remaining.remove(next)) positions.add(next)
                        }
                    }
                    add(StrongholdPortal(positions.associateWith(blocks::getValue)))
                }
            }
            dirty = false
        }
        if (groups.size <= 1) return groups.firstOrNull()
        return groups.minWithOrNull(compareByDescending<StrongholdPortal> { it.complete }.thenBy { it.center.distanceToSqr(origin) })
    }
}
