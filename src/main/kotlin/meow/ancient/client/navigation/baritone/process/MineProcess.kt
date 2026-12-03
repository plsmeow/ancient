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
import meow.ancient.client.navigation.baritone.api.pathing.goals.*
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.api.process.IMineProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FallingBlock
import net.minecraft.world.level.block.state.BlockState
import java.util.*
import java.util.stream.Collectors

class MineProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), IMineProcess {

    private var filter: BlockOptionalMetaLookup? = null
    private var knownOreLocations: MutableList<BlockPos>? = null
    private var blacklist: MutableList<BlockPos>? = null
    private var anticipatedDrops: MutableMap<BlockPos, Long>? = null
    private var branchPoint: BlockPos? = null
    private var branchPointRunaway: GoalRunAway? = null
    private var desiredQuantity: Int = 0
    private var tickCount: Int = 0

    public override fun isActive(): Boolean {
        return filter != null
    }

    public override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand? {
        if (desiredQuantity > 0) {
            val curr: Int = ctx.player().getInventory().getNonEquipmentItems().stream()
                .filter { stack: ItemStack -> filter!!.has(stack) }
                .mapToInt(ItemStack::getCount)
                .sum()
            if (curr >= desiredQuantity) {
                logDirect("Have " + curr + " valid items")
                cancel()
                return null
            }
        }
        if (calcFailed) {
            if (!knownOreLocations!!.isEmpty() && Baritone.settings().blacklistClosestOnFailure.value) {
                logDirect("Unable to find any path to " + filter + ", blacklisting presumably unreachable closest instance...")
                if (Baritone.settings().notificationOnMineFail.value) {
                    logNotification(
                        "Unable to find any path to " + filter + ", blacklisting presumably unreachable closest instance...",
                        true
                    )
                }
                knownOreLocations!!.stream()
                    .min(Comparator.comparingDouble<BlockPos>(ctx.playerFeet()::distSqr))
                    .ifPresent(blacklist!!::add)
                knownOreLocations!!.removeIf(blacklist!!::contains)
            } else {
                logDirect("Unable to find any path to " + filter + ", canceling mine")
                if (Baritone.settings().notificationOnMineFail.value) {
                    logNotification("Unable to find any path to " + filter + ", canceling mine", true)
                }
                cancel()
                return null
            }
        }

        updateLoucaSystem()
        val mineGoalUpdateInterval: Int = Baritone.settings().mineGoalUpdateInterval.value
        val curr: MutableList<BlockPos> = ArrayList(knownOreLocations!!)
        if (mineGoalUpdateInterval != 0 &&
            tickCount++ % mineGoalUpdateInterval == 0 &&
            !Baritone.settings().legitMine.value
        ) {
            val context = CalculationContext(baritone, true)
            Baritone.getExecutor().execute { rescan(curr, context) }
        }
        if (Baritone.settings().legitMine.value) {
            if (!addNearby()) {
                cancel()
                return null
            }
        }
        val shaft: Optional<BlockPos> = curr.stream()
            .filter { pos: BlockPos ->
                pos.getX() == ctx.playerFeet().getX() && pos.getZ() == ctx.playerFeet().getZ()
            }
            .filter { pos: BlockPos -> pos.getY() >= ctx.playerFeet().getY() }
            .filter { pos: BlockPos -> BlockStateInterface.get(ctx, pos).getBlock() !is AirBlock }
            .min(Comparator.comparingDouble<BlockPos>(ctx.playerFeet().above()::distSqr))
        baritone.getInputOverrideHandler().clearAllKeys()
        if (shaft.isPresent() && ctx.player().onGround()) {
            val pos: BlockPos = shaft.get()
            val state: BlockState = baritone.bsi!!.get0(pos)
            if (!MovementHelper.avoidBreaking(baritone.bsi!!, pos.getX(), pos.getY(), pos.getZ(), state)) {
                val rot: Optional<Rotation> = RotationUtils.reachable(ctx, pos)
                if (rot.isPresent() && isSafeToCancel) {
                    baritone.getLookBehavior().updateTarget(rot.get(), true)
                    MovementHelper.switchToBestToolFor(ctx, ctx.world().getBlockState(pos))
                    if (ctx.isLookingAt(pos) || ctx.playerRotations().isReallyCloseTo(rot.get())) {
                        baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_LEFT, true)
                    }
                    return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                }
            }
        }
        val command: PathingCommand? = updateGoal()
        if (command == null) {
            cancel()
            return null
        }
        return command
    }

    private fun updateLoucaSystem() {
        val copy: MutableMap<BlockPos, Long> = HashMap(anticipatedDrops!!)
        ctx.getSelectedBlock().ifPresent { pos: BlockPos ->
            if (knownOreLocations!!.contains(pos)) {
                copy.put(
                    pos,
                    System.currentTimeMillis() + Baritone.settings().mineDropLoiterDurationMSThanksLouca.value
                )
            }
        }
        for (pos: BlockPos in anticipatedDrops!!.keys) {
            if (copy[pos]!! < System.currentTimeMillis()) {
                copy.remove(pos)
            }
        }
        anticipatedDrops = copy
    }

    public override fun onLostControl() {
        mine(0, null as BlockOptionalMetaLookup?)
    }

    public override fun displayName0(): String {
        return "Mine " + filter
    }

    @Suppress("UNCHECKED_CAST")
    private fun updateGoal(): PathingCommand? {
        val filter: BlockOptionalMetaLookup? = filterFilter()
        if (filter == null) {
            return null
        }

        val legit: Boolean = Baritone.settings().legitMine.value
        val locs: MutableList<BlockPos> = knownOreLocations!!
        if (!locs.isEmpty()) {
            val context = CalculationContext(baritone)
            val locs2: MutableList<BlockPos> = prune(
                context,
                ArrayList(locs),
                filter,
                Baritone.settings().mineMaxOreLocationsCount.value,
                blacklist!!,
                droppedItemsScan()
            )
            val goal: Goal = GoalComposite(
                (locs2.stream()
                    .map { loc: BlockPos -> coalesce(loc, locs2, context) }
                    .toArray { size: Int -> arrayOfNulls<Goal>(size) } as Array<Goal>)
            )
            knownOreLocations = locs2
            return PathingCommand(
                goal,
                if (legit) {
                    PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH
                } else {
                    PathingCommandType.REVALIDATE_GOAL_AND_PATH
                }
            )
        }
        if (!legit && !Baritone.settings().exploreForBlocks.value) {
            return null
        }
        val y: Int = Baritone.settings().legitMineYLevel.value
        if (branchPoint == null) {
            branchPoint = ctx.playerFeet()
        }
        if (branchPointRunaway == null) {
            branchPointRunaway = object : GoalRunAway(
                1.0,
                y,
                *(arrayOf(branchPoint) as Array<BlockPos>)
            ) {
                override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
                    return false
                }

                override fun heuristic(): Double {
                    return Double.NEGATIVE_INFINITY
                }
            }
        }
        return PathingCommand(branchPointRunaway, PathingCommandType.REVALIDATE_GOAL_AND_PATH)
    }

    private fun rescan(already: MutableList<BlockPos>, context: CalculationContext) {
        val filter: BlockOptionalMetaLookup? = filterFilter()
        if (filter == null) {
            return
        }
        if (Baritone.settings().legitMine.value) {
            return
        }
        val dropped: MutableList<BlockPos> = droppedItemsScan()
        val locs: MutableList<BlockPos> = searchWorld(
            context,
            filter,
            Baritone.settings().mineMaxOreLocationsCount.value,
            already,
            blacklist!!,
            dropped
        )
        locs.addAll(dropped)
        if (locs.isEmpty() && !Baritone.settings().exploreForBlocks.value) {
            logDirect("No locations for " + filter + " known, cancelling")
            if (Baritone.settings().notificationOnMineFail.value) {
                logNotification("No locations for " + filter + " known, cancelling", true)
            }
            cancel()
            return
        }
        knownOreLocations = locs
    }

    private fun internalMiningGoal(
        pos: BlockPos,
        context: CalculationContext,
        locs: MutableList<BlockPos>
    ): Boolean {
        if (locs.contains(pos)) {
            return true
        }
        val state: BlockState = context.bsi.get0(pos)
        if (Baritone.settings().internalMiningAirException.value && state.getBlock() is AirBlock) {
            return true
        }
        return filter!!.has(state) && plausibleToBreak(context, pos)
    }

    private fun coalesce(
        loc: BlockPos,
        locs: MutableList<BlockPos>,
        context: CalculationContext
    ): Goal {
        val assumeVerticalShaftMine: Boolean = baritone.bsi!!.get0(loc.above()).getBlock() !is FallingBlock
        if (!Baritone.settings().forceInternalMining.value) {
            if (assumeVerticalShaftMine) {
                return GoalThreeBlocks(loc)
            } else {
                return GoalTwoBlocks(loc)
            }
        }
        val upwardGoal: Boolean = internalMiningGoal(loc.above(), context, locs)
        val downwardGoal: Boolean = internalMiningGoal(loc.below(), context, locs)
        val doubleDownwardGoal: Boolean = internalMiningGoal(loc.below(2), context, locs)
        if (upwardGoal == downwardGoal) {
            if (doubleDownwardGoal && assumeVerticalShaftMine) {
                return GoalThreeBlocks(loc)
            } else {
                return GoalTwoBlocks(loc)
            }
        }
        if (upwardGoal) {
            return GoalBlock(loc)
        }
        if (doubleDownwardGoal && assumeVerticalShaftMine) {
            return GoalTwoBlocks(loc.below())
        }
        return GoalBlock(loc.below())
    }

    private open class GoalThreeBlocks(pos: BlockPos) : GoalTwoBlocks(pos) {

        override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
            return x == this.x &&
                (y == this.y || y == this.y - 1 || y == this.y - 2) &&
                z == this.z
        }

        override fun heuristic(x: Int, y: Int, z: Int): Double {
            val xDiff: Int = x - this.x
            val yDiff: Int = y - this.y
            val zDiff: Int = z - this.z
            return GoalBlock.calculate(
                xDiff.toDouble(),
                if (yDiff < -1) yDiff + 2 else if (yDiff == -1) 0 else yDiff,
                zDiff.toDouble()
            )
        }

        override fun equals(o: Any?): Boolean {
            return super.equals(o)
        }

        override fun hashCode(): Int {
            return super.hashCode() * 393857768
        }

        override fun toString(): String {
            return String.format(
                "GoalThreeBlocks{x=%s,y=%s,z=%s}",
                SettingsUtil.maybeCensor(x),
                SettingsUtil.maybeCensor(y),
                SettingsUtil.maybeCensor(z)
            )
        }
    }

    open fun droppedItemsScan(): MutableList<BlockPos> {
        if (!Baritone.settings().mineScanDroppedItems.value) {
            return Collections.emptyList()
        }
        val ret: MutableList<BlockPos> = ArrayList()
        for (entity: Entity in (ctx.world() as ClientLevel).entitiesForRendering()) {
            if (entity is ItemEntity) {
                val ei: ItemEntity = entity
                if (filter!!.has(ei.getItem())) {
                    ret.add(entity.blockPosition())
                }
            }
        }
        ret.addAll(anticipatedDrops!!.keys)
        return ret
    }

    private fun addNearby(): Boolean {
        val dropped: MutableList<BlockPos> = droppedItemsScan()
        knownOreLocations!!.addAll(dropped)
        val playerFeet: BlockPos = ctx.playerFeet()
        val bsi = BlockStateInterface(ctx)

        val filter: BlockOptionalMetaLookup? = filterFilter()
        if (filter == null) {
            return false
        }

        val searchDist: Int = 10
        val fakedBlockReachDistance: Double = 20.0
        val alreadyKnown = LongOpenHashSet()
        for (known: BlockPos in knownOreLocations!!) {
            alreadyKnown.add(known.asLong())
        }
        var x: Int = playerFeet.getX() - searchDist
        while (x <= playerFeet.getX() + searchDist) {
            var y: Int = playerFeet.getY() - searchDist
            while (y <= playerFeet.getY() + searchDist) {
                var z: Int = playerFeet.getZ() - searchDist
                while (z <= playerFeet.getZ() + searchDist) {
                    if (filter.has(bsi.get0(x, y, z)) &&
                        !alreadyKnown.contains(BlockPos.asLong(x, y, z))
                    ) {
                        val pos = BlockPos(x, y, z)
                        if ((Baritone.settings().legitMineIncludeDiagonals.value &&
                                knownOreLocations!!.stream().anyMatch { ore: BlockPos ->
                                    ore.distSqr(pos) <= 2.0
                                }) ||
                            RotationUtils.reachable(ctx, pos, fakedBlockReachDistance).isPresent()
                        ) {
                            knownOreLocations!!.add(pos)
                        }
                    }
                    z++
                }
                y++
            }
            x++
        }
        knownOreLocations = prune(
            CalculationContext(baritone),
            knownOreLocations!!,
            filter,
            Baritone.settings().mineMaxOreLocationsCount.value,
            blacklist!!,
            dropped
        )
        return true
    }

    public override fun mineByName(quantity: Int, vararg blocks: String) {
        mine(quantity, BlockOptionalMetaLookup(*blocks))
    }

    public override fun mine(quantity: Int, filter: BlockOptionalMetaLookup?) {
        this.filter = filter
        if (this.filterFilter() == null) {
            this.filter = null
        }
        this.desiredQuantity = quantity
        this.knownOreLocations = ArrayList()
        this.blacklist = ArrayList()
        this.branchPoint = null
        this.branchPointRunaway = null
        this.anticipatedDrops = HashMap()
        if (filter != null) {
            rescan(ArrayList(), CalculationContext(baritone))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun filterFilter(): BlockOptionalMetaLookup? {
        if (this.filter == null) {
            return null
        }
        if (!Baritone.settings().allowBreak.value) {
            val f = BlockOptionalMetaLookup(
                *(this.filter!!.blocks()
                    .stream()
                    .filter { e: BlockOptionalMeta ->
                        Baritone.settings().allowBreakAnyway.value.contains(e.getBlock())
                    }
                    .toArray { size: Int ->
                        arrayOfNulls<BlockOptionalMeta>(size)
                    } as Array<BlockOptionalMeta>)
            )
            if (f.blocks().isEmpty()) {
                logDirect("Unable to mine when allowBreak is false and target block is not in allowBreakAnyway!")
                return null
            }
            return f
        }
        return filter
    }

    companion object {

        @JvmStatic
        fun searchWorld(
            ctx: CalculationContext,
            filter: BlockOptionalMetaLookup,
            max: Int,
            alreadyKnown: MutableList<BlockPos>,
            blacklist: MutableList<BlockPos>,
            dropped: MutableList<BlockPos>
        ): MutableList<BlockPos> {
            var locs: MutableList<BlockPos> = ArrayList()
            val untracked: MutableList<Block> = ArrayList()
            for (bom: BlockOptionalMeta in filter.blocks()) {
                val block: Block = bom.getBlock()
                if (CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.contains(block)) {
                    val pf: BetterBlockPos = ctx.baritone.getPlayerContext().playerFeet()

                    locs.addAll(
                        ctx.worldData!!.getCachedWorld().getLocationsOf(
                            BlockUtils.blockToString(block),
                            Baritone.settings().maxCachedWorldScanCount.value,
                            pf.getX(),
                            pf.getZ(),
                            2
                        )
                    )
                } else {
                    untracked.add(block)
                }
            }

            locs = prune(ctx, locs, filter, max, blacklist, dropped)

            if (!untracked.isEmpty() ||
                (Baritone.settings().extendCacheOnThreshold.value && locs.size < max)
            ) {
                locs.addAll(
                    BaritoneAPI.getProvider().getWorldScanner().scanChunkRadius(
                        ctx.getBaritone().getPlayerContext(),
                        filter,
                        max,
                        10,
                        32
                    )
                )
            }

            locs.addAll(alreadyKnown)

            return prune(ctx, locs, filter, max, blacklist, dropped)
        }

        @JvmStatic
        private fun prune(
            ctx: CalculationContext,
            locs2: MutableList<BlockPos>,
            filter: BlockOptionalMetaLookup,
            max: Int,
            blacklist: MutableList<BlockPos>,
            dropped: MutableList<BlockPos>
        ): MutableList<BlockPos> {
            dropped.removeIf { drop: BlockPos ->
                for (pos: BlockPos in locs2) {
                    if (pos.distSqr(drop) <= 9.0 &&
                        filter.has(ctx.get(pos.getX(), pos.getY(), pos.getZ())) &&
                        MineProcess.plausibleToBreak(ctx, pos)
                    ) {
                        return@removeIf true
                    }
                }
                false
            }
            val locs: MutableList<BlockPos> = locs2
                .stream()
                .distinct()
                .filter { pos: BlockPos ->
                    !ctx.bsi.worldContainsLoadedChunk(pos.getX(), pos.getZ()) ||
                        filter.has(ctx.get(pos.getX(), pos.getY(), pos.getZ())) ||
                        dropped.contains(pos)
                }
                .filter { pos: BlockPos -> MineProcess.plausibleToBreak(ctx, pos) }
                .filter { pos: BlockPos ->
                    if (Baritone.settings().allowOnlyExposedOres.value) {
                        isNextToAir(ctx, pos)
                    } else {
                        true
                    }
                }
                .filter { pos: BlockPos ->
                    pos.getY() >= Baritone.settings().minYLevelWhileMining.value +
                        ctx.world.dimensionType().minY()
                }
                .filter { pos: BlockPos ->
                    pos.getY() <= Baritone.settings().maxYLevelWhileMining.value
                }
                .filter { pos: BlockPos -> !blacklist.contains(pos) }
                .sorted(
                    Comparator.comparingDouble<BlockPos>(
                        ctx.getBaritone().getPlayerContext().player().blockPosition()::distSqr
                    )
                )
                .collect(Collectors.toList())

            if (locs.size > max) {
                return locs.subList(0, max)
            }
            return locs
        }

        @JvmStatic
        fun isNextToAir(ctx: CalculationContext, pos: BlockPos): Boolean {
            val radius: Int = Baritone.settings().allowOnlyExposedOresDistance.value
            var dx: Int = -radius
            while (dx <= radius) {
                var dy: Int = -radius
                while (dy <= radius) {
                    var dz: Int = -radius
                    while (dz <= radius) {
                        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) <= radius &&
                            MovementHelper.isTransparent(
                                ctx.getBlock(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz)
                            )
                        ) {
                            return true
                        }
                        dz++
                    }
                    dy++
                }
                dx++
            }
            return false
        }

        @JvmStatic
        fun plausibleToBreak(ctx: CalculationContext, pos: BlockPos): Boolean {
            val state: BlockState = ctx.bsi.get0(pos)
            if (MovementHelper.getMiningDurationTicks(
                    ctx,
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    state,
                    true
                ) >= ActionCosts.COST_INF
            ) {
                return false
            }
            if (MovementHelper.avoidBreaking(ctx.bsi, pos.getX(), pos.getY(), pos.getZ(), state)) {
                return false
            }

            return !(ctx.bsi.get0(pos.above()).getBlock() === Blocks.BEDROCK &&
                ctx.bsi.get0(pos.below()).getBlock() === Blocks.BEDROCK)
        }
    }
}