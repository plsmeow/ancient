package meow.ancient.client.navigation

import baritone.api.pathing.goals.Goal as JavaGoal
import baritone.pathing.calc.PathNode as JavaPathNode
import baritone.pathing.calc.openset.BinaryHeapOpenSet as JavaHeap
import baritone.behavior.look.ForkableRandom as JavaRandom
import baritone.command.argument.CommandArguments as JavaArguments
import baritone.process.elytra.pathfinder.Chunk as JavaChunk
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.pathing.calc.PathNode
import meow.ancient.client.navigation.baritone.pathing.calc.openset.BinaryHeapOpenSet
import meow.ancient.client.navigation.baritone.behavior.look.ForkableRandom
import meow.ancient.client.navigation.baritone.command.argument.CommandArguments
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Chunk
import meow.ancient.client.navigation.baritone.api.event.events.BlockChangeEvent
import meow.ancient.client.navigation.baritone.api.utils.Pair
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import meow.ancient.client.navigation.baritone.cache.CachedRegion
import meow.ancient.client.navigation.baritone.process.elytra.BlockStateOctreeInterface
import meow.ancient.client.navigation.baritone.process.elytra.NetherPathfinderContext
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.BaritoneRegion
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.NetherPathfinder
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Raytracer
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Size
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderSet
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.core.registries.Registries
import net.minecraft.server.Bootstrap
import net.minecraft.util.valueproviders.ConstantInt
import net.minecraft.world.attribute.EnvironmentAttributeMap
import net.minecraft.world.level.CardinalLighting
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.dimension.DimensionType
import org.junit.BeforeClass
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.BitSet
import java.util.Optional
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class BaritoneDifferentialTest {
    @Test
    fun forkedRandomPreservesBitsAndIndependentState() {
        for (seed in longArrayOf(0, 1, -1, Long.MIN_VALUE, Long.MAX_VALUE, 32416190071L)) {
            val original = JavaRandom(seed)
            val port = ForkableRandom(seed)
            repeat(257) {
                assertEquals(original.next(), port.next())
                assertEquals(java.lang.Double.doubleToRawLongBits(original.nextDouble()),
                    java.lang.Double.doubleToRawLongBits(port.nextDouble()))
            }
            val originalFork = original.fork()
            val portFork = port.fork()
            repeat(257) { assertEquals(originalFork.next(), portFork.next()) }
            repeat(257) { assertEquals(original.next(), port.next()) }
        }
    }

    @Test
    fun heapPreservesTiesDecreaseKeyGrowthAndEmptyFailure() {
        val zeroJava = object : JavaGoal {
            override fun isInGoal(x: Int, y: Int, z: Int) = false
            override fun heuristic(x: Int, y: Int, z: Int) = 0.0
        }
        val zeroPort = object : Goal {
            override fun isInGoal(x: Int, y: Int, z: Int) = false
            override fun heuristic(x: Int, y: Int, z: Int) = 0.0
        }
        for (size in intArrayOf(1, 2, 3, 17, 1023, 1024, 1025, 4097)) {
            val original = JavaHeap(2)
            val port = BinaryHeapOpenSet(2)
            val random = Random(0xBA8170EL)
            val javaNodes = Array(size) { JavaPathNode(it, 0, 0, zeroJava) }
            val portNodes = Array(size) { PathNode(it, 0, 0, zeroPort) }
            repeat(size) { i ->
                val cost = random.nextInt(16).toDouble()
                javaNodes[i].combinedCost = cost
                portNodes[i].combinedCost = cost
                original.insert(javaNodes[i])
                port.insert(portNodes[i])
            }
            repeat(size / 3) { i ->
                val cost = javaNodes[i].combinedCost / 2.0
                javaNodes[i].combinedCost = cost
                portNodes[i].combinedCost = cost
                original.update(javaNodes[i])
                port.update(portNodes[i])
            }
            while (!original.isEmpty()) {
                assertEquals(original.size(), port.size())
                val a = original.removeLowest()
                val b = port.removeLowest()
                assertEquals(a.x, b.x)
                assertEquals(a.combinedCost, b.combinedCost, 0.0)
                assertEquals(a.heapPosition, b.heapPosition)
            }
            assertTrue(port.isEmpty())
            assertThrows(IllegalStateException::class.java) { port.removeLowest() }
            assertThrows(IllegalStateException::class.java) { original.removeLowest() }
        }
    }

    @Test
    fun argumentsPreserveRawRestAndEmptyLastExactly() {
        val samples = listOf("", " ", "goto", "goto ", "goto  ~  -2  3", "set prefix ,", "a\tb\n", "a\u00a0b ", "a  b   c  ")
        for (sample in samples) for (preserve in booleanArrayOf(false, true)) {
            val original = JavaArguments.from(sample, preserve)
            val port = CommandArguments.from(sample, preserve)
            assertEquals(original.size, port.size)
            for (i in original.indices) {
                assertEquals(original[i].getIndex(), port[i].getIndex())
                assertEquals(original[i].getValue(), port[i].getValue())
                assertEquals(original[i].getRawRest(), port[i].getRawRest())
            }
        }
    }

    @Test
    fun chunksPreserveOctreeQueriesClearingAndPackedBytes() {
        val original = JavaChunk()
        val port = Chunk(384)
        val random = Random(91231057L)
        repeat(10000) {
            val x = random.nextInt(16)
            val y = random.nextInt(384)
            val z = random.nextInt(16)
            val solid = random.nextBoolean()
            original.setBlock(x, y, z, solid)
            port.setBlock(x, y, z, solid)
            assertEquals(original.isSolid(x, y, z), port.isSolid(x, y, z))
            assertEquals(original.isEmptyX2(x, y, z), port.isEmptyX2(x, y, z))
            assertEquals(original.isEmptyX4(x, y, z), port.isEmptyX4(x, y, z))
            assertEquals(original.isEmptyX8(x, y, z), port.isEmptyX8(x, y, z))
            assertEquals(original.isEmptyX16(y), port.isEmptyX16(y))
        }
        for (section in 0 until 24) {
            val solid = section % 2 == 0
            original.fillSection(section, solid)
            port.fillSection(section, solid)
        }
        fun bytes(chunk: Any): ByteArray {
            val method = chunk.javaClass.getDeclaredMethod("toBytes")
            method.isAccessible = true
            return method.invoke(chunk) as ByteArray
        }
        assertArrayEquals(bytes(original), bytes(port))
    }


    @Test
    fun elytraSolverPreservesLoadedWorldRouteAndCancellation() {
        val original = baritone.process.elytra.pathfinder.NetherPathfinder(1, null,
            baritone.process.elytra.pathfinder.NetherPathfinder.Dimension.OVERWORLD, 384)
        val port = meow.ancient.client.navigation.baritone.process.elytra.pathfinder.NetherPathfinder(1, null,
            meow.ancient.client.navigation.baritone.process.elytra.pathfinder.NetherPathfinder.Dimension.OVERWORLD, 384)
        try {
            val a = original.allocateAndInsertChunk(0, 0)
            val b = port.allocateAndInsertChunk(0, 0)
            for (y in 60 until 72) for (z in 0 until 12) {
                a.setBlock(8, y, z, true)
                b.setBlock(8, y, z, true)
            }
            for (refine in booleanArrayOf(false, true)) for (wide in booleanArrayOf(false, true)) {
                val javaPath = original.pathFind(2, 64, 2, 14, 64, 2, wide, refine, 1000, true, 10.0)
                val kotlinPath = port.pathFind(2, 64, 2, 14, 64, 2, wide, refine, 1000, true, 10.0)
                assertNotNull(javaPath)
                assertNotNull(kotlinPath)
                assertEquals(javaPath!!.finished, kotlinPath!!.finished)
                assertEquals(javaPath.blocks, kotlinPath.blocks)
            }
            original.cancel()
            port.cancel()
            assertNull(original.pathFind(2, 64, 2, 14, 64, 2, false, false, 1000, true, 10.0))
            assertNull(port.pathFind(2, 64, 2, 14, 64, 2, false, false, 1000, true, 10.0))
        } finally {
            original.close()
            port.close()
        }
    }

    @Test
    fun customHeightChunksRetainSectionLayoutAndAirOutsideBounds() {
        for (height in intArrayOf(1, 17, 128, 256, 384, 513)) {
            val chunk = Chunk(height)
            val legacy = JavaChunk()
            val points = intArrayOf(0, minOf(16, height - 1), height - 1).distinct()
            for (y in points) {
                chunk.setBlock(3, y, 5, true)
                if (y < 384) legacy.setBlock(3, y, 5, true)
                assertTrue(chunk.isSolid(3, y, 5))
                for (size in Size.entries) assertFalse(chunk.isEmpty(size, 3, y, 5))
                assertFalse(chunk.isSolid(4, y, 5))
            }
            val bytes = chunk.toBytes()
            if (height <= 384) {
                val method = JavaChunk::class.java.getDeclaredMethod("toBytes").apply { isAccessible = true }
                assertArrayEquals((method.invoke(legacy) as ByteArray).copyOf(bytes.size), bytes)
            }
            for (y in intArrayOf(-1, height, height + 15)) {
                chunk.setBlock(3, y, 5, true)
                assertFalse(chunk.isSolid(3, y, 5))
                assertNull(chunk.section(y))
                for (size in Size.entries) assertTrue(chunk.isEmpty(size, 3, y, 5))
            }
            chunk.fillSection(-1, true)
            chunk.fillSection(chunk.sectionCount, true)
            assertArrayEquals(bytes, chunk.toBytes())
            for (section in 0 until chunk.sectionCount) chunk.fillSection(section, true)
            val solid = Chunk.solid(height)
            assertArrayEquals(solid.toBytes(), chunk.toBytes())
            assertTrue(solid.isSolid(15, height - 1, 15))
            assertFalse(solid.isSolid(15, height, 15))
            assertTrue(Chunk.air(height).isEmptyX16(height - 1))
            val padded = Chunk(chunk.sectionCount * 16)
            for (y in 0 until height) for (z in 0 until 16) for (x in 0 until 16) padded.setBlock(x, y, z, true)
            assertArrayEquals(padded.toBytes(), solid.toBytes())
            chunk.fillSection(chunk.sectionCount - 1, false)
            assertTrue(chunk.isEmptyX16(height - 1))
        }
    }

    @Test
    fun heightBoundedSolverAndRaysReachAboveLegacyCap() {
        for (height in intArrayOf(1, 17, 128, 256, 384, 513)) {
            NetherPathfinder(1, null, NetherPathfinder.Dimension.OVERWORLD, height).use { context ->
                val y = height - 1
                val chunk = context.allocateAndInsertChunk(0, 0)
                val route = context.pathFind(2, y, 2, 14, y, 2, false, false, 1000, true, 8.0)
                assertNotNull(route)
                assertTrue(route!!.finished)
                assertTrue(route.blocks.all { it.y in 0 until height })
                chunk.setBlock(8, y, 2, true)
                val hit = Raytracer.raytrace(context, 2.5, y + 0.5, 2.5, 14.5, y + 0.5, 2.5, NetherPathfinder.CacheMiss.SOLID)
                assertNotNull(hit)
                assertEquals(8.0, hit!!.x, 0.0)
                assertNotNull(Raytracer.raytrace(context, 8.5, y + 0.5, 2.5, 8.5, y + 0.5, 2.5, NetherPathfinder.CacheMiss.SOLID))
                for (invalidY in intArrayOf(-1, height)) {
                    assertThrows(IllegalArgumentException::class.java) {
                        context.pathFind(2, invalidY, 2, 14, y, 2, false, false, 1000, true, 8.0)
                    }
                    assertThrows(IllegalArgumentException::class.java) {
                        context.pathFind(2, y, 2, 14, invalidY, 2, false, false, 1000, true, 8.0)
                    }
                    assertNull(Raytracer.raytrace(context, 8.5, invalidY + 0.5, 2.5, 8.5, invalidY + 0.5, 2.5, NetherPathfinder.CacheMiss.SOLID))
                    assertNull(Raytracer.raytrace(context, 2.5, invalidY + 0.5, 2.5, 14.5, invalidY + 0.5, 2.5, NetherPathfinder.CacheMiss.SOLID))
                }
            }
        }
    }

    @Test
    fun nonNetherCacheMissNeverPredictsNetherSeed() {
        for (dimension in arrayOf(NetherPathfinder.Dimension.OVERWORLD, NetherPathfinder.Dimension.END)) {
            NetherPathfinder(1, null, dimension, 513).use { context ->
                assertTrue(context.getOrGenChunk(7, -3).isEmptyX16(0))
                assertTrue(context.getOrGenChunk(7, -3).isEmptyX16(512))
                assertFalse(context.hasChunk(7, -3))
                val route = context.pathFind(2, 0, 2, 14, 0, 2, false, false, 1000, false, 8.0)
                assertNotNull(route)
                assertTrue(route!!.finished)
                assertEquals(0, context.chunkCount())
                assertTrue(context.getRealChunkOrDefault(7, -3, true).isSolid(0, 512, 0))
            }
        }
    }

    @Test
    fun negativeMinYUpdatesAndRepeatedRayBatchesStayInWorldCoordinates() {
        val dimension = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("ancient_test", "deep"))
        val context = NetherPathfinderContext(1, null, -128, 513, dimension)
        try {
            context.context.allocateAndInsertChunk(0, 0)
            val states = listOf(-129, -128, 384, 385).map { y -> Pair(BlockPos(8, y, 2), Blocks.STONE.defaultBlockState()) }
            context.queueBlockUpdateAsync(BlockChangeEvent(ChunkPos(0, 0), states)).get(2, TimeUnit.SECONDS)
            assertNotNull(context.pathFindAsync(BlockPos(2, 64, 2), BlockPos(14, 64, 2)).get(2, TimeUnit.SECONDS))
            context.acquireReadLock()
            try {
                val octree = BlockStateOctreeInterface(context)
                assertFalse(octree.get0(8, -129, 2))
                assertTrue(octree.get0(8, -128, 2))
                assertTrue(octree.get0(8, 384, 2))
                assertFalse(octree.get0(8, 385, 2))
                val src = doubleArrayOf(2.5, -127.5, 2.5, 2.5, 64.5, 2.5)
                val dst = doubleArrayOf(14.5, -127.5, 2.5, 14.5, 64.5, 2.5)
                val originalSrc = src.clone()
                val originalDst = dst.clone()
                repeat(2) {
                    assertFalse(context.raytrace(2, src, dst, NetherPathfinderContext.Visibility.ALL))
                    assertTrue(context.raytrace(2, src, dst, NetherPathfinderContext.Visibility.ANY))
                    assertFalse(context.raytrace(2, src, dst, NetherPathfinderContext.Visibility.NONE))
                    val hits = BooleanArray(2)
                    val positions = DoubleArray(6)
                    context.raytrace(2, src, dst, hits, positions)
                    assertArrayEquals(booleanArrayOf(true, false), hits)
                    assertEquals(-127.5, positions[1], 0.0)
                    assertArrayEquals(originalSrc, src, 0.0)
                    assertArrayEquals(originalDst, dst, 0.0)
                }
            } finally {
                context.releaseReadLock()
            }
            for (y in intArrayOf(-129, 385)) {
                assertThrows(java.util.concurrent.ExecutionException::class.java) {
                    context.pathFindAsync(BlockPos(2, y, 2), BlockPos(14, 64, 2)).get(2, TimeUnit.SECONDS)
                }
            }
        } finally {
            context.destroy()
        }
    }

    @Test
    fun regionsUseExpectedHeightRatherThanDirectoryNamesAndPreserveLegacyBytes() {
        for (height in intArrayOf(128, 256, 384, 513)) {
            val encoded = height == 513
            val raw = regionFixture(height, encoded)
            val found = HashMap<ChunkPos, Chunk>()
            assertTrue(BaritoneRegion.parse(ByteArrayInputStream(raw), -1, 2, height) { x, z, chunk -> found[ChunkPos(x, z)] = chunk })
            assertTrue(found[ChunkPos(-29, 69)]!!.isSolid(1, height - 1, 3))
            assertTrue(found[ChunkPos(-28, 71)]!!.isSolid(4, 0, 3))
            assertFalse(found[ChunkPos(-29, 69)]!!.isSolid(2, height - 1, 3))
            val directory = Files.createTempDirectory("ancient-height-cache")
            try {
                val file = BaritoneRegion.regionFile(directory.toString(), -1, 2)
                GZIPOutputStream(Files.newOutputStream(file)).use { it.write(raw) }
                assertTrue(BaritoneRegion.load(directory.toString(), -1, 2, height) { x, z, chunk ->
                    assertArrayEquals(found[ChunkPos(x, z)]!!.toBytes(), chunk.toBytes())
                })
            } finally {
                Files.deleteIfExists(BaritoneRegion.regionFile(directory.toString(), -1, 2))
                Files.delete(directory)
            }
        }
    }

    @Test
    fun mismatchedAndCorruptRegionsNeverPublishPartialChunks() {
        var published = false
        val sink = BaritoneRegion.ChunkSink { _, _, _ -> published = true }
        assertFalse(BaritoneRegion.parse(ByteArrayInputStream(regionFixture(513, true)), 0, 0, 514, sink))
        assertFalse(BaritoneRegion.parse(ByteArrayInputStream(regionFixture(256, false)), 0, 0, 513, sink))
        val corrupt = regionFixture(513, true).copyOf(8 + 1024 + 513 * 64 * 2 - 1)
        assertThrows(IOException::class.java) { BaritoneRegion.parse(ByteArrayInputStream(corrupt), 0, 0, 513, sink) }
        assertFalse(published)
    }
    @Test
    fun vanillaRegionsKeepLegacyHeaderAndPackedPrefix() {
        for ((height, minY, dimension) in listOf(Triple(128, 0, net.minecraft.world.level.Level.NETHER),
            Triple(256, 0, net.minecraft.world.level.Level.END), Triple(384, -64, net.minecraft.world.level.Level.OVERWORLD))) {
            val bits = BitSet(CachedChunk.size(height))
            bits.set(CachedChunk.getPositionIndex(1, height - 1, 3))
            val chunk = CachedChunk(3, 5, height, bits, Array(256) { Blocks.STONE.defaultBlockState() }, emptyMap(), System.currentTimeMillis())
            val region = CachedRegion(-1, 2, dimensionType(minY, height), dimension)
            region.updateCachedChunk(3, 5, chunk)
            val directory = Files.createTempDirectory("ancient-legacy-cache")
            try {
                region.save(directory.toString())
                val file = BaritoneRegion.regionFile(directory.toString(), -1, 2)
                GZIPInputStream(Files.newInputStream(file)).use { input ->
                    val actual = ByteArray(4 + 1024 + height * 64)
                    DataInputStream(input).readFully(actual)
                    val expected = ByteArrayOutputStream()
                    DataOutputStream(expected).use { out ->
                        out.writeInt(CachedRegion.CACHED_REGION_MAGIC)
                        for (x in 0 until 32) for (z in 0 until 32) {
                            val present = x == 3 && z == 5
                            out.writeByte(if (present) 1 else 0)
                            if (present) out.write(bits.toByteArray().copyOf(height * 64))
                        }
                    }
                    assertArrayEquals(expected.toByteArray(), actual)
                }
            } finally {
                Files.deleteIfExists(BaritoneRegion.regionFile(directory.toString(), -1, 2))
                Files.delete(directory)
            }
        }
    }

    @Test
    fun persistedRegionsRoundTripCustomHeightsAndNegativeWorldY() {
        for (height in intArrayOf(128, 256, 384, 512)) {
            val minY = -128
            val type = dimensionType(minY, height)
            val dimension = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("ancient_test", "cache"))
            val bits = BitSet(CachedChunk.size(height))
            bits.set(CachedChunk.getPositionIndex(3, height - 1, 5))
            bits.set(CachedChunk.getPositionIndex(3, height - 1, 5) + 1)
            bits.set(CachedChunk.getPositionIndex(1, 10, 1))
            bits.set(CachedChunk.getPositionIndex(1, 10, 1) + 1)
            bits.set(CachedChunk.getPositionIndex(1, 11, 1))
            bits.set(CachedChunk.getPositionIndex(1, 11, 1) + 1)
            val special = mapOf("minecraft:chest" to listOf(BlockPos(1, minY + 10, 1)))
            val overview = Array(256) { Blocks.STONE.defaultBlockState() }
            val chunk = CachedChunk(3, 5, height, bits, overview, special, System.currentTimeMillis())
            assertEquals(Blocks.CHEST, chunk.getBlock(1, 10, 1, type, dimension).block)
            val directory = Files.createTempDirectory("ancient-region-roundtrip")
            try {
                val region = CachedRegion(0, 0, type, dimension)
                region.updateCachedChunk(3, 5, chunk)
                region.save(directory.toString())
                val file = BaritoneRegion.regionFile(directory.toString(), 0, 0)
                GZIPInputStream(Files.newInputStream(file)).use { gzip ->
                    val input = DataInputStream(gzip)
                    assertEquals(CachedRegion.CACHED_REGION_MAGIC + 1, input.readInt())
                    assertEquals(height, input.readInt())
                }
                val restored = CachedRegion(0, 0, type, dimension)
                restored.load(directory.toString())
                assertEquals(Blocks.STONE, restored.getBlock(51, minY + height - 1, 85)!!.block)
                assertEquals(Blocks.CHEST, restored.getBlock(49, minY + 10, 81)!!.block)
                assertNull(restored.getBlock(51, minY - 1, 85))
                assertNull(restored.getBlock(51, minY + height, 85))
                val nativeChunks = HashMap<ChunkPos, Chunk>()
                assertTrue(BaritoneRegion.load(directory.toString(), 0, 0, height) { x, z, value -> nativeChunks[ChunkPos(x, z)] = value })
                assertTrue(nativeChunks[ChunkPos(3, 5)]!!.isSolid(3, height - 1, 5))
                if (height == 512) {
                    val mismatch = CachedRegion(0, 0, dimensionType(minY, 528), dimension)
                    mismatch.load(directory.toString())
                    assertFalse(mismatch.isCached(51, 85))
                }
            } finally {
                Files.deleteIfExists(BaritoneRegion.regionFile(directory.toString(), 0, 0))
                Files.delete(directory)
            }
        }
    }

    private fun regionFixture(height: Int, encoded: Boolean): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(CachedRegion.CACHED_REGION_MAGIC + if (encoded) 1 else 0)
            if (encoded) out.writeInt(height)
            for (x in 0 until 32) for (z in 0 until 32) {
                val first = x == 3 && z == 5
                val second = x == 4 && z == 7
                out.writeByte(if (first || second) 1 else 0)
                if (first || second) {
                    val bits = BitSet(CachedChunk.size(height))
                    bits.set(CachedChunk.getPositionIndex(if (first) 1 else 4, if (first) height - 1 else 0, 3))
                    out.write(bits.toByteArray().copyOf(height * 64))
                }
            }
        }
        return bytes.toByteArray()
    }

    private fun dimensionType(minY: Int, height: Int): DimensionType = DimensionType(
        false, true, false, false, 1.0, minY, height, height, HolderSet.empty(), 0f,
        DimensionType.MonsterSettings(ConstantInt.ZERO, 0), DimensionType.Skybox.OVERWORLD,
        CardinalLighting.Type.DEFAULT, EnvironmentAttributeMap.EMPTY, HolderSet.empty(), Optional.empty(),
    )

    @Test
    fun numericAndVarIntConversionsPreserveOverflowAndTruncation() {
        val values = doubleArrayOf(-1073741824.0, -12345.75, -1.0, -0.1, -0.0, 0.0,
            0.1, 1.0, 12345.75, 1073741823.75, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)
        for (value in values) {
            assertEquals(baritone.utils.BaritoneMath.fastFloor(value),
                meow.ancient.client.navigation.baritone.utils.BaritoneMath.fastFloor(value))
            assertEquals(baritone.utils.BaritoneMath.fastCeil(value),
                meow.ancient.client.navigation.baritone.utils.BaritoneMath.fastCeil(value))
        }
        for (value in intArrayOf(Int.MIN_VALUE, -1, 0, 1, 127, 128, 16383, 16384, Int.MAX_VALUE)) {
            val a = baritone.utils.type.VarInt(value)
            val b = meow.ancient.client.navigation.baritone.utils.type.VarInt(value)
            assertArrayEquals(a.serialize(), b.serialize())
            assertEquals(a.getSize(), b.getSize())
            assertEquals(baritone.utils.type.VarInt.read(a.serialize()).getValue(),
                meow.ancient.client.navigation.baritone.utils.type.VarInt.read(b.serialize()).getValue())
        }
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun initializeRegistries() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}