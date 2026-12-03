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

package meow.ancient.client.navigation.baritone.behavior

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.event.events.TickEvent
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.utils.ToolSet
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import java.util.ArrayList
import java.util.OptionalInt
import java.util.Random
import java.util.function.Predicate

class InventoryBehavior(baritone: Baritone) : Behavior(baritone), Helper {
    @JvmField var ticksSinceLastInventoryMove = 0
    @JvmField var lastTickRequestedMove: IntArray? = null // not everything asks every tick, so remember the request while coming to a halt

    override fun onTick(event: TickEvent) {
        if (!Baritone.settings().allowInventory.value) {
            return
        }
        if (event.getType() == TickEvent.Type.OUT) {
            return
        }
        if (ctx.player().containerMenu !== ctx.player().inventoryMenu) {
            // we have a crafting table or a chest or something open
            return
        }
        ticksSinceLastInventoryMove++
        if (baritone.getPathingBehavior().isPathing()) {
            if (firstValidThrowaway() >= 9) { // aka there are none on the hotbar, but there are some in main inventory
                requestSwapWithHotBar(firstValidThrowaway(), 8)
            }
            val pick = bestToolAgainst(Blocks.STONE)
            if (pick >= 9) {
                requestSwapWithHotBar(pick, 0)
            }
        }
        if (lastTickRequestedMove != null) {
            logDebug("Remembering to move " + lastTickRequestedMove!![0] + " " + lastTickRequestedMove!![1] + " from a previous tick")
            requestSwapWithHotBar(lastTickRequestedMove!![0], lastTickRequestedMove!![1])
        }
    }

    fun attemptToPutOnHotbar(inMainInvy: Int, disallowedHotbar: Predicate<Int>): Boolean {
        val destination = getTempHotbarSlot(disallowedHotbar)
        if (destination.isPresent) {
            if (!requestSwapWithHotBar(inMainInvy, destination.asInt)) {
                return false
            }
        }
        return true
    }

    fun getTempHotbarSlot(disallowedHotbar: Predicate<Int>): OptionalInt {
        // we're using 0 and 8 for pickaxe and throwaway
        val candidates = ArrayList<Int>()
        for (i in 1 until 8) {
            if (ctx.player().getInventory().getNonEquipmentItems()[i].isEmpty && !disallowedHotbar.test(i)) {
                candidates.add(i)
            }
        }
        if (candidates.isEmpty()) {
            for (i in 1 until 8) {
                if (!disallowedHotbar.test(i)) {
                    candidates.add(i)
                }
            }
        }
        if (candidates.isEmpty()) {
            return OptionalInt.empty()
        }
        return OptionalInt.of(candidates[Random().nextInt(candidates.size)])
    }

    private fun requestSwapWithHotBar(inInventory: Int, inHotbar: Int): Boolean {
        lastTickRequestedMove = intArrayOf(inInventory, inHotbar)
        if (ticksSinceLastInventoryMove < Baritone.settings().ticksBetweenInventoryMoves.value) {
            logDebug("Inventory move requested but delaying " + ticksSinceLastInventoryMove + " " + Baritone.settings().ticksBetweenInventoryMoves.value)
            return false
        }
        if (Baritone.settings().inventoryMoveOnlyIfStationary.value && !baritone.getInventoryPauserProcess().stationaryForInventoryMove()) {
            logDebug("Inventory move requested but delaying until stationary")
            return false
        }
        ctx.playerController().windowClick(ctx.player().inventoryMenu.containerId, if (inInventory < 9) inInventory + 36 else inInventory, inHotbar, ContainerInput.SWAP, ctx.player())
        ticksSinceLastInventoryMove = 0
        lastTickRequestedMove = null
        return true
    }

    private fun firstValidThrowaway(): Int { // TODO offhand idk
        val invy = ctx.player().getInventory().getNonEquipmentItems()
        for (i in 0 until invy.size) {
            if (Baritone.settings().acceptableThrowawayItems.value.contains(invy[i].getItem())) {
                return i
            }
        }
        return -1
    }

