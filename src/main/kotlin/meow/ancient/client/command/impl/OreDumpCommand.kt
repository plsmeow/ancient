package meow.ancient.client.command.impl

import com.mojang.blaze3d.Blaze3D
import meow.ancient.client.command.Command
import meow.ancient.client.config.ClientStorage
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.client.multiplayer.ClientChunkCache
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.util.Util
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.PalettedContainerRO
import net.minecraft.world.level.chunk.status.ChunkStatus
import java.io.IOException
import java.nio.file.Files
import java.util.function.Predicate

object OreDumpCommand : Command(
    name = "oredump",
    description = "Save ores in loaded chunks to CSV and open the output folder",
    syntax = "oredump"
) {
    private data class SectionSnapshot(val x: Int, val y: Int, val z: Int, val states: PalettedContainerRO<BlockState>)

    private val oreNames by lazy {
        BuiltInRegistries.BLOCK.mapNotNull { block ->
            val id = BuiltInRegistries.BLOCK.getKey(block)
            val name = when {
                id.path == "ancient_debris" -> id.path
                id.path == "nether_quartz_ore" && id.namespace == "minecraft" -> "quartz"
                id.path.endsWith("_ore") -> id.path.removePrefix("deepslate_").removeSuffix("_ore")
                else -> return@mapNotNull null
            }
            block to if (id.namespace == "minecraft") name else "${id.namespace}:$name"
        }.toMap()
    }
    private val isOre = Predicate<BlockState> { it.block in oreNames }

    override fun execute(args: Array<String>) {
        if (args.isNotEmpty()) return sendUsage()
        mc.execute {
            val level = mc.level ?: return@execute ChatUtil.error("Join a world before exporting ores.")
            val sections = snapshot(level.chunkSource)
            Util.ioPool().execute { export(sections) }
        }
    }

    private fun snapshot(cache: ClientChunkCache): List<SectionSnapshot> = buildList {
        val chunks = cache.storage.chunks
        for (index in 0 until chunks.length()) {
            val chunk = chunks.get(index) ?: continue
            val pos = chunk.pos
            if (cache.getChunk(pos.x, pos.z, ChunkStatus.FULL, false) !== chunk) continue
            for ((sectionIndex, section) in chunk.sections.withIndex()) {
                if (section.maybeHas(isOre)) {
                    add(SectionSnapshot(pos.minBlockX, chunk.minY + sectionIndex * 16, pos.minBlockZ, section.states.copy()))
                }
            }
        }
    }

    private fun export(sections: List<SectionSnapshot>) {
        try {
            val directory = Files.createDirectories(ClientStorage.root.toPath().resolve("oredumps"))
            val file = Files.createTempFile(directory, "ores-", ".csv")
            var count = 0L
            try {
                Files.newBufferedWriter(file).use { writer ->
                    writer.write("x,y,z,ore")
                    writer.newLine()
                    for (section in sections) {
                        for (y in 0..15) for (z in 0..15) for (x in 0..15) {
                            val ore = oreNames[section.states.get(x, y, z).block] ?: continue
                            writer.write("${section.x + x},${section.y + y},${section.z + z},$ore")
                            writer.newLine()
                            count++
                        }
                    }
                }
            } catch (e: IOException) {
                runCatching { Files.deleteIfExists(file) }.exceptionOrNull()?.let(e::addSuppressed)
                throw e
            }
            Blaze3D.openPath(directory)
            mc.execute { ChatUtil.success("Saved $count ores to $file") }
        } catch (e: IOException) {
            mc.execute { ChatUtil.error("Could not export ores: ${e.message}") }
        }
    }
}
