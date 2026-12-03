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

package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalGetToBlock
import meow.ancient.client.navigation.baritone.api.process.IFarmProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.selection.ISelection
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.RayTraceUtils
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.BambooStalkBlock
import net.minecraft.world.level.block.BonemealableBlock
import net.minecraft.world.level.block.CactusBlock
import net.minecraft.world.level.block.CocoaBlock
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.BonemealSource
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.SugarCaneBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.ArrayList
import java.util.Arrays
import java.util.Optional
import java.util.function.Predicate

class FarmProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), IFarmProcess {

    private var active: Boolean = false

    private var locations: MutableList<BlockPos>? = null
    private var tickCount: Int = 0

    private var range: Int = 0
    private var center: BlockPos? = null

    private companion object {
        val FARMLAND_PLANTABLE: List<Item> = Arrays.asList(
            Items.BEETROOT_SEEDS,
            Items.MELON_SEEDS,
            Items.WHEAT_SEEDS,
            Items.PUMPKIN_SEEDS,
            Items.POTATO,
            Items.CARROT
        )

        val PICKUP_DROPPED: List<Item> = Arrays.asList(
            Items.BEETROOT_SEEDS,
            Items.BEETROOT,
            Items.MELON_SEEDS,
            Items.MELON_SLICE,
            Blocks.MELON.asItem(),
            Items.WHEAT_SEEDS,
            Items.WHEAT,
            Items.PUMPKIN_SEEDS,
            Blocks.PUMPKIN.asItem(),
            Items.POTATO,
            Items.CARROT,
            Items.NETHER_WART,
            Items.COCOA_BEANS,
            Blocks.SUGAR_CANE.asItem(),
            Blocks.BAMBOO.asItem(),
            Blocks.CACTUS.asItem()
        )
    }

    override fun isActive(): Boolean {
        return active
    }

    override fun farm(range: Int, pos: BlockPos?) {
        if (pos == null) {
            center = baritone.getPlayerContext().playerFeet()
        } else {
            center = pos
        }
        this.range = range
        active = true
        locations = null
    }

    private enum class Harvest(
        @JvmField val block: Block,
        @JvmField val readyToHarvest: Predicate<BlockState>?
    ) {
        WHEAT(Blocks.WHEAT as CropBlock),
        CARROTS(Blocks.CARROTS as CropBlock),
        POTATOES(Blocks.POTATOES as CropBlock),
        BEETROOT(Blocks.BEETROOTS as CropBlock),
        PUMPKIN(Blocks.PUMPKIN, Predicate { _: BlockState -> true }),
        MELON(Blocks.MELON, Predicate { _: BlockState -> true }),
        NETHERWART(Blocks.NETHER_WART, Predicate { state -> state.getValue(NetherWartBlock.AGE) >= 3 }),
        COCOA(Blocks.COCOA, Predicate { state -> state.getValue(CocoaBlock.AGE) >= 2 }),
        SUGARCANE(Blocks.SUGAR_CANE, null) {
            override fun readyToHarvest(world: Level, pos: BlockPos, state: BlockState): Boolean {
                if (Baritone.settings().replantCrops.value) {
                    return world.getBlockState(pos.below()).getBlock() is SugarCaneBlock
                }
                return true
            }
        },
        BAMBOO(Blocks.BAMBOO, null) {
            override fun readyToHarvest(world: Level, pos: BlockPos, state: BlockState): Boolean {
                if (Baritone.settings().replantCrops.value) {
                    return world.getBlockState(pos.below()).getBlock() is BambooStalkBlock
                }
                return true
            }
        },
        CACTUS(Blocks.CACTUS, null) {
            override fun readyToHarvest(world: Level, pos: BlockPos, state: BlockState): Boolean {
                if (Baritone.settings().replantCrops.value) {
                    return world.getBlockState(pos.below()).getBlock() is CactusBlock
                }
                return true
            }
        };

        constructor(blockCrops: CropBlock) : this(
            blockCrops,
            Predicate { state: BlockState -> blockCrops.isMaxAge(state) }
        ) {
            // max age is 7 for wheat, carrots, and potatoes, but 3 for beetroot
        }

        open fun readyToHarvest(world: Level, pos: BlockPos, state: BlockState): Boolean {
            return readyToHarvest!!.test(state)
        }
    }

    private fun readyForHarvest(world: Level, pos: BlockPos, state: BlockState): Boolean {
        for (harvest in Harvest.values()) {
            if (harvest.block === state.getBlock()) {
                return harvest.readyToHarvest(world, pos, state)
            }
        }
        return false
    }

    private fun isPlantable(stack: ItemStack): Boolean {
        return FARMLAND_PLANTABLE.contains(stack.getItem())
    }

    private fun isBoneMeal(stack: ItemStack): Boolean {
        return !stack.isEmpty() && stack.getItem().equals(Items.BONE_MEAL)
    }