    private fun bestToolAgainst(against: Block): Int {
        val invy = ctx.player().getInventory().getNonEquipmentItems()
        var bestInd = -1
        var bestSpeed = -1.0
        for (i in 0 until invy.size) {
            val stack = invy[i]
            if (stack.isEmpty) {
                continue
            }
            if (Baritone.settings().itemSaver.value && stack.getDamageValue() + Baritone.settings().itemSaverThreshold.value >= stack.getMaxDamage() && stack.getMaxDamage() > 1) {
                continue
            }
            if (stack.getItem().components().has(DataComponents.TOOL)) {
                val speed = ToolSet.calculateSpeedVsBlock(stack, against.defaultBlockState()) // takes into account enchants
                if (speed > bestSpeed) {
                    bestSpeed = speed
                    bestInd = i
                }
            }
        }
        return bestInd
    }

    fun hasGenericThrowaway(): Boolean {
        for (item in Baritone.settings().acceptableThrowawayItems.value) {
            if (throwaway(false, Predicate { stack -> item == stack.getItem() })) {
                return true
            }
        }
        return false
    }

    fun selectThrowawayForLocation(select: Boolean, x: Int, y: Int, z: Int): Boolean {
        val maybe = baritone.getBuilderProcess().placeAt(x, y, z, baritone.bsi!!.get0(x, y, z))
        if (maybe != null && throwaway(select, Predicate { stack ->
                stack.getItem() is BlockItem && maybe == (stack.getItem() as BlockItem).getBlock().getStateForPlacement(
                    BlockPlaceContext(object : UseOnContext(ctx.world(), ctx.player(), InteractionHand.MAIN_HAND, stack,
                        BlockHitResult(Vec3(ctx.player().position().x, ctx.player().position().y, ctx.player().position().z), Direction.UP, ctx.playerFeet(), false)) {})
                )
            })) {
            return true // gotem
        }
        if (maybe != null && throwaway(select, Predicate { stack -> stack.getItem() is BlockItem && (stack.getItem() as BlockItem).getBlock() == maybe.getBlock() })) {
            return true
        }
        for (item in Baritone.settings().acceptableThrowawayItems.value) {
            if (throwaway(select, Predicate { stack -> item == stack.getItem() })) {
                return true
            }
        }
        return false
    }

    fun throwaway(select: Boolean, desired: Predicate<in ItemStack>): Boolean {
        return throwaway(select, desired, Baritone.settings().allowInventory.value)
    }

    fun throwaway(select: Boolean, desired: Predicate<in ItemStack>, allowInventory: Boolean): Boolean {
        val p = ctx.player()
        val inv = p.getInventory().getNonEquipmentItems()
        for (i in 0 until 9) {
            val item = inv[i]
            // this usage of settings() is okay because it's only called once during pathing
            // (while creating the CalculationContext at the very beginning)
            // and then it's called during execution
            // since this function is never called during cost calculation, we don't need to migrate
            // acceptableThrowawayItems to the CalculationContext
            if (desired.test(item)) {
                if (select) {
                    p.getInventory().setSelectedSlot(i)
                }
                return true
            }
        }
        if (desired.test(p.getItemBySlot(EquipmentSlot.OFFHAND))) {
            // main hand takes precedence over off hand
            // that means that if we have block A selected in main hand and block B in off hand, right clicking places block B
            // we've already checked above ^ and the main hand can't possible have an acceptablethrowawayitem
            // so we need to select in the main hand something that doesn't right click
            // so not a shovel, not a hoe, not a block, etc
            for (i in 0 until 9) {
                val item = inv[i]
                if (item.isEmpty || item.getItem().components().has(DataComponents.TOOL)) {
                    if (select) {
                        p.getInventory().setSelectedSlot(i)
                    }
                    return true
                }
            }
        }
        if (allowInventory) {
            for (i in 9 until 36) {
                if (desired.test(inv[i])) {
                    if (select) {
                        requestSwapWithHotBar(i, 7)
                        p.getInventory().setSelectedSlot(7)
                    }
                    return true
                }
            }
        }
        return false
    }
}
