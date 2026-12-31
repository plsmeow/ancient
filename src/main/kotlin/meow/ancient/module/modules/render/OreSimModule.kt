package meow.ancient.module.modules.render

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.client.i18n.tr
import meow.ancient.client.util.oresim.Ore
import meow.ancient.client.util.oresim.OreBiome
import meow.ancient.client.util.oresim.OreChunk
import meow.ancient.client.util.oresim.OreProfile
import meow.ancient.module.Module
import meow.ancient.module.setting.PickerCatalog
import meow.ancient.module.setting.PickerEntry
import meow.ancient.module.setting.PickerPreview
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.biome.Biomes
import net.minecraft.world.level.chunk.ChunkAccess
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.level.dimension.BuiltinDimensionTypes
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.WorldOptions
import java.util.EnumSet
import kotlin.math.abs

object OreSimModule : Module(name = "OreSim", category = RENDER) {
    private val seed = text("Seed", "")
    private val version = mode("Version", "26.4.1", OreProfile.entries.flatMap { it.versions.asList() }.reversed())
    private val ores = picker("Ores", setOf(Ore.DIAMOND.name, Ore.EMERALD.name, Ore.ANCIENT_DEBRIS.name),
        PickerCatalog("Ores") {
            Ore.entries.map { PickerEntry(it.name, tr(it.label), it, PickerPreview.Color(it.rgb or 0xFF000000.toInt())) }
        })
    private val range = number("Range", 48.0, 16.0, 80.0, 4.0, 0)
    private val filled = boolean("Filled", true)

    private class Prediction(val source: ChunkAccess, val deposits: Map<Ore, LongArray>)

    private val chunks = Long2ObjectOpenHashMap<Prediction>()
    private val outlines = Ore.entries.associateWith { GizmoStyle.stroke(it.rgb or 0xFF000000.toInt(), 1.5f) }
    private val solids = Ore.entries.associateWith { GizmoStyle.strokeAndFill(it.rgb or 0xFF000000.toInt(), 1.5f, it.rgb or 0x40000000) }
    private var world: ClientLevel? = null
    private var worldSeed = WorldOptions.parseSeed(seed.value)
    private var profile = OreProfile.ICE_CAVES
    private var selected = selection()

    private fun selection() = Ore.entries.filterTo(EnumSet.noneOf(Ore::class.java)) { it.name in ores.value }

    init {
        seed.addListener {
            worldSeed = WorldOptions.parseSeed(it)
            chunks.clear()
        }
        version.addListener { value ->
            profile = OreProfile.entries.first { value in it.versions }
            chunks.clear()
        }
        ores.addListener {
            selected = selection()
            chunks.clear()
        }
        ClientTickEvents.END_CLIENT_TICK.register { if (isEnabled()) update() }
        LevelRenderEvents.BEFORE_GIZMOS.register { if (isEnabled()) render() }
    }

    override fun onDisable() {
        chunks.clear()
        world = null
    }

    private fun update() {
        val level = mc.level
        if (world !== level) {
            chunks.clear()
            world = level
        }
        if (level == null || worldSeed.isEmpty || selected.isEmpty()) return
        val dimensionType = level.dimensionType()
        val nether = when (level.dimensionTypeRegistration().unwrapKey().orElse(null)) {
            BuiltinDimensionTypes.OVERWORLD, BuiltinDimensionTypes.OVERWORLD_CAVES -> false
            BuiltinDimensionTypes.NETHER -> true
            BuiltinDimensionTypes.END -> return
            else -> when {
                dimensionType.skybox() == DimensionType.Skybox.OVERWORLD -> false
                dimensionType.skybox() == DimensionType.Skybox.NONE && dimensionType.hasCeiling() && !dimensionType.hasSkyLight() -> true
                else -> return
            }
        }
        val player = mc.player ?: return
        val centerX = player.blockX shr 4
        val centerZ = player.blockZ shr 4
        val radius = (range.getInt() + 15) / 16 + 1
        val iterator = chunks.long2ObjectEntrySet().fastIterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val x = ChunkPos.getX(entry.longKey)
            val z = ChunkPos.getZ(entry.longKey)
            if (abs(x - centerX) > radius || abs(z - centerZ) > radius ||
                level.getChunk(x, z, ChunkStatus.FULL, false) !== entry.value.source) iterator.remove()
        }

        val start = System.nanoTime()
        for (r in 0..radius) for (dx in -r..r) for (dz in -r..r) {
            if (maxOf(abs(dx), abs(dz)) != r) continue
            val x = centerX + dx
            val z = centerZ + dz
            val key = ChunkPos.pack(x, z)
            if (chunks.containsKey(key)) continue
            val source = level.getChunk(x, z, ChunkStatus.FULL, false) ?: continue
            val simulation = OreChunk(worldSeed.asLong, x, z, nether, selected, profile, level::oreBiome) { px, pz ->
                val column = if (px shr 4 == x && pz shr 4 == z) source
                    else level.getChunk(px shr 4, pz shr 4, ChunkStatus.FULL, false)
                val type = Heightmap.Types.MOTION_BLOCKING_NO_LEAVES
                if (column != null && column.hasPrimedHeightmap(type)) column.getHeight(type, px, pz) else 319
            }
            chunks.put(key, Prediction(source, simulation.generate()))
            if (System.nanoTime() - start >= 2_000_000L) return
        }
    }

    private fun render() {
        if (world !== mc.level || chunks.isEmpty()) return
        val player = mc.player ?: return
        val distanceSq = range.value * range.value
        val styles = if (filled.value) solids else outlines
        for (chunk in chunks.values) {
            for ((ore, positions) in chunk.deposits) {
                val style = styles.getValue(ore)
                for (packed in positions) {
                    val dx = BlockPos.getX(packed) + 0.5 - player.x
                    val dy = BlockPos.getY(packed) + 0.5 - player.y
                    val dz = BlockPos.getZ(packed) + 0.5 - player.z
                    if (dx * dx + dy * dy + dz * dz <= distanceSq) {
                        Gizmos.cuboid(BlockPos.of(packed), style).setAlwaysOnTop()
                    }
                }
            }
        }
    }
}

private fun ClientLevel.oreBiome(x: Int, y: Int, z: Int): OreBiome = when (getBiome(x, y, z).unwrapKey().orElse(null)) {
    Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS -> OreBiome.BADLANDS
    Biomes.WINDSWEPT_HILLS, Biomes.WINDSWEPT_FOREST, Biomes.WINDSWEPT_GRAVELLY_HILLS,
    Biomes.MEADOW, Biomes.GROVE, Biomes.CHERRY_GROVE, Biomes.SNOWY_SLOPES,
    Biomes.JAGGED_PEAKS, Biomes.FROZEN_PEAKS, Biomes.STONY_PEAKS -> OreBiome.MOUNTAINS
    Biomes.DRIPSTONE_CAVES -> OreBiome.DRIPSTONE
    Biomes.ICE_CAVES -> OreBiome.ICE_CAVES
    Biomes.BASALT_DELTAS -> OreBiome.BASALT
    Biomes.CRIMSON_FOREST -> OreBiome.CRIMSON
    Biomes.WARPED_FOREST -> OreBiome.WARPED
    Biomes.DESERT -> OreBiome.DESERT
    Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS -> OreBiome.PLAINS
    Biomes.FOREST, Biomes.BIRCH_FOREST, Biomes.FLOWER_FOREST -> OreBiome.FOREST
    Biomes.TAIGA, Biomes.SNOWY_TAIGA -> OreBiome.TAIGA
    Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU -> OreBiome.SAVANNA
    else -> OreBiome.NORMAL
}