    private fun isNetherWart(stack: ItemStack): Boolean {
        return !stack.isEmpty() && stack.getItem().equals(Items.NETHER_WART)
    }

    private fun isCocoa(stack: ItemStack): Boolean {
        return !stack.isEmpty() && stack.getItem().equals(Items.COCOA_BEANS)
    }

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        if (Baritone.settings().mineGoalUpdateInterval.value != 0 &&
            tickCount++ % Baritone.settings().mineGoalUpdateInterval.value == 0
        ) {
            val scan = ArrayList<Block>()
            for (harvest in Harvest.values()) {
                scan.add(harvest.block)
            }
            if (Baritone.settings().replantCrops.value) {
                scan.add(Blocks.FARMLAND)
                scan.add(Blocks.JUNGLE_LOG)
                if (Baritone.settings().replantNetherWart.value) {
                    scan.add(Blocks.SOUL_SAND)
                }
            }

            Baritone.getExecutor().execute {
                locations = BaritoneAPI.getProvider().getWorldScanner().scanChunkRadius(
                    ctx,
                    scan,
                    Baritone.settings().farmMaxScanSize.value,
                    10,
                    10
                ) as MutableList<BlockPos>
            }
        }
        if (locations == null) {
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }
        if (Baritone.settings().farmUsingSelection.value) {
            val selection: ISelection? = baritone.getSelectionManager().getLastSelection()
            if (selection != null) {
                locations!!.removeIf { pos: BlockPos ->
                    !selection.aabb().contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                }
            }
        }
        val toBreak = ArrayList<BlockPos>()
        val openFarmland = ArrayList<BlockPos>()
        val bonemealable = ArrayList<BlockPos>()
        val openSoulsand = ArrayList<BlockPos>()
        val openLog = ArrayList<BlockPos>()
        var hasImmatureCrop = false
        for (pos in locations!!) {
            //check if the target block is out of range.
            if (range != 0 && pos.distSqr(center!!) > range * range) {
                continue
            }

            val state = ctx.world().getBlockState(pos)
            val airAbove = ctx.world().getBlockState(pos.above()).getBlock() is AirBlock
            if (state.getBlock() === Blocks.FARMLAND) {
                if (airAbove) {
                    openFarmland.add(pos)
                }
                continue
            }
            if (state.getBlock() === Blocks.SOUL_SAND) {
                if (airAbove) {
                    openSoulsand.add(pos)
                }
                continue
            }
            if (state.getBlock() === Blocks.JUNGLE_LOG) {
                for (direction in Direction.Plane.HORIZONTAL) {
                    if (ctx.world().getBlockState(pos.relative(direction)).getBlock() is AirBlock) {
                        openLog.add(pos)
                        break
                    }
                }
                continue
            }
            if (readyForHarvest(ctx.world(), pos, state)) {
                toBreak.add(pos)
                continue
            }
            for (harvest in Harvest.values()) {
                if (harvest.block === state.getBlock()) {
                    hasImmatureCrop = true
                    break
                }
            }
            if (state.getBlock() is BonemealableBlock) {
                val ig = state.getBlock() as BonemealableBlock
                if (ig.isValidBonemealTarget(ctx.world(), pos, state, BonemealSource.INTERACTION) &&
                    ig.isBonemealSuccess(ctx.world(), ctx.world().getRandom(), pos, state, BonemealSource.INTERACTION)
                ) {
                    bonemealable.add(pos)
                }
            }
        }

