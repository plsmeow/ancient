package meow.ancient.client.util.oresim

import net.minecraft.world.level.levelgen.WorldgenRandom
import net.minecraft.world.level.levelgen.XoroshiroRandomSource

internal fun OreChunk.generateModern() {
    val random = WorldgenRandom(XoroshiroRandomSource(seed))
    val originX = x * 16
    val originZ = z * 16
    val decoration = random.setDecorationSeed(seed, originX, originZ)
    val step = if (nether) 7 else 6
    val iceCaves = profile == OreProfile.ICE_CAVES

    fun place(
        index: Int, ore: Ore, count: Int, size: Int, min: Int, max: Int,
        triangular: Boolean = false, discard: Float = 0f, region: OreBiome? = null,
        rarity: Int = 1, variableCount: Boolean = false
    ) {
        if (ore !in selected) return
        random.setFeatureSeed(decoration, index, step)
        if (rarity > 1 && random.nextFloat() >= 1f / rarity) return
        val attempts = if (variableCount) random.nextInt(count + 1) else count
        repeat(attempts) {
            val px = originX + random.nextInt(16)
            val pz = originZ + random.nextInt(16)
            val span = max - min
            val py = min + if (triangular) {
                random.nextInt(span - span / 2 + 1) + random.nextInt(span / 2 + 1)
            } else random.nextInt(span + 1)

            if (region != null || iceCaves || ore == Ore.COPPER || nether) {
                val local = biome(px, py, pz)
                if (region != null && local != region) return@repeat
                if (region == null && (iceCaves && local == OreBiome.ICE_CAVES ||
                        ore == Ore.COPPER && local == OreBiome.DRIPSTONE ||
                        nether && ore != Ore.ANCIENT_DEBRIS && local == OreBiome.BASALT)) return@repeat
            }
            if (region == OreBiome.ICE_CAVES) {
                random.nextFloat()
                random.nextInt(3)
                random.nextInt(3)
                if (!reachesGround(px, py, pz, 20)) return@repeat
                repeat(20) { random.nextDouble() }
            }
            if (ore == Ore.ANCIENT_DEBRIS) scatter(random, ore, px, py, pz, size)
            else vein(random, ore, px, py, pz, size, discard)
        }
    }

    if (nether) {
        place(13, Ore.NETHER_GOLD, 20, 10, 10, 117, region = OreBiome.BASALT)
        place(14, Ore.QUARTZ, 32, 14, 10, 117, region = OreBiome.BASALT)
        place(19, Ore.NETHER_GOLD, 10, 10, 10, 117)
        place(20, Ore.QUARTZ, 16, 14, 10, 117)
        place(21, Ore.ANCIENT_DEBRIS, 1, 3, 8, 24, triangular = true)
        place(22, Ore.ANCIENT_DEBRIS, 1, 2, 8, 119)
        return
    }

    fun common(first: Int, region: OreBiome?) {
        var index = first
        place(index++, Ore.COAL, 30, 17, 136, 319, region = region)
        place(index++, Ore.COAL, 20, 17, 0, 192, true, 0.5f, region)
        place(index++, Ore.IRON, 90, 9, 80, 384, true, region = region)
        place(index++, Ore.IRON, 10, 9, -24, 56, true, region = region)
        place(index++, Ore.IRON, 10, 4, -64, 72, region = region)
        place(index++, Ore.GOLD, 4, 9, -64, 32, true, 0.5f, region)
        place(index++, Ore.GOLD, 1, 9, -64, -48, discard = 0.5f, region = region, variableCount = true)
        place(index++, Ore.REDSTONE, 4, 8, -64, 15, region = region)
        place(index++, Ore.REDSTONE, 8, 8, -96, -32, true, region = region)
        place(index++, Ore.DIAMOND, 7, 4, -144, 16, true, 0.5f, region)
        if (profile >= OreProfile.MEDIUM_DIAMONDS) {
            place(index++, Ore.DIAMOND, 2, 8, -64, -4, discard = 0.5f, region = region)
        }
        place(index++, Ore.DIAMOND, 1, 12, -144, 16, true, 0.7f, region, rarity = 9)
        place(index++, Ore.DIAMOND, 4, 8, -144, 16, true, 1f, region)
        place(index++, Ore.LAPIS, 2, 7, -32, 32, true, region = region)
        place(index++, Ore.LAPIS, 4, 7, -64, 64, discard = 1f, region = region)
        if (region == null) place(index++, Ore.COPPER, 16, 20, -16, 112, true, region = OreBiome.DRIPSTONE)
        place(index, Ore.COPPER, 16, 10, -16, 112, true, region = region)
        if (region == null) {
            place(index + 3, Ore.GOLD, 50, 9, 32, 256, region = OreBiome.BADLANDS)
            val emeraldIndex = index + if (profile == OreProfile.CAVES) 7 else 8
            place(emeraldIndex, Ore.EMERALD, 100, 3, -16, 480, true, region = OreBiome.MOUNTAINS)
        }
    }

    if (iceCaves) common(9, OreBiome.ICE_CAVES)
    common(if (iceCaves) 30 else 9, null)
}
