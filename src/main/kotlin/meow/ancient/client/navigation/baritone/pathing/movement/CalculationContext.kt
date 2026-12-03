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

package meow.ancient.client.navigation.baritone.pathing.movement

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.cache.WorldData
import meow.ancient.client.navigation.baritone.pathing.precompute.PrecomputedData
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.ToolSet
import meow.ancient.client.navigation.baritone.utils.pathing.BetterWorldBorder
import meow.ancient.module.modules.movement.NoSlowModule
import meow.ancient.module.modules.movement.NoWebModule
import meow.ancient.module.modules.movement.ScaffoldModule
import meow.ancient.module.modules.movement.SpeedModule
import meow.ancient.module.modules.movement.StepModule
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.UseEffects
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.TriggerBotModule
import meow.ancient.module.modules.movement.InventoryMoveModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.*
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import java.util.ArrayList
import java.util.Arrays

open class CalculationContext protected constructor(
    @JvmField val baritone: IBaritone,
    @JvmField val safeForThreadedUse: Boolean,
    @JvmField val world: Level,
    @JvmField val worldData: WorldData?,
    @JvmField val bsi: BlockStateInterface,
    @JvmField val toolSet: ToolSet,
    @JvmField val hasThrowaway: Boolean,
    @JvmField val hasWaterBucket: Boolean,
    @JvmField val canSprint: Boolean,
    @JvmField val frostWalker: Int,
    waterSpeedMultiplier: Float
) {
    @JvmField val precomputedData: PrecomputedData = PrecomputedData.forCurrentSettings()
    @JvmField val minY: Int = bsi.minY
    @JvmField val maxY: Int = bsi.maxY
    @JvmField protected val placeBlockCost: Double = Baritone.settings().blockPlacementPenalty.value
    @JvmField val allowBreak: Boolean = Baritone.settings().allowBreak.value
    @JvmField val allowBreakAnyway: List<Block> = ArrayList(Baritone.settings().allowBreakAnyway.value)
    @JvmField val allowParkour: Boolean = Baritone.settings().allowParkour.value
    @JvmField val allowParkourPlace: Boolean = Baritone.settings().allowParkourPlace.value
    @JvmField val allowJumpAtBuildLimit: Boolean = Baritone.settings().allowJumpAtBuildLimit.value
    @JvmField val allowParkourAscend: Boolean = Baritone.settings().allowParkourAscend.value
    @JvmField val assumeWalkOnWater: Boolean = Baritone.settings().assumeWalkOnWater.value
    @JvmField var allowFallIntoLava: Boolean = false
    @JvmField val allowDiagonalDescend: Boolean = Baritone.settings().allowDiagonalDescend.value
    @JvmField val allowDiagonalAscend: Boolean = Baritone.settings().allowDiagonalAscend.value
    @JvmField val allowDownward: Boolean = Baritone.settings().allowDownward.value
    @JvmField var minFallHeight: Int = 3
    @JvmField var maxFallHeightNoWater: Int = Baritone.settings().maxFallHeightNoWater.value
    @JvmField val maxFallHeightBucket: Int = Baritone.settings().maxFallHeightBucket.value
    @JvmField val waterWalkSpeed: Double
    @JvmField val breakBlockAdditionalCost: Double = Baritone.settings().blockBreakAdditionalPenalty.value
    @JvmField var backtrackCostFavoringCoefficient: Double = Baritone.settings().backtrackCostFavoringCoefficient.value
    @JvmField var jumpPenalty: Double = Baritone.settings().jumpPenalty.value
    @JvmField val walkOnWaterOnePenalty: Double = Baritone.settings().walkOnWaterOnePenalty.value
    @JvmField val allowWalkOnMagmaBlocks: Boolean = Baritone.settings().allowWalkOnMagmaBlocks.value
    @JvmField val worldBorder: BetterWorldBorder = bsi.worldBorder
    @JvmField val speedWalkCost: Double
    @JvmField val walkCostScale: Double
    @JvmField val maxStepHeight: Double
    @JvmField val assumeStep: Boolean
    @JvmField val stepHeuristicScale: Double
    @JvmField val heuristicScale: Double
    @JvmField val noWeb: Boolean = NoWebModule.isEnabled()
    @JvmField val noWebWalkCost: Double = if (noWeb) (1.0 / (0.2873 * NoWebModule.strength)).coerceAtLeast(0.2) else ActionCosts.COST_INF
    @JvmField val noWebUpCost: Double = if (noWeb) (1.0 / NoWebModule.upSpeed).coerceAtLeast(0.2) else ActionCosts.COST_INF
    @JvmField val noWebDownCost: Double = if (noWeb) (1.0 / NoWebModule.downSpeed).coerceAtLeast(0.2) else ActionCosts.COST_INF
    private val noWebStrength = if (noWeb) NoWebModule.strength else 0.0
    private val noWebUpSpeed = if (noWeb) NoWebModule.upSpeed else 0.0
    private val noWebDownSpeed = if (noWeb) NoWebModule.downSpeed else 0.0
    @JvmField val assumeSafeWalk: Boolean = Baritone.settings().assumeSafeWalk.value || ScaffoldModule.isSafeWalkActive()
    @JvmField val noSlow: Boolean = NoSlowModule.isEnabled()
    @JvmField val scaffoldActive: Boolean = ScaffoldModule.isEnabled()
    private val itemUseScale = itemUseScale(baritone.getPlayerContext().player())
    @JvmField var miningKeys: LongArray? = null
    @JvmField var miningKeysFalling: LongArray? = null
    @JvmField var miningVals: DoubleArray? = null
    @JvmField var miningValsFalling: DoubleArray? = null
    @JvmField var miningOwner: Thread? = null

    constructor(baritone: IBaritone) : this(baritone, false)
    constructor(baritone: IBaritone, forUseOnAnotherThread: Boolean) : this(
        baritone, forUseOnAnotherThread, baritone.getPlayerContext().world(), baritone.getPlayerContext().worldData() as WorldData?,
        BlockStateInterface(baritone.getPlayerContext(), forUseOnAnotherThread), ToolSet(baritone.getPlayerContext().player()),
        Baritone.settings().allowPlace.value && ((baritone as Baritone).getInventoryBehavior().hasGenericThrowaway() || ScaffoldModule.hasUsableBlocks()),
        Baritone.settings().allowWaterBucketFall.value && Inventory.isHotbarSlot(baritone.getPlayerContext().player().getInventory().findSlotMatchingItem(STACK_BUCKET_WATER)) && baritone.getPlayerContext().world().dimension() !== Level.NETHER,
        canSprintForPath(baritone.getPlayerContext().player()),
        frostWalkerLevel(baritone.getPlayerContext().player()), waterSpeedMultiplier(baritone.getPlayerContext().player())
    )

    init {
        var waterSpeed = ActionCosts.WALK_ONE_IN_WATER_COST * (1 - waterSpeedMultiplier) + ActionCosts.WALK_ONE_BLOCK_COST * waterSpeedMultiplier
        if (Baritone.settings().allowSwimming.value && canSprint) waterSpeed = Math.min(waterSpeed, ActionCosts.SWIM_ONE_BLOCK_COST)
        waterWalkSpeed = waterSpeed / itemUseScale.coerceAtLeast(0.01)
        val player = baritone.getPlayerContext().player()
        val effectiveSpeed = SpeedModule.effectiveHorizontalSpeed(player)
        val baseWalkCost = if (canSprint) ActionCosts.SPRINT_ONE_BLOCK_COST else ActionCosts.WALK_ONE_BLOCK_COST
        if (effectiveSpeed != null && effectiveSpeed > 0.0) {
            speedWalkCost = (1.0 / effectiveSpeed).coerceIn(0.15, ActionCosts.COST_INF - 1.0)
            walkCostScale = (speedWalkCost / baseWalkCost).coerceIn(0.05, 1.0)
        } else {
            speedWalkCost = if (itemUseScale < 1.0) baseWalkCost / itemUseScale.coerceAtLeast(0.01) else 0.0
            walkCostScale = 1.0
        }
        maxStepHeight = if (StepModule.isEnabled()) StepModule.effectiveStepHeight() else if (Baritone.settings().assumeStep.value) 1.0 else 0.6
        assumeStep = Baritone.settings().assumeStep.value || maxStepHeight >= 1.0
        val stepLevels = Math.floor(maxStepHeight).toInt().coerceAtLeast(1)
        stepHeuristicScale = if (stepLevels >= 2) {
            val stepMoveCost = if (speedWalkCost > 0.0) speedWalkCost else baseWalkCost
            ((stepMoveCost / stepLevels) / ActionCosts.JUMP_ONE_BLOCK_COST).coerceIn(0.05, 1.0)
        } else 1.0
        heuristicScale = Math.min(walkCostScale, stepHeuristicScale)
    }

    open fun matchesLiveModules(): Boolean {
        val player = baritone.getPlayerContext().player()
        val liveSpeed = SpeedModule.effectiveHorizontalSpeed(player)
        val liveUseScale = itemUseScale(player)
        val baseWalkCost = if (canSprint) ActionCosts.SPRINT_ONE_BLOCK_COST else ActionCosts.WALK_ONE_BLOCK_COST
        val liveSpeedCost = if (liveSpeed != null && liveSpeed > 0.0) (1.0 / liveSpeed).coerceIn(0.15, ActionCosts.COST_INF - 1.0)
            else if (liveUseScale < 1.0) baseWalkCost / liveUseScale.coerceAtLeast(0.01) else 0.0
        val liveStepHeight = if (StepModule.isEnabled()) StepModule.effectiveStepHeight() else if (Baritone.settings().assumeStep.value) 1.0 else 0.6
        return Math.abs(liveSpeedCost - speedWalkCost) <= 1.0e-4 &&
            Math.abs(liveStepHeight - maxStepHeight) <= 1.0e-4 &&
            canSprint == canSprintForPath(player) && itemUseScale == liveUseScale &&
            noWeb == NoWebModule.isEnabled() &&
            (!noWeb || noWebStrength == NoWebModule.strength && noWebUpSpeed == NoWebModule.upSpeed && noWebDownSpeed == NoWebModule.downSpeed) &&
            noSlow == NoSlowModule.isEnabled() &&
            scaffoldActive == ScaffoldModule.isEnabled() &&
            assumeSafeWalk == (Baritone.settings().assumeSafeWalk.value || ScaffoldModule.isSafeWalkActive())
    }

    @Synchronized
    open fun claimSearchCaches() {
        if (miningOwner != null) return
        miningKeys = newMiningKeys()
        miningKeysFalling = newMiningKeys()
        miningVals = DoubleArray(1 shl MINING_CACHE_BITS)
        miningValsFalling = DoubleArray(1 shl MINING_CACHE_BITS)
        miningOwner = Thread.currentThread()
        bsi.claimCache()
    }

    @Synchronized
    open fun releaseSearchCaches() {
        if (miningOwner !== Thread.currentThread()) return
        miningOwner = null
        miningKeys = null
        miningKeysFalling = null
        miningVals = null
        miningValsFalling = null
        bsi.releaseCache()
    }

    fun getBaritone(): IBaritone = baritone
    open fun get(x: Int, y: Int, z: Int): BlockState = bsi.get0(x, y, z)
    open fun isLoaded(x: Int, z: Int): Boolean = bsi.isLoaded(x, z)
    open fun get(pos: BlockPos): BlockState = get(pos.getX(), pos.getY(), pos.getZ())
    open fun getBlock(x: Int, y: Int, z: Int): Block = get(x, y, z).getBlock()

    open fun costOfPlacingAt(x: Int, y: Int, z: Int, current: BlockState): Double {
        if (!hasThrowaway) return ActionCosts.COST_INF
        if (isPossiblyProtected(x, y, z)) return ActionCosts.COST_INF
        if (!worldBorder.canPlaceAt(x, z)) return ActionCosts.COST_INF
        if (!Baritone.settings().allowPlaceInFluidsSource.value && current.getFluidState().isSource()) return ActionCosts.COST_INF
        if (!Baritone.settings().allowPlaceInFluidsFlow.value && !current.getFluidState().isEmpty() && !current.getFluidState().isSource()) return ActionCosts.COST_INF
        return placeBlockCost
    }

    open fun breakCostMultiplierAt(x: Int, y: Int, z: Int, current: BlockState): Double {
        if (!allowBreak && !allowBreakAnyway.contains(current.getBlock())) return ActionCosts.COST_INF
        if (isPossiblyProtected(x, y, z)) return ActionCosts.COST_INF
        return 1.0
    }
    open fun placeBucketCost(): Double = placeBlockCost
    open fun isPossiblyProtected(x: Int, y: Int, z: Int): Boolean = false

    companion object {
        private val STACK_BUCKET_WATER = ItemStack(Items.WATER_BUCKET)
        @JvmField val MINING_CACHE_BITS: Int = 16
        private fun itemUseScale(player: LocalPlayer): Double {
            if (!player.isUsingItem || player.isPassenger) return 1.0
            val scale = player.useItem.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT).speedMultiplier().toDouble()
            if (!NoSlowModule.isEnabled()) return scale
            return if (NoSlowModule.mode == NoSlowModule.NoSlowMode.VANILLA) 1.0 else (1.0 + scale) * 0.5
        }

        private fun canSprintForPath(player: LocalPlayer): Boolean =
            Baritone.settings().allowSprint.value && (player.foodData.foodLevel > 6 || player.abilities.mayfly) &&
                (!player.isUsingItem || NoSlowModule.isEnabled() && NoSlowModule.mode == NoSlowModule.NoSlowMode.VANILLA ||
                    player.useItem.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT).canSprint())

        internal fun canSprintNow(player: LocalPlayer): Boolean =
            Baritone.settings().allowSprint.value && (player.foodData.foodLevel > 6 || player.abilities.mayfly) &&
                !HitAuraModule.shouldPreventSprint() && !TriggerBotModule.shouldPreventSprint() &&
                !InventoryMoveModule.shouldPreventSprint() &&
                (!player.isUsingItem || NoSlowModule.shouldCancelSlowdown() ||
                    player.useItem.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT).canSprint())

        private fun frostWalkerLevel(player: LocalPlayer): Int {
            var frostWalkerLevel = 0
            for (slot in EquipmentSlot.values()) {
                val itemEnchantments = player.getItemBySlot(slot).getEnchantments()
                for (enchant in itemEnchantments.keySet()) {
                    if (enchant.`is`(Enchantments.FROST_WALKER) && enchant.value().matchingSlot(slot)) frostWalkerLevel = itemEnchantments.getLevel(enchant)
                }
            }
            return frostWalkerLevel
        }
        private fun waterSpeedMultiplier(player: LocalPlayer): Float {
            for (slot in EquipmentSlot.values()) {
                val itemEnchantments = player.getItemBySlot(slot).getEnchantments()
                for (enchant in itemEnchantments.keySet()) {
                    val effects = enchant.value().getEffects(EnchantmentEffectComponents.ATTRIBUTES)
                    for (effect in effects) {
                        if (effect.attribute().`is`(Attributes.WATER_MOVEMENT_EFFICIENCY.unwrapKey().get())) return effect.amount().calculate(itemEnchantments.getLevel(enchant))
                    }
                }
            }
            return 1.0f
        }
        private fun newMiningKeys(): LongArray {
            val keys = LongArray(1 shl MINING_CACHE_BITS)
            Arrays.fill(keys, -1L)
            return keys
        }
    }
}
