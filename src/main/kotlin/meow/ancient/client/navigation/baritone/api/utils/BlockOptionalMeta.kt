/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.api.utils

import com.google.common.collect.ImmutableMap
import com.google.common.collect.ImmutableSet
import meow.ancient.client.navigation.baritone.api.utils.accessor.IItemStack
import meow.ancient.client.navigation.baritone.api.utils.accessor.ILootTable
import net.minecraft.client.Minecraft
import net.minecraft.core.Holder
import net.minecraft.core.LayeredRegistryAccess
import net.minecraft.core.Registry
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.Registries
import net.minecraft.resources.RegistryDataLoader
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.RegistryLayer
import net.minecraft.server.ReloadableServerRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.VanillaPackResources
import net.minecraft.server.packs.repository.ServerPacksSource
import net.minecraft.server.packs.resources.CloseableResourceManager
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.world.flag.FeatureFlagSet
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.CustomSpawner
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import net.minecraft.world.level.dimension.LevelStem
import net.minecraft.world.level.storage.LevelStorageSource
import net.minecraft.world.level.storage.ServerLevelData
import net.minecraft.world.level.storage.loot.LootContext
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.LootTable
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.Vec3
import sun.misc.Unsafe
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.HashMap
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool
import java.util.regex.Pattern
import java.util.stream.Collectors

class BlockOptionalMeta {
    private val block: Block
    private val propertiesDescription: String
    private val blockstates: Set<BlockState>
    private val stateHashes: ImmutableSet<Int>
    private val stackHashes: ImmutableSet<Int>

    constructor(block: Block) : this(block, false)
    constructor(block: Block, considerSilkTouch: Boolean?) {
        this.block = block
        this.propertiesDescription = "{}"
        this.blockstates = getStates(block, emptyMap())
        this.stateHashes = getStateHashes(blockstates)
        this.stackHashes = getStackHashes(blockstates, java.lang.Boolean.TRUE == considerSilkTouch)
    }
    internal constructor(selector: BlockOptionalMeta, considerSilkTouch: Boolean) {
        block = selector.block
        propertiesDescription = selector.propertiesDescription
        blockstates = selector.blockstates
        stateHashes = selector.stateHashes
        stackHashes = getStackHashes(blockstates, considerSilkTouch)
    }
    constructor(selector: String) {
        val matcher = PATTERN.matcher(selector)
        if (!matcher.find()) throw IllegalArgumentException("invalid block selector")
        block = BlockUtils.stringToBlockRequired(matcher.group("id"))
        val props = matcher.group("properties")
        val properties = if (props.isNullOrEmpty()) emptyMap() else parseProperties(block, props)
        propertiesDescription = if (props == null) "{}" else "{" + props.replace("=", ":") + "}"
        blockstates = getStates(block, properties)
        stateHashes = getStateHashes(blockstates)
        stackHashes = getStackHashes(blockstates, false)
    }

    fun getBlock(): Block = block
    fun matches(block: Block): Boolean = block === this.block
    fun matches(blockstate: BlockState): Boolean = blockstate.block === block && stateHashes.contains(blockstate.hashCode())
    fun matches(stack: ItemStack): Boolean {
        var hash = (stack as IItemStack).getBaritoneHash()
        hash -= stack.damageValue
        return stackHashes.contains(hash)
    }
    override fun toString(): String = String.format("BlockOptionalMeta{block=%s,properties=%s}", block, propertiesDescription)
    fun getAnyBlockState(): BlockState? = if (blockstates.isNotEmpty()) blockstates.iterator().next() else null
    fun getAllBlockStates(): Set<BlockState> = blockstates
    fun stackHashes(): Set<Int> = stackHashes

    class ServerLevelStub(
        server: MinecraftServer,
        executor: Executor,
        storage: LevelStorageSource.LevelStorageAccess,
        data: ServerLevelData,
        key: ResourceKey<Level>,
        stem: LevelStem,
        isDebug: Boolean,
        seed: Long,
        spawners: List<CustomSpawner>,
        tickTime: Boolean
    ) : ServerLevel(server, executor, storage, data, key, stem, isDebug, seed, spawners, tickTime) {
        override fun enabledFeatures(): FeatureFlagSet = client.level!!.enabledFeatures()
        override fun registryAccess(): RegistryAccess = registryAccessFuture.join()
        fun holder(): ReloadableServerRegistries.Holder = ReloadableServerRegistries.Holder(registryAccess().freeze())

        companion object {
            private val client: Minecraft = Minecraft.getInstance()
            private val unsafe: Unsafe = getUnsafe()
            private val registryAccessFuture: CompletableFuture<RegistryAccess> = load()

            @JvmStatic fun fastCreate(): ServerLevelStub = try {
                unsafe.allocateInstance(ServerLevelStub::class.java) as ServerLevelStub
            } catch (e: InstantiationException) {
                throw RuntimeException(e)
            }
            @JvmStatic fun getUnsafe(): Unsafe = try {
                val field = Unsafe::class.java.getDeclaredField("theUnsafe")
                field.isAccessible = true
                field.get(null) as Unsafe
            } catch (e: Exception) {
                throw RuntimeException(e)
            }
            @JvmStatic fun load(): CompletableFuture<RegistryAccess> {
                val resourceManager: CloseableResourceManager = MultiPackResourceManager(
                    PackType.SERVER_DATA,
                    listOf(ServerPacksSource.createVanillaPackSource().fullResources())
                )
                val base: LayeredRegistryAccess<RegistryLayer> = RegistryLayer.createRegistryAccess()
                val pendingTags: List<Registry.PendingTags<*>> = net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(
                    resourceManager, base.getLayer(RegistryLayer.STATIC)
                )
                val worldLookups = net.minecraft.tags.TagLoader.buildUpdatedLookups(base.getAccessForLoading(RegistryLayer.WORLD), pendingTags)
                val layered = base.replaceFrom(
                    RegistryLayer.WORLD,
                    RegistryDataLoader.load(resourceManager, worldLookups, RegistryDataLoader.WORLD_REGISTRIES, ForkJoinPool.commonPool()).join()
                )
                return ReloadableServerRegistries.reload(layered, pendingTags, resourceManager, ForkJoinPool.commonPool())
                    .thenApply { it.layers().compositeAccess() }
            }
        }
    }

