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
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState.MovementTarget
import meow.ancient.client.navigation.baritone.pathing.precompute.Ternary
import meow.ancient.client.navigation.baritone.pathing.precompute.Ternary.*
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.ToolSet
import meow.ancient.module.modules.movement.NoWebModule
import meow.ancient.module.modules.movement.ScaffoldModule
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.EmptyBlockGetter
import net.minecraft.world.level.block.*
import net.minecraft.world.level.block.piston.MovingPistonBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.*
import net.minecraft.world.level.material.*
import net.minecraft.world.level.pathfinder.PathComputationType
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.ArrayList
import java.util.Comparator
import java.util.stream.Stream

interface MovementHelper : ActionCosts, Helper {
    enum class PlaceResult { READY_TO_PLACE, ATTEMPTING, NO_OPTION }

    companion object {
        @JvmStatic fun avoidBreaking(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean =
            !context.bsi.worldBorder.canPlaceAt(x, z) || context.precomputedData.neverBreak(context.bsi, state) ||
                avoidAdjacentBreaking(context.bsi, x, y + 1, z, true) || avoidAdjacentBreaking(context.bsi, x + 1, y, z, false) ||
                avoidAdjacentBreaking(context.bsi, x - 1, y, z, false) || avoidAdjacentBreaking(context.bsi, x, y, z + 1, false) || avoidAdjacentBreaking(context.bsi, x, y, z - 1, false)

        @JvmStatic fun avoidBreaking(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            if (!bsi.worldBorder.canPlaceAt(x, z)) return true
            val b = state.getBlock()
            return Baritone.settings().blocksToDisallowBreaking.value.contains(b) || b === Blocks.ICE || b is InfestedBlock ||
                avoidAdjacentBreaking(bsi, x, y + 1, z, true) || avoidAdjacentBreaking(bsi, x + 1, y, z, false) || avoidAdjacentBreaking(bsi, x - 1, y, z, false) ||
                avoidAdjacentBreaking(bsi, x, y, z + 1, false) || avoidAdjacentBreaking(bsi, x, y, z - 1, false)
        }
        @JvmStatic fun avoidAdjacentBreaking(bsi: BlockStateInterface, x: Int, y: Int, z: Int, directlyAbove: Boolean): Boolean {
            val state = bsi.get0(x, y, z)
            val block = state.getBlock()
            if (!directlyAbove && block is FallingBlock && Baritone.settings().avoidUpdatingFallingBlocks.value && FallingBlock.isFree(bsi.get0(x, y - 1, z))) return true
            if (block is LiquidBlock) {
                if (directlyAbove || Baritone.settings().strictLiquidCheck.value) return true
                val level = state.getValue(LiquidBlock.LEVEL)
                if (level == 0) return true
                return bsi.get0(x, y - 1, z).getBlock() !is LiquidBlock
            }
            return !state.getFluidState().isEmpty()
        }
        @JvmStatic fun canWalkThrough(ctx: IPlayerContext, pos: BetterBlockPos): Boolean = canWalkThrough(BlockStateInterface(ctx), pos.x, pos.y, pos.z)
        @JvmStatic fun canWalkThrough(bsi: BlockStateInterface, x: Int, y: Int, z: Int): Boolean = canWalkThrough(bsi, x, y, z, bsi.get0(x, y, z))
        @JvmStatic fun canWalkThrough(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean = context.precomputedData.canWalkThrough(context.bsi, x, y, z, state)
        @JvmStatic fun canWalkThrough(context: CalculationContext, x: Int, y: Int, z: Int): Boolean = context.precomputedData.canWalkThrough(context.bsi, x, y, z, context.get(x, y, z))
        @JvmStatic fun canWalkThrough(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            val canWalkThrough = canWalkThroughBlockState(state)
            if (canWalkThrough === YES) return true
            if (canWalkThrough === NO) return false
            return canWalkThroughPosition(bsi, x, y, z, state)
        }
        @JvmStatic fun canWalkThroughBlockState(state: BlockState): Ternary {
            val block = state.getBlock()
            if (block is AirBlock) return YES
            if (block === Blocks.COBWEB && NoWebModule.isEnabled() && !Baritone.settings().blocksToAvoid.value.contains(block)) return YES
            if (block is BaseFireBlock || block === Blocks.COBWEB || block === Blocks.END_PORTAL || block === Blocks.COCOA || block is AbstractSkullBlock || block === Blocks.BUBBLE_COLUMN || block is ShulkerBoxBlock || block is SlabBlock || block is TrapDoorBlock || block === Blocks.HONEY_BLOCK || block === Blocks.END_ROD || block === Blocks.SWEET_BERRY_BUSH || block === Blocks.POINTED_DRIPSTONE || block is AmethystClusterBlock || block is AzaleaBlock) return NO
            if (block === Blocks.BIG_DRIPLEAF) return NO
            if (block === Blocks.POWDER_SNOW) return NO
            if (Baritone.settings().blocksToAvoid.value.contains(block)) return NO
            if (block is DoorBlock) return if (DoorBlock.isWoodenDoor(state)) YES else NO
            if (block is FenceGateBlock) return YES
            if (block is CarpetBlock) return MAYBE
            if (block is SnowLayerBlock) return MAYBE
            val fluidState = state.getFluidState()
            if (!fluidState.isEmpty()) return if (fluidState.getType().getAmount(fluidState) != 8) NO else MAYBE
            if (block is CauldronBlock) return NO
            return if (state.isPathfindable(PathComputationType.LAND)) YES else NO
        }
        @JvmStatic fun canWalkThroughPosition(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            val block = state.getBlock()
            if (block is CarpetBlock) return canWalkOn(bsi, x, y - 1, z)
            if (block is SnowLayerBlock) {
                if (!bsi.worldContainsLoadedChunk(x, z)) return true
                if (state.getValue(SnowLayerBlock.LAYERS) >= 3) return false
                return canWalkOn(bsi, x, y - 1, z)
            }
            val fluidState = state.getFluidState()
            if (!fluidState.isEmpty()) {
                if (isFlowing(x, y, z, state, bsi)) return false
                if (Baritone.settings().assumeWalkOnWater.value) return false
                val up = bsi.get0(x, y + 1, z)
                if (!up.getFluidState().isEmpty() || up.getBlock() is LilyPadBlock) return false
                return fluidState.getType() is WaterFluid
            }
            return state.isPathfindable(PathComputationType.LAND)
        }
        @JvmStatic fun fullyPassableBlockState(state: BlockState): Ternary {
            val block = state.getBlock()
            if (block is AirBlock) return YES
            if (block === Blocks.COBWEB && NoWebModule.isEnabled() && !Baritone.settings().blocksToAvoid.value.contains(block)) return YES
            if (block is BaseFireBlock || block === Blocks.TRIPWIRE || block === Blocks.COBWEB || block === Blocks.VINE || block === Blocks.LADDER || block === Blocks.COCOA || block is AzaleaBlock || block is DoorBlock || block is FenceGateBlock || block is SnowLayerBlock || !state.getFluidState().isEmpty() || block is TrapDoorBlock || block is EndPortalBlock || block is SkullBlock || block is ShulkerBoxBlock) return NO
            return if (state.isPathfindable(PathComputationType.LAND)) YES else NO
        }
        @JvmStatic fun fullyPassable(context: CalculationContext, x: Int, y: Int, z: Int): Boolean = fullyPassable(context, x, y, z, context.get(x, y, z))
        @JvmStatic fun fullyPassable(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean = context.precomputedData.fullyPassable(context.bsi, x, y, z, state)
        @JvmStatic fun fullyPassable(ctx: IPlayerContext, pos: BlockPos): Boolean {
            val state = ctx.world().getBlockState(pos)
            val fullyPassable = fullyPassableBlockState(state)
            if (fullyPassable === YES) return true
            if (fullyPassable === NO) return false
            return state.isPathfindable(PathComputationType.LAND)
        }
        @JvmStatic fun fullyPassablePosition(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean = state.isPathfindable(PathComputationType.LAND)
        @JvmStatic fun isReplaceable(x: Int, y: Int, z: Int, state: BlockState, bsi: BlockStateInterface): Boolean {
            val block = state.getBlock()
            if (block is AirBlock) return true
            if (block is SnowLayerBlock) {
                if (!bsi.worldContainsLoadedChunk(x, z)) return true
                return state.getValue(SnowLayerBlock.LAYERS) == 1
            }
            if (block === Blocks.LARGE_FERN || block === Blocks.TALL_GRASS) return true
            return state.canBeReplaced()
        }
        @JvmStatic fun isDoorPassable(state: BlockState, side: Direction): Boolean {
            val open = state.getValue(DoorBlock.OPEN)
            val closedFacing = state.getValue(HorizontalDirectionalBlock.FACING)
            val openFacing = if (state.getValue(DoorBlock.HINGE) === DoorHingeSide.LEFT) closedFacing.getClockWise() else closedFacing.getCounterClockWise()
            return side !== if (open) openFacing else closedFacing
        }
        @JvmStatic fun isGatePassable(ctx: IPlayerContext, gatePos: BlockPos, playerPos: BlockPos): Boolean {
            if (playerPos.equals(gatePos)) return false
            val state = BlockStateInterface.get(ctx, gatePos)
            if (state.getBlock() !is FenceGateBlock) return true
            return state.getValue(FenceGateBlock.OPEN)
        }
        @JvmStatic fun avoidWalkingInto(state: BlockState): Boolean {
            val block = state.getBlock()
            return !state.getFluidState().isEmpty() || (block === Blocks.MAGMA_BLOCK && !Baritone.settings().allowWalkOnMagmaBlocks.value) || block === Blocks.CACTUS || block === Blocks.SWEET_BERRY_BUSH || block is BaseFireBlock || block === Blocks.END_PORTAL || (block === Blocks.COBWEB && !NoWebModule.isEnabled()) || block === Blocks.BUBBLE_COLUMN
        }
        @JvmStatic fun canWalkOn(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            val canWalkOn = canWalkOnBlockState(state)
            if (canWalkOn === YES) return true
            if (canWalkOn === NO) return false
            return canWalkOnPosition(bsi, x, y, z, state)
        }
        @JvmStatic fun canWalkOnBlockState(state: BlockState): Ternary {
            val block = state.getBlock()
            if (isBlockNormalCube(state) && (block !== Blocks.MAGMA_BLOCK || Baritone.settings().allowWalkOnMagmaBlocks.value) && block !== Blocks.BUBBLE_COLUMN && block !== Blocks.HONEY_BLOCK) return YES
            if (block is AzaleaBlock) return YES
            if (block === Blocks.LADDER || (isClimbable(block) && Baritone.settings().allowVines.value)) return YES
            if (block === Blocks.FARMLAND || block === Blocks.DIRT_PATH || block === Blocks.SOUL_SAND) return YES
            if (block === Blocks.ENDER_CHEST || block === Blocks.CHEST || block === Blocks.TRAPPED_CHEST) return YES
            if (block === Blocks.GLASS || block is StainedGlassBlock) return YES
            if (block is StairBlock) return YES
            if (isWater(state) && !isWaterloggedSolidTop(state)) return MAYBE
            if (isLava(state) && Baritone.settings().assumeWalkOnLava.value) return MAYBE
            if (block is SlabBlock) {
                if (!Baritone.settings().allowWalkOnBottomSlab.value) {
                    if (state.getValue(SlabBlock.TYPE) !== SlabType.BOTTOM) return YES
                    return NO
                }
                return YES
            }
            return NO
        }
        @JvmStatic fun canWalkOnPosition(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            val block = state.getBlock()
            if (isWater(state)) {
                val upState = bsi.get0(x, y + 1, z)
                val up = upState.getBlock()
                if (up === Blocks.LILY_PAD || up is CarpetBlock) return true
                if (isFlowing(x, y, z, state, bsi) || upState.getFluidState().getType() === Fluids.FLOWING_WATER) return isWater(upState) && !Baritone.settings().assumeWalkOnWater.value
                return isWater(upState) xor Baritone.settings().assumeWalkOnWater.value
            }
            if (isLava(state) && !isFlowing(x, y, z, state, bsi) && Baritone.settings().assumeWalkOnLava.value) return true
            return false
        }
        @JvmStatic fun canWalkOn(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean = context.precomputedData.canWalkOn(context.bsi, x, y, z, state)
        @JvmStatic fun canWalkOn(context: CalculationContext, x: Int, y: Int, z: Int): Boolean = canWalkOn(context, x, y, z, context.get(x, y, z))
        @JvmStatic fun canWalkOn(ctx: IPlayerContext, pos: BetterBlockPos, state: BlockState): Boolean = canWalkOn(BlockStateInterface(ctx), pos.x, pos.y, pos.z, state)
        @JvmStatic fun canWalkOn(ctx: IPlayerContext, pos: BlockPos): Boolean = canWalkOn(BlockStateInterface(ctx), pos.getX(), pos.getY(), pos.getZ())
        @JvmStatic fun canWalkOn(ctx: IPlayerContext, pos: BetterBlockPos): Boolean = canWalkOn(BlockStateInterface(ctx), pos.x, pos.y, pos.z)
        @JvmStatic fun canWalkOn(bsi: BlockStateInterface, x: Int, y: Int, z: Int): Boolean = canWalkOn(bsi, x, y, z, bsi.get0(x, y, z))
        @JvmStatic fun hasFrostWalker(ctx: IPlayerContext): Boolean {
            for (slot in EquipmentSlot.values()) {
                val itemEnchantments = ctx.player().getItemBySlot(slot).getEnchantments()
                for (enchant in itemEnchantments.keySet()) {
                    if (enchant.`is`(Enchantments.FROST_WALKER) && enchant.value().matchingSlot(slot)) return true
                }
            }
            return false
        }
        @JvmStatic fun canUseFrostWalker(context: CalculationContext, state: BlockState): Boolean = context.frostWalker != 0 && state === FrostedIceBlock.meltsInto() && state.getValue(LiquidBlock.LEVEL) == 0
        @JvmStatic fun canUseFrostWalker(ctx: IPlayerContext, pos: BlockPos): Boolean {
            val hasFrostWalker = hasFrostWalker(ctx)
            val state = BlockStateInterface.get(ctx, pos)
            return hasFrostWalker && state === FrostedIceBlock.meltsInto() && state.getValue(LiquidBlock.LEVEL) == 0
        }
        @JvmStatic fun mustBeSolidToWalkOn(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            val block = state.getBlock()
            if (isClimbable(block)) return false
            if (!state.getFluidState().isEmpty()) {
                if (block is SlabBlock) {
                    if (state.getValue(SlabBlock.TYPE) !== SlabType.BOTTOM) return true
                } else if (block is StairBlock) {
                    if (state.getValue(StairBlock.HALF) === Half.TOP) return true
                    val shape = state.getValue(StairBlock.SHAPE)
                    if (shape === StairsShape.INNER_LEFT || shape === StairsShape.INNER_RIGHT) return true
                } else if (block is TrapDoorBlock) {
                    if (!state.getValue(TrapDoorBlock.OPEN) && state.getValue(TrapDoorBlock.HALF) === Half.TOP) return true
                } else if (block === Blocks.SCAFFOLDING) {
                    return true
                } else if (block is LeavesBlock) {
                    return true
                }
                if (context.assumeWalkOnWater) return false
                val blockAbove = context.getBlock(x, y + 1, z)
                if (blockAbove is LiquidBlock) return false
            }
            return true
        }
        @JvmStatic fun canPlaceAgainst(bsi: BlockStateInterface, x: Int, y: Int, z: Int): Boolean = canPlaceAgainst(bsi, x, y, z, bsi.get0(x, y, z))
        @JvmStatic fun canPlaceAgainst(context: CalculationContext, x: Int, y: Int, z: Int): Boolean = canPlaceAgainst(context, x, y, z, context.get(x, y, z))
        @JvmStatic fun canPlaceAgainst(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState): Boolean = context.bsi.worldBorder.canPlaceAt(x, z) && context.precomputedData.canPlaceAgainst(context.bsi, state)
        @JvmStatic fun canPlaceAgainst(bsi: BlockStateInterface, pos: BlockPos): Boolean = canPlaceAgainst(bsi, pos.getX(), pos.getY(), pos.getZ())
        @JvmStatic fun canPlaceAgainst(ctx: IPlayerContext, pos: BlockPos): Boolean = canPlaceAgainst(BlockStateInterface(ctx), pos)
        @JvmStatic fun canPlaceAgainst(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
            if (!bsi.worldBorder.canPlaceAt(x, z)) return false
            return isBlockNormalCube(state) || state.getBlock() === Blocks.GLASS || state.getBlock() is StainedGlassBlock
        }
        @JvmStatic fun isClimbable(block: Block): Boolean = block === Blocks.LADDER || block === Blocks.VINE || block === Blocks.WEEPING_VINES || block === Blocks.WEEPING_VINES_PLANT || block === Blocks.TWISTING_VINES || block === Blocks.TWISTING_VINES_PLANT
        @JvmStatic fun getMiningDurationTicks(context: CalculationContext, x: Int, y: Int, z: Int, includeFalling: Boolean): Double = getMiningDurationTicks(context, x, y, z, context.get(x, y, z), includeFalling)
        @JvmStatic fun getMiningDurationTicks(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState, includeFalling: Boolean): Double {
            val keys = if (includeFalling) context.miningKeysFalling else context.miningKeys
            if (keys == null || context.miningOwner !== Thread.currentThread()) return getMiningDurationTicks0(context, x, y, z, state, includeFalling)
            val key = ((x and 0x3FFFFFF).toLong() shl 38) or ((z and 0x3FFFFFF).toLong() shl 12) or ((y - context.minY) and 0xFFF).toLong()
            val slot = ((key * -7046029254386353131L) ushr (64 - CalculationContext.MINING_CACHE_BITS)).toInt()
            val vals = (if (includeFalling) context.miningValsFalling else context.miningVals)!!
            if (keys[slot] == key) return vals[slot]
            val result = getMiningDurationTicks0(context, x, y, z, state, includeFalling)
            keys[slot] = key
            vals[slot] = result
            return result
        }
        @JvmStatic fun getMiningDurationTicks0(context: CalculationContext, x: Int, y: Int, z: Int, state: BlockState, includeFalling: Boolean): Double {
            val block = state.getBlock()
            if (!canWalkThrough(context, x, y, z, state)) {
                if (!state.getFluidState().isEmpty()) return ActionCosts.COST_INF
                val mult = context.breakCostMultiplierAt(x, y, z, state)
                if (mult >= ActionCosts.COST_INF) return ActionCosts.COST_INF
                if (avoidBreaking(context, x, y, z, state)) return ActionCosts.COST_INF
                val strVsBlock = context.toolSet.getStrVsBlock(state)
                if (strVsBlock <= 0) return ActionCosts.COST_INF
                var result = 1 / strVsBlock
                result += context.breakBlockAdditionalCost
                result *= mult
                if (includeFalling) {
                    val above = context.get(x, y + 1, z)
                    if (above.getBlock() is FallingBlock) result += getMiningDurationTicks(context, x, y + 1, z, above, true)
                }
                return result
            }
            return 0.0
        }
        @JvmStatic fun isBottomSlab(state: BlockState): Boolean = state.getBlock() is SlabBlock && state.getValue(SlabBlock.TYPE) === SlabType.BOTTOM
        @JvmStatic fun switchToBestToolFor(ctx: IPlayerContext, b: BlockState) { switchToBestToolFor(ctx, b, ToolSet(ctx.player()), BaritoneAPI.getSettings().preferSilkTouch.value) }
        @JvmStatic fun switchToBestToolFor(ctx: IPlayerContext, b: BlockState, ts: ToolSet, preferSilkTouch: Boolean) {
            if (Baritone.settings().autoTool.value && !Baritone.settings().assumeExternalAutoTool.value) ctx.player().getInventory().setSelectedSlot(ts.getBestSlot(b.getBlock(), preferSilkTouch))
        }
        @JvmStatic fun moveTowards(ctx: IPlayerContext, state: MovementState, pos: BlockPos) {
            state.setTarget(MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(pos), ctx.playerRotations()).withPitch(ctx.playerRotations().getPitch()), false)).setInput(Input.MOVE_FORWARD, true)
        }
        @JvmStatic fun moveTowardsWithoutRotation(ctx: IPlayerContext, state: MovementState, idealYaw: Float) {
            MovementOption.getOptions(Mth.sin((ctx.playerRotations().getYaw() * RotationUtils.DEG_TO_RAD_F).toDouble()), Mth.cos((ctx.playerRotations().getYaw() * RotationUtils.DEG_TO_RAD_F).toDouble()), Baritone.settings().allowSprint.value)
                .min(Comparator.comparing<MovementOption, Float> { option -> option.distanceToSq(Mth.sin((idealYaw * RotationUtils.DEG_TO_RAD_F).toDouble()), Mth.cos((idealYaw * RotationUtils.DEG_TO_RAD_F).toDouble())) })
                .ifPresent { selection -> selection.setInputs(state) }
        }
        @JvmStatic fun moveTowardsWithoutRotation(ctx: IPlayerContext, state: MovementState, dest: BlockPos) {
            val idealYaw = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(dest), ctx.playerRotations()).getYaw()
            moveTowardsWithoutRotation(ctx, state, idealYaw)
        }
        @JvmStatic fun moveTowardsWithSlightRotation(ctx: IPlayerContext, state: MovementState, dest: BlockPos) {
            val idealYaw = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(dest), ctx.playerRotations()).getYaw()
            val distance = Rotation.yawDistanceFromOffset(ctx.playerRotations().getYaw(), idealYaw) % 45f
            val newYaw = if (distance > 0f) { if (distance > 22.5f) distance - 45f else distance } else { if (distance < -22.5f) distance + 45f else distance }
            state.setTarget(MovementTarget(Rotation(ctx.playerRotations().getYaw() - newYaw, ctx.playerRotations().getPitch()), true))
            moveTowardsWithoutRotation(ctx, state, idealYaw)
        }
        @JvmStatic fun isWater(state: BlockState): Boolean {
            val f = state.getFluidState().getType()
            return f === Fluids.WATER || f === Fluids.FLOWING_WATER
        }
        @JvmStatic fun isWater(ctx: IPlayerContext, bp: BlockPos): Boolean = isWater(BlockStateInterface.get(ctx, bp))
        @JvmStatic fun isWaterloggedSolidTop(state: BlockState): Boolean = state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED) && state.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP)
        @JvmStatic fun isLava(state: BlockState): Boolean {
            val f = state.getFluidState().getType()
            return f === Fluids.LAVA || f === Fluids.FLOWING_LAVA
        }
        @JvmStatic fun isLiquid(ctx: IPlayerContext, p: BlockPos): Boolean = isLiquid(BlockStateInterface.get(ctx, p))
        @JvmStatic fun isLiquid(blockState: BlockState): Boolean = !blockState.getFluidState().isEmpty()
        @JvmStatic fun possiblyFlowing(state: BlockState): Boolean {
            val fluidState = state.getFluidState()
            return fluidState.getType() is FlowingFluid && fluidState.getType().getAmount(fluidState) != 8
        }
        @JvmStatic fun isFlowing(x: Int, y: Int, z: Int, state: BlockState, bsi: BlockStateInterface): Boolean {
            val fluidState = state.getFluidState()
            if (fluidState.getType() !is FlowingFluid) return false
            if (fluidState.getType().getAmount(fluidState) != 8) return true
            return possiblyFlowing(bsi.get0(x + 1, y, z)) || possiblyFlowing(bsi.get0(x - 1, y, z)) || possiblyFlowing(bsi.get0(x, y, z + 1)) || possiblyFlowing(bsi.get0(x, y, z - 1))
        }
        @Suppress("NULL_FOR_NONNULL_TYPE")
        @JvmStatic fun isBlockNormalCube(state: BlockState): Boolean {
            val block = state.getBlock()
            if (block is BambooStalkBlock || block is MovingPistonBlock || block is ScaffoldingBlock || block is ShulkerBoxBlock || block is PointedDripstoneBlock || block is AmethystClusterBlock) return false
            try { return Block.isShapeFullBlock(state.getCollisionShape(null, null)) } catch (ignored: Exception) {}
            return false
        }
        @JvmStatic fun openDoors(ctx: IPlayerContext, state: MovementState, from: BetterBlockPos, to: BetterBlockPos): Boolean {
            val direction = java.util.Arrays.stream(Direction.values()).filter { d -> from.relative(d).equals(to) }.findFirst().get()
            for (pos in arrayOf(from, to, from.above(), to.above())) {
                val side = if (pos.equals(to) || pos.equals(to.above())) direction else direction.getOpposite()
                val door = BlockStateInterface.get(ctx, pos)
                if (DoorBlock.isWoodenDoor(door) && !isDoorPassable(door, side)) {
                    state.setTarget(MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.calculateBlockCenter(ctx.world(), pos), ctx.playerRotations()), true)).setInput(Input.CLICK_RIGHT, true)
                    return false
                }
            }
            return true
        }
        @JvmStatic fun attemptToPlaceABlock(state: MovementState, baritone: IBaritone, placeAt: BlockPos, preferDown: Boolean, wouldSneak: Boolean): PlaceResult {
            val ctx = baritone.getPlayerContext()
            val direct = RotationUtils.reachable(ctx, placeAt, wouldSneak)
            var found = false
            if (direct.isPresent) { state.setTarget(MovementTarget(direct.get(), true)); found = true }
            var i = 0
            while (i < 5) {
                val against1 = placeAt.relative(Movement.HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP[i])
                if (canPlaceAgainst(ctx, against1)) {
                    if (!(baritone as Baritone).getInventoryBehavior().selectThrowawayForLocation(false, placeAt.getX(), placeAt.getY(), placeAt.getZ()) && !ScaffoldModule.selectBlockSlot(false)) {
                        Helper.HELPER.logDebug("bb pls get me some blocks. dirt, netherrack, cobble")
                        state.setStatus(MovementStatus.UNREACHABLE)
                        return PlaceResult.NO_OPTION
                    }
                    val faceX = (placeAt.getX() + against1.getX() + 1.0) * 0.5
                    val faceY = (placeAt.getY() + against1.getY() + 0.5) * 0.5
                    val faceZ = (placeAt.getZ() + against1.getZ() + 1.0) * 0.5
                    val place = RotationUtils.calcRotationFromVec3d(if (wouldSneak) RayTraceUtils.inferSneakingEyePosition(ctx.player()) else ctx.playerHead(), Vec3(faceX, faceY, faceZ), ctx.playerRotations())
                    val actual = baritone.getLookBehavior().getAimProcessor().peekRotation(place)
                    val res = RayTraceUtils.rayTraceTowards(ctx.player(), actual, ctx.playerController().getBlockReachDistance(), wouldSneak)
                    if (res != null && res.getType() === HitResult.Type.BLOCK && (res as BlockHitResult).getBlockPos().equals(against1) && res.getBlockPos().relative(res.getDirection()).equals(placeAt)) {
                        state.setTarget(MovementTarget(place, true))
                        found = true
                        if (!preferDown) break
                    }
                }
                i++
            }
            if (ctx.getSelectedBlock().isPresent) {
                val selectedBlock = ctx.getSelectedBlock().get()
                val side = (ctx.objectMouseOver() as BlockHitResult).getDirection()
                if (selectedBlock.equals(placeAt) || (canPlaceAgainst(ctx, selectedBlock) && selectedBlock.relative(side).equals(placeAt))) {
                    if (wouldSneak) state.setInput(Input.SNEAK, true)
                    if (!(baritone as Baritone).getInventoryBehavior().selectThrowawayForLocation(true, placeAt.getX(), placeAt.getY(), placeAt.getZ())) ScaffoldModule.selectBlockSlot(true)
                    return PlaceResult.READY_TO_PLACE
                }
            }
            if (found) {
                if (wouldSneak) state.setInput(Input.SNEAK, true)
                if (!(baritone as Baritone).getInventoryBehavior().selectThrowawayForLocation(true, placeAt.getX(), placeAt.getY(), placeAt.getZ())) ScaffoldModule.selectBlockSlot(true)
                return PlaceResult.ATTEMPTING
            }
            return PlaceResult.NO_OPTION
        }
        @JvmStatic fun isTransparent(b: Block): Boolean = b is AirBlock || b === Blocks.LAVA || b === Blocks.WATER
        @JvmStatic fun steppingOnBlocks(ctx: IPlayerContext): List<BetterBlockPos> {
            val blocks = ArrayList<BetterBlockPos>()
            var x: Byte = -1
            while (x <= 1) {
                var z: Byte = -1
                while (z <= 1) {
                    if (ctx.player().getBoundingBox().intersects(Vec3.atLowerCornerOf(ctx.player().blockPosition()).add(x.toDouble(), 0.0, z.toDouble()), Vec3.atLowerCornerOf(ctx.player().blockPosition()).add((x + 1).toDouble(), 1.0, (z + 1).toDouble()))) blocks.add(BetterBlockPos(ctx.player().getBlockX() + x, ctx.player().getBlockY() - 1, ctx.player().getBlockZ() + z))
                    z++
                }
                x++
            }
            return blocks
        }
    }
}
