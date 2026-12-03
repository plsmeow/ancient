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

package meow.ancient.client.navigation.baritone.utils

import meow.ancient.client.navigation.baritone.Baritone
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap
import net.minecraft.client.player.LocalPlayer
import net.minecraft.tags.ItemTags
import net.minecraft.tags.TagKey
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import java.util.function.ToDoubleFunction

open class ToolSet(private val player: LocalPlayer) {
    private val breakStrengthCache: Object2DoubleOpenHashMap<Block> = Object2DoubleOpenHashMap()
    private val backendCalculation: ToDoubleFunction<Block>

    init {
        if (Baritone.settings().considerPotionEffects.value) {
            val amplifier = potionAmplifier()
            backendCalculation = ToDoubleFunction { b -> amplifier * getBestDestructionTime(b) }
        } else {
            backendCalculation = ToDoubleFunction(this::getBestDestructionTime)
        }
    }

    open fun getStrVsBlock(state: BlockState): Double = breakStrengthCache.computeIfAbsent(state.getBlock(), backendCalculation)

    private fun getMaterialCost(itemStack: ItemStack): Int {
        var i = 0
        while (i < materialTagsPriorityList.size) {
            val tag = materialTagsPriorityList[i]
            if (itemStack.`is`(tag)) return i
            i++
        }
        return -1
    }

    open fun hasSilkTouch(stack: ItemStack): Boolean {
        val enchantments = stack.getEnchantments()
        for (enchant in enchantments.keySet()) {
            if (enchant.`is`(Enchantments.SILK_TOUCH) && enchantments.getLevel(enchant) > 0) return true
        }
        return false
    }

    open fun getBestSlot(b: Block, preferSilkTouch: Boolean): Int = getBestSlot(b, preferSilkTouch, false)

    open fun getBestSlot(b: Block, preferSilkTouch: Boolean, pathingCalculation: Boolean): Int {
        if (!Baritone.settings().autoTool.value && pathingCalculation) return player.getInventory().getSelectedSlot()
        var best = 0
        var highestSpeed = Double.NEGATIVE_INFINITY
        var lowestCost = Int.MIN_VALUE
        var bestSilkTouch = false
        val blockState = b.defaultBlockState()
        var i = 0
        while (i < 9) {
            val itemStack = player.getInventory().getItem(i)
            if (!Baritone.settings().useSwordToMine.value && itemStack.`is`(ItemTags.SWORDS)) {
                i++
                continue
            }
            if (Baritone.settings().itemSaver.value &&
                (itemStack.getDamageValue() + Baritone.settings().itemSaverThreshold.value) >= itemStack.getMaxDamage() &&
                itemStack.getMaxDamage() > 1) {
                i++
                continue
            }
            val speed = calculateSpeedVsBlock(itemStack, blockState)
            val silkTouch = hasSilkTouch(itemStack)
            if (speed > highestSpeed) {
                highestSpeed = speed
                best = i
                lowestCost = getMaterialCost(itemStack)
                bestSilkTouch = silkTouch
            } else if (speed == highestSpeed) {
                val cost = getMaterialCost(itemStack)
                if ((cost < lowestCost && (silkTouch || !bestSilkTouch)) ||
                    (preferSilkTouch && !bestSilkTouch && silkTouch)) {
                    highestSpeed = speed
                    best = i
                    lowestCost = cost
                    bestSilkTouch = silkTouch
                }
            }
            i++
        }
        return best
    }

    private fun getBestDestructionTime(b: Block): Double {
        val stack = player.getInventory().getItem(getBestSlot(b, false, true))
        return calculateSpeedVsBlock(stack, b.defaultBlockState()) * avoidanceMultiplier(b)
    }

    private fun avoidanceMultiplier(b: Block): Double = if (Baritone.settings().blocksToAvoidBreaking.value.contains(b))
        Baritone.settings().avoidBreakingMultiplier.value else 1.0

    private fun potionAmplifier(): Double {
        var speed = 1.0
        if (player.hasEffect(MobEffects.HASTE)) {
            speed *= 1 + (player.getEffect(MobEffects.HASTE)!!.getAmplifier() + 1) * 0.2
        }
        if (player.hasEffect(MobEffects.MINING_FATIGUE)) {
            speed *= when (player.getEffect(MobEffects.MINING_FATIGUE)!!.getAmplifier()) {
                0 -> 0.3
                1 -> 0.09
                2 -> 0.0027
                else -> 0.00081
            }
        }
        return speed
    }

    companion object {
        private val materialTagsPriorityList: List<TagKey<Item>> = java.util.List.of(
            ItemTags.WOODEN_TOOL_MATERIALS,
            ItemTags.STONE_TOOL_MATERIALS,
            ItemTags.IRON_TOOL_MATERIALS,
            ItemTags.GOLD_TOOL_MATERIALS,
            ItemTags.DIAMOND_TOOL_MATERIALS,
            ItemTags.NETHERITE_TOOL_MATERIALS
        )

        @JvmStatic
        @Suppress("NULL_FOR_NONNULL_TYPE")
        fun calculateSpeedVsBlock(item: ItemStack, state: BlockState): Double {
            val hardness: Float
            try {
                hardness = state.getDestroySpeed(null, null)
            } catch (npe: NullPointerException) {
                return -1.0
            }
            if (hardness < 0) return -1.0
            var speed = item.getDestroySpeed(state)
            if (speed > 1) {
                val itemEnchantments = item.getEnchantments()
                outer@ for (enchant in itemEnchantments.keySet()) {
                    val effects = enchant.value().getEffects(EnchantmentEffectComponents.ATTRIBUTES)
                    for (e in effects) {
                        if (e.attribute().`is`(Attributes.MINING_EFFICIENCY.unwrapKey().get())) {
                            speed += e.amount().calculate(itemEnchantments.getLevel(enchant))
                            break@outer
                        }
                    }
                }
            }
            speed /= hardness
            return if (!state.requiresCorrectToolForDrops() || (!item.isEmpty() && item.isCorrectToolForDrops(state))) {
                (speed / 30).toDouble()
            } else {
                (speed / 100).toDouble()
            }
        }
    }
}
