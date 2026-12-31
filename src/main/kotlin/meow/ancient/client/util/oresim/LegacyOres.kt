package meow.ancient.client.util.oresim

import net.minecraft.util.RandomSource
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource
import net.minecraft.world.level.levelgen.synth.SimplexNoise
import kotlin.math.PI
import kotlin.math.sin

private class Deposit(
    val ore: Ore,
    val count: Int,
    val size: Int,
    val range: Int,
    val bottom: Int = 0,
    val triangular: Boolean = false
) {
    fun height(random: RandomSource): Int =
        bottom + random.nextInt(range) + if (triangular) random.nextInt(range) else 0
}

private val overworldDeposits = arrayOf(
    Deposit(Ore.COAL, 20, 17, 128),
    Deposit(Ore.IRON, 20, 9, 64),
    Deposit(Ore.GOLD, 2, 9, 32),
    Deposit(Ore.REDSTONE, 8, 8, 16),
    Deposit(Ore.DIAMOND, 1, 8, 16),
    Deposit(Ore.LAPIS, 1, 7, 16, triangular = true)
)
private val badlandsGold = Deposit(Ore.GOLD, 20, 9, 48, 32)
private val quartz = Deposit(Ore.QUARTZ, 16, 14, 108, 10)
private val netherDeposits = arrayOf(
    Deposit(Ore.NETHER_GOLD, 10, 10, 108, 10),
    quartz,
    Deposit(Ore.ANCIENT_DEBRIS, 1, 3, 8, 8, triangular = true),
    Deposit(Ore.ANCIENT_DEBRIS, 1, 2, 112, 8)
)

internal fun OreChunk.generate116() {
    val random = SingleThreadedRandomSource(seed)
    val originX = x * 16
    val originZ = z * 16
    val populationSeed = (originX * (random.nextLong() or 1L) + originZ * (random.nextLong() or 1L)) xor seed
    val stepSeed = populationSeed + if (nether) 70000L else 60000L
    val region = biome(originX + 8, 8, originZ + 8)

    fun place(index: Int, deposit: Deposit, count: Int = deposit.count) {
        if (deposit.ore !in selected) return
        random.setSeed(stepSeed + index)
        repeat(count) {
            val px = originX + random.nextInt(16)
            val pz = originZ + random.nextInt(16)
            val py = deposit.height(random)
            if (deposit.ore == Ore.ANCIENT_DEBRIS) {
                scatter(random, deposit.ore, px, py, pz, deposit.size)
            } else {
                vein(random, deposit.ore, px, py, pz, deposit.size)
            }
        }
    }

    if (nether) {
        val first = when (region) {
            OreBiome.CRIMSON -> 10
            OreBiome.WARPED -> 11
            else -> 13
        }
        netherDeposits.forEachIndexed { index, deposit ->
            val doubleCount = region == OreBiome.BASALT && deposit.ore != Ore.ANCIENT_DEBRIS
            place(first + index, deposit, if (doubleCount) deposit.count * 2 else deposit.count)
        }
        return
    }

    overworldDeposits.forEachIndexed { index, deposit -> place(5 + index, deposit) }
    if (region == OreBiome.BADLANDS) place(11, badlandsGold)
    if (region == OreBiome.MOUNTAINS && Ore.EMERALD in selected) {
        random.setSeed(stepSeed + 14)
        repeat(3 + random.nextInt(6)) {
            val px = originX + random.nextInt(16)
            val pz = originZ + random.nextInt(16)
            add(Ore.EMERALD, px, 4 + random.nextInt(28), pz)
        }
    }
}

private val plainsNoise = SimplexNoise(SingleThreadedRandomSource(2345L), true)
private const val PLANT_ATTEMPT = 3 + 64 * 6

internal fun OreChunk.generate112() {
    if (nether) {
        if (Ore.QUARTZ in selected) place112(netherRandom112(), quartz)
        return
    }
    val random = SingleThreadedRandomSource(seed)
    val saltX = random.nextLong() / 2 * 2 + 1
    val saltZ = random.nextLong() / 2 * 2 + 1
    random.setSeed((x * saltX + z * saltZ) xor seed)
    val region = biome(x * 16 + 16, 0, z * 16 + 16)
    random.lakes112(region)
    random.consumeCount(8 * 5)
    when (region) {
        OreBiome.PLAINS -> if (plainsNoise.get((x * 16 + 8) / 200.0, (z * 16 + 8) / 200.0) >= -0.8f) {
            random.consumeCount(7 * PLANT_ATTEMPT)
        }
        OreBiome.TAIGA, OreBiome.SAVANNA -> random.consumeCount(7 * PLANT_ATTEMPT)
        OreBiome.FOREST -> if (random.nextInt(5) == 4) {
            random.nextInt(3)
            random.consumeCount(5 * PLANT_ATTEMPT)
        }
        else -> Unit
    }
    repeat(10 + 8 + 3 * 10) { index ->
        random.nextInt(16)
        random.nextInt(if (index < 18) 256 else 80)
        random.nextInt(16)
        random.skipVein112(33)
    }
    for (deposit in overworldDeposits) place112(random, deposit)
    if (region == OreBiome.BADLANDS && Ore.GOLD in selected) place112(random, badlandsGold)
    if (region == OreBiome.MOUNTAINS && Ore.EMERALD in selected) emeralds112(random)
}

private fun RandomSource.lakes112(region: OreBiome) {
    if (region != OreBiome.DESERT && nextInt(4) == 0) {
        nextInt(16)
        val y = nextInt(256)
        nextInt(16)
        if (y > 4) consumeCount((nextInt(4) + 4) * 12)
    }
    if (nextInt(8) != 0) return
    nextInt(16)
    val y = nextInt(nextInt(248) + 8)
    nextInt(16)
    if (y <= 4 || (y >= 63 && nextInt(10) != 0)) return

    val lake = BooleanArray(16 * 16 * 8)
    repeat(4 + nextInt(4)) {
        val width = nextDouble() * 6 + 3
        val height = nextDouble() * 4 + 2
        val depth = nextDouble() * 6 + 3
        val cx = nextDouble() * (14 - width) + 1 + width / 2
        val cy = nextDouble() * (4 - height) + 2 + height / 2
        val cz = nextDouble() * (14 - depth) + 1 + depth / 2
        for (lx in 1..14) for (lz in 1..14) {
            val dx = (lx - cx) / (width / 2)
            val dz = (lz - cz) / (depth / 2)
            if (dx * dx + dz * dz >= 1) continue
            for (ly in 3..6) {
                val dy = (ly - cy) / (height / 2)
                if (dx * dx + dy * dy + dz * dz < 1) lake[lx * 128 + lz * 8 + ly] = true
            }
        }
    }
    for (lx in 0..15) for (lz in 0..15) for (ly in 4..7) {
        val i = lx * 128 + lz * 8 + ly
        if (lake[i]) continue
        if (lx > 0 && lake[i - 128] || lx < 15 && lake[i + 128] ||
            lz > 0 && lake[i - 8] || lz < 15 && lake[i + 8] ||
            lake[i - 1] || ly < 7 && lake[i + 1]
        ) nextInt(2)
    }
}

private fun OreChunk.netherRandom112(): RandomSource {
    val random = SingleThreadedRandomSource((x + 1) * 341873128712L + (z + 1) * 132897987541L)
    repeat(16 * 16) {
        random.consumeCount(6)
        for (y in 127 downTo 0) {
            if (y < 127 - random.nextInt(5)) random.nextInt(5)
        }
    }
    fun lavaOrFire() {
        random.nextInt(16)
        random.nextInt(120)
        random.nextInt(16)
    }
    repeat(8) { lavaOrFire() }
    var fires = 0
    while (fires < random.nextInt(random.nextInt(10) + 1) + 1) {
        lavaOrFire()
        random.consumeCount(64 * 6)
        fires++
    }
    var glowstone = 0
    while (glowstone < random.nextInt(random.nextInt(10) + 1)) {
        lavaOrFire()
        glowstone++
    }
    random.consumeCount(10 * 3)
    repeat(2) { if (random.nextBoolean()) random.consumeCount(PLANT_ATTEMPT) }
    return random
}

private fun OreChunk.emeralds112(random: RandomSource) {
    random.consumeCount(5 * 2)
    if (random.nextFloat() < 0.1f) {
        random.consumeCount(2)
        when {
            random.nextInt(3) > 0 -> random.consumeCount(5)
            random.nextInt(10) == 0 -> random.nextLong()
            else -> random.consumeCount(1 + 4 * 4)
        }
    }
    random.consumeCount(2 * (PLANT_ATTEMPT + 1) + 3 + 128 * 6)
    if (random.nextInt(4) == 0) random.consumeCount(PLANT_ATTEMPT)
    if (random.nextInt(8) == 0) random.consumeCount(PLANT_ATTEMPT)
    random.consumeCount(10 * (3 + 20 * 4))
    if (random.nextInt(32) == 0) random.consumeCount(PLANT_ATTEMPT)
    random.consumeCount(50 * 4 + 20 * 5)
    repeat(3 + random.nextInt(6)) {
        add(Ore.EMERALD, x * 16 + random.nextInt(16), 4 + random.nextInt(28), z * 16 + random.nextInt(16))
    }
}

private fun RandomSource.skipVein112(size: Int) {
    nextFloat()
    nextInt(3)
    nextInt(3)
    consumeCount(2 * size)
}

private fun OreChunk.place112(random: RandomSource, deposit: Deposit) {
    val enabled = deposit.ore in selected
    repeat(deposit.count) {
        val px = x * 16 + random.nextInt(16) + 8
        val py = deposit.height(random)
        val pz = z * 16 + random.nextInt(16) + 8
        if (enabled) vein112(random, deposit.ore, px, py, pz, deposit.size)
        else random.skipVein112(deposit.size)
    }
}

private fun sin112(angle: Float, phase: Int = 0): Float =
    sin((angle * 10430.378f + phase).toInt() * (2 * PI / 65536)).toFloat()

private fun OreChunk.vein112(random: RandomSource, ore: Ore, x: Int, y: Int, z: Int, size: Int) {
    val angle = random.nextFloat() * PI.toFloat()
    val dx = sin112(angle) * size / 8f
    val dz = sin112(angle, 16384) * size / 8f
    val startX = (x + dx).toDouble()
    val endX = (x - dx).toDouble()
    val startZ = (z + dz).toDouble()
    val endZ = (z - dz).toDouble()
    val startY = (y + random.nextInt(3) - 2).toDouble()
    val endY = (y + random.nextInt(3) - 2).toDouble()
    repeat(size) { index ->
        val t = index.toFloat() / size
        val cx = startX + (endX - startX) * t
        val cy = startY + (endY - startY) * t
        val cz = startZ + (endZ - startZ) * t
        val scale = random.nextDouble() * size / 16.0
        val radius = ((sin112(PI.toFloat() * t) + 1f) * scale + 1) / 2
        sphere(ore, cx, cy, cz, radius)
    }
}