    companion object {
        private val PATTERN = Pattern.compile("^(?<id>.+?)(?:\\[(?<properties>.+?)?\\])?$")
        private val normalDrops: MutableMap<Block, List<Item>> = HashMap()
        private val dropsIncludingSilkTouch: MutableMap<Block, List<Item>> = HashMap()
        private var getVanillaServerPack: Method? = null

        private fun getVanillaServerPack(): VanillaPackResources? {
            if (getVanillaServerPack == null) {
                getVanillaServerPack = ServerPacksSource::class.java.declaredMethods.first { it.returnType == VanillaPackResources::class.java }
                getVanillaServerPack!!.isAccessible = true
            }
            return try { getVanillaServerPack!!.invoke(null) as VanillaPackResources } catch (e: Exception) { e.printStackTrace(); null }
        }
        private fun parseProperties(block: Block, raw: String): Map<Property<*>, Comparable<*>> {
            val builder = ImmutableMap.builder<Property<*>, Comparable<*>>()
            for (pair in Pattern.compile(",").split(raw)) {
                val parts = Pattern.compile("=").split(pair)
                if (parts.size != 2) throw IllegalArgumentException(String.format("\"%s\" is not a valid property-value pair", pair))
                val rawKey = parts[0]
                val rawValue = parts[1]
                val key = block.stateDefinition.getProperty(rawKey)!!
                val value = key.getValue(rawValue).orElseThrow {
                    IllegalArgumentException(String.format("\"%s\" is not a valid value for %s on %s", rawValue, key, block))
                }
                builder.put(key, value)
            }
            return builder.build()
        }
        private fun getStates(block: Block, properties: Map<Property<*>, Comparable<*>>): Set<BlockState> = block.stateDefinition.possibleStates.stream()
            .filter { blockstate -> properties.entries.stream().allMatch { entry -> blockstate.getValue(entry.key) === entry.value } }
            .collect(Collectors.toSet())
        private fun getStateHashes(blockstates: Set<BlockState>): ImmutableSet<Int> =
            ImmutableSet.copyOf(blockstates.stream().map(BlockState::hashCode).toArray().map { it as Int })
        private fun getStackHashes(blockstates: Set<BlockState>, considerSilkTouch: Boolean): ImmutableSet<Int> = ImmutableSet.copyOf(
            blockstates.stream().flatMap { state -> drops(state.block, considerSilkTouch).stream().map { ItemStack(it, 1) } }
                .map { (it as IItemStack).getBaritoneHash() }.toArray().map { it as Int }
        )
        @Synchronized private fun drops(block: Block, considerSilkTouch: Boolean): List<Item> {
            val cache = if (considerSilkTouch) dropsIncludingSilkTouch else normalDrops
            val cached = cache[block]
            if (cached != null) return cached
            if (block.lootTable.isEmpty) return Collections.emptyList()
            val items = ArrayList<Item>()
            try {
                val level = ServerLevelStub.fastCreate()
                val params = LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                    .withParameter(LootContextParams.BLOCK_STATE, block.defaultBlockState())
                    .withParameter(LootContextParams.TOOL, ItemStack(Items.NETHERITE_PICKAXE))
                getDrops(block, params).stream().map(ItemStack::getItem).forEach(items::add)
                if (considerSilkTouch) {
                    val silkTool = ItemStack(Items.NETHERITE_PICKAXE)
                    level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.SILK_TOUCH)
                        .ifPresent { silkTool.enchant(it, 1) }
                    params.withParameter(LootContextParams.TOOL, silkTool)
                    getDrops(block, params).stream().map(ItemStack::getItem).forEach(items::add)
                }
                cache[block] = items
            } catch (e: Throwable) { e.printStackTrace() }
            return items
        }
        private fun getDrops(block: Block, params: LootParams.Builder): List<ItemStack> {
            val lootTable = block.lootTable
            if (lootTable.isEmpty) return Collections.emptyList()
            val lootParams = params.withParameter(LootContextParams.BLOCK_STATE, block.defaultBlockState()).create(LootContextParamSets.BLOCK)
            val level = lootParams.level as ServerLevelStub
            val table = level.holder().getLootTable(lootTable.get())
            val context = LootContext.Builder(lootParams).withOptionalRandomSeed(1).create(Optional.empty())
            return (table as ILootTable).invokeGetRandomItems(context)
        }
    }
}