        baritone.getInputOverrideHandler().clearAllKeys()
        val playerPos = ctx.playerFeet()
        val blockReachDistance = ctx.playerController().getBlockReachDistance()
        for (pos in toBreak) {
            if (playerPos.distSqr(pos) > blockReachDistance * blockReachDistance) {
                continue
            }
            val rot = RotationUtils.reachable(ctx, pos)
            if (rot.isPresent && isSafeToCancel) {
                baritone.getLookBehavior().updateTarget(rot.get(), true)
                MovementHelper.switchToBestToolFor(ctx, ctx.world().getBlockState(pos))
                if (ctx.isLookingAt(pos)) {
                    baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_LEFT, true)
                }
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
        }
        val both = ArrayList<BlockPos>(openFarmland)
        both.addAll(openSoulsand)
        for (pos in both) {
            if (playerPos.distSqr(pos) > blockReachDistance * blockReachDistance) {
                continue
            }
            val soulsand = openSoulsand.contains(pos)
            val rot = RotationUtils.reachableOffset(
                ctx,
                pos,
                Vec3(pos.getX() + 0.5, (pos.getY() + 1).toDouble(), pos.getZ() + 0.5),
                blockReachDistance,
                false
            )
            if (rot.isPresent && isSafeToCancel &&
                baritone.getInventoryBehavior().throwaway(
                    true,
                    if (soulsand) {
                        Predicate<ItemStack> { stack -> isNetherWart(stack) }
                    } else {
                        Predicate<ItemStack> { stack -> isPlantable(stack) }
                    }
                )
            ) {
                val result = RayTraceUtils.rayTraceTowards(ctx.player(), rot.get(), blockReachDistance)
                if (result is BlockHitResult && result.getDirection() === Direction.UP) {
                    baritone.getLookBehavior().updateTarget(rot.get(), true)
                    if (ctx.isLookingAt(pos)) {
                        baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
                    }
                    return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                }
            }
        }
        for (pos in openLog) {
            if (playerPos.distSqr(pos) > blockReachDistance * blockReachDistance) {
                continue
            }
            for (dir in Direction.Plane.HORIZONTAL) {
                if (ctx.world().getBlockState(pos.relative(dir)).getBlock() !is AirBlock) {
                    continue
                }
                val faceCenter = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(dir.getUnitVec3i()).scale(0.5))
                val rot = RotationUtils.reachableOffset(ctx, pos, faceCenter, blockReachDistance, false)
                if (rot.isPresent && isSafeToCancel &&
                    baritone.getInventoryBehavior().throwaway(
                        true,
                        Predicate<ItemStack> { stack -> isCocoa(stack) }
                    )
                ) {
                    val result = RayTraceUtils.rayTraceTowards(ctx.player(), rot.get(), blockReachDistance)
                    if (result is BlockHitResult && result.getDirection() === dir) {
                        baritone.getLookBehavior().updateTarget(rot.get(), true)
                        if (ctx.isLookingAt(pos)) {
                            baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
                        }
                        return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                    }
                }
            }
        }
        for (pos in bonemealable) {
            if (playerPos.distSqr(pos) > blockReachDistance * blockReachDistance) {
                continue
            }
            val rot = RotationUtils.reachable(ctx, pos)
            if (rot.isPresent && isSafeToCancel &&
                baritone.getInventoryBehavior().throwaway(
                    true,
                    Predicate<ItemStack> { stack -> isBoneMeal(stack) }
                )
            ) {
                baritone.getLookBehavior().updateTarget(rot.get(), true)
                if (ctx.isLookingAt(pos)) {
                    baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
                }
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
        }

        if (calcFailed) {
            logDirect("Farm failed")
            if (Baritone.settings().notificationOnFarmFail.value) {
                logNotification("Farm failed", true)
            }
            onLostControl()
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }

        val goalz = ArrayList<Goal>()
        for (pos in toBreak) {
            goalz.add(BuilderProcess.GoalBreak(pos))
        }
        if (baritone.getInventoryBehavior().throwaway(false, Predicate<ItemStack> { stack -> isPlantable(stack) })) {
            for (pos in openFarmland) {
                goalz.add(GoalBlock(pos.above()))
            }
        }
        if (baritone.getInventoryBehavior().throwaway(false, Predicate<ItemStack> { stack -> isNetherWart(stack) })) {
            for (pos in openSoulsand) {
                goalz.add(GoalBlock(pos.above()))
            }
        }
        if (baritone.getInventoryBehavior().throwaway(false, Predicate<ItemStack> { stack -> isCocoa(stack) })) {
            for (pos in openLog) {
                for (direction in Direction.Plane.HORIZONTAL) {
                    if (ctx.world().getBlockState(pos.relative(direction)).getBlock() is AirBlock) {
                        goalz.add(GoalGetToBlock(pos.relative(direction)))
                    }
                }
            }
        }
        if (baritone.getInventoryBehavior().throwaway(false, Predicate<ItemStack> { stack -> isBoneMeal(stack) })) {
            for (pos in bonemealable) {
                goalz.add(GoalBlock(pos))
            }
        }
        for (entity in ctx.entities()) {
            if (entity is ItemEntity && entity.onGround()) {
                val ei = entity as ItemEntity
                if (PICKUP_DROPPED.contains(ei.getItem().getItem())) {
                    // +0.1 because of farmland's 0.9375 dummy height lol
                    goalz.add(
                        GoalBlock(
                            BetterBlockPos(
                                entity.position().x,
                                entity.position().y + 0.1,
                                entity.position().z
                            )
                        )
                    )
                }
            }
        }
        if (goalz.isEmpty()) {
            if (hasImmatureCrop && Baritone.settings().farmWaitForGrowth.value) {
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
            logDirect("Farm failed")
            if (Baritone.settings().notificationOnFarmFail.value) {
                logNotification("Farm failed", true)
            }
            onLostControl()
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }
        return PathingCommand(
            GoalComposite(goalz.toTypedArray()),
            PathingCommandType.SET_GOAL_AND_PATH
        )
    }

    override fun onLostControl() {
        active = false
    }

    override fun displayName0(): String {
        return "Farming"
    }
}