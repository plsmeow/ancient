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
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalGetToBlock
import meow.ancient.client.navigation.baritone.api.process.IBuilderProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.schematic.*
import meow.ancient.client.navigation.baritone.api.schematic.format.ISchematicFormat
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.PathingCommandContext
import meow.ancient.client.navigation.baritone.utils.schematic.MapArtSchematic
import meow.ancient.client.navigation.baritone.utils.schematic.SchematicSystem
import meow.ancient.client.navigation.baritone.utils.schematic.SelectionSchematic
import meow.ancient.client.navigation.baritone.utils.schematic.litematica.LitematicaHelper
import meow.ancient.client.navigation.baritone.utils.schematic.schematica.SchematicaHelper
import com.google.common.collect.ImmutableSet
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.*
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.VoxelShape
import java.io.File
import java.io.FileInputStream
import java.util.*
import java.util.stream.Collectors
import java.util.stream.Stream
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF

@JvmSuppressWildcards
class BuilderProcess : BaritoneProcessHelper, IBuilderProcess {

    private var incorrectPositions: HashSet<BetterBlockPos>? = null
    private var observedCompleted: LongOpenHashSet? = null
    private var name: String? = null
    private var realSchematic: ISchematic? = null
    private var schematic: ISchematic? = null
    private var origin: Vec3i? = null
    private var ticks: Int = 0
    private var paused: Boolean = false
    private var layer: Int = 0
    private var numRepeats: Int = 0
    private var approxPlaceable: List<BlockState>? = null

    @JvmField
    var stopAtHeight: Int = 0

    constructor(baritone: Baritone) : super(baritone)

    override fun build(name: String, schematic: ISchematic, origin: Vec3i) {
        this.name = name
        this.schematic = schematic
        this.realSchematic = null
        val buildingSelectionSchematic = schematic is SelectionSchematic
        if (!Baritone.settings().buildSubstitutes.value.isEmpty()) {
            this.schematic = SubstituteSchematic(
                this.schematic!!,
                Baritone.settings().buildSubstitutes.value
            )
        }
        if (Baritone.settings().buildSchematicMirror.value !== net.minecraft.world.level.block.Mirror.NONE) {
            this.schematic = MirroredSchematic(
                this.schematic!!,
                Baritone.settings().buildSchematicMirror.value
            )
        }
        if (Baritone.settings().buildSchematicRotation.value !== net.minecraft.world.level.block.Rotation.NONE) {
            this.schematic = RotatedSchematic(
                this.schematic!!,
                Baritone.settings().buildSchematicRotation.value
            )
        }
        this.schematic = object : MaskSchematic(this@BuilderProcess.schematic!!) {
            override fun partOfMask(x: Int, y: Int, z: Int, current: BlockState?): Boolean {
                return !Baritone.settings().buildSkipBlocks.value.contains(
                    this.desiredState(x, y, z, current, Collections.emptyList())!!.getBlock()
                )
            }
        }
        var x = origin.getX()
        var y = origin.getY()
        var z = origin.getZ()
        if (Baritone.settings().schematicOrientationX.value) {
            x += schematic.widthX()
        }
        if (Baritone.settings().schematicOrientationY.value) {
            y += schematic.heightY()
        }
        if (Baritone.settings().schematicOrientationZ.value) {
            z += schematic.lengthZ()
        }
        this.origin = Vec3i(x, y, z)
        this.paused = false
        this.layer = Baritone.settings().startAtLayer.value
        this.stopAtHeight = schematic.heightY()
        if (Baritone.settings().buildOnlySelection.value && buildingSelectionSchematic) {
            if (baritone.getSelectionManager().getSelections().isEmpty()) {
                logDirect("Poor little kitten forgot to set a selection while BuildOnlySelection is true")
                this.stopAtHeight = 0
            } else if (Baritone.settings().buildInLayers.value) {
                val minim: OptionalInt = Stream.of(*baritone.getSelectionManager().getSelections())
                    .mapToInt { sel -> sel.min().getY() }
                    .min()
                val maxim: OptionalInt = Stream.of(*baritone.getSelectionManager().getSelections())
                    .mapToInt { sel -> sel.max().getY() }
                    .max()
                if (minim.isPresent && maxim.isPresent) {
                    val startAtHeight = if (Baritone.settings().layerOrder.value) {
                        y + schematic.heightY() - maxim.asInt
                    } else {
                        minim.asInt - y
                    }
                    this.stopAtHeight = (if (Baritone.settings().layerOrder.value) {
                        y + schematic.heightY() - minim.asInt
                    } else {
                        maxim.asInt - y
                    }) + 1
                    this.layer = Math.max(
                        this.layer,
                        startAtHeight / Baritone.settings().layerHeight.value
                    )
                    logDebug(String.format("Schematic starts at y=%s with height %s", y, schematic.heightY()))
                    logDebug(String.format("Selection starts at y=%s and ends at y=%s", minim.asInt, maxim.asInt))
                    logDebug(String.format("Considering relevant height %s - %s", startAtHeight, this.stopAtHeight))
                }
            }
        }

        this.numRepeats = 0
        this.observedCompleted = LongOpenHashSet()
        this.incorrectPositions = null
    }

    override fun resume() {
        paused = false
    }

    override fun pause() {
        paused = true
    }

    override fun isPaused(): Boolean {
        return paused
    }

    override fun build(name: String, schematic: File, origin: Vec3i): Boolean {
        val format: Optional<ISchematicFormat> = SchematicSystem.INSTANCE.getByFile(schematic)
        if (!format.isPresent) {
            return false
        }
        val parsed: IStaticSchematic
        try {
            parsed = format.get().parse(FileInputStream(schematic))
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
        val schem: ISchematic = applyMapArtAndSelection(origin, parsed)
        build(name, schem, origin)
        return true
    }

    private fun applyMapArtAndSelection(origin: Vec3i, parsed: IStaticSchematic): ISchematic {
        var schematic: ISchematic = parsed
        if (Baritone.settings().mapArtMode.value) {
            schematic = MapArtSchematic(parsed)
        }
        if (Baritone.settings().buildOnlySelection.value) {
            schematic = SelectionSchematic(
                schematic,
                origin,
                baritone.getSelectionManager().getSelections()
            )
        }
        return schematic
    }

    override fun buildOpenSchematic() {
        if (SchematicaHelper.isSchematicaPresent()) {
            val schematic: Optional<Pair<IStaticSchematic, BlockPos>> = SchematicaHelper.getOpenSchematic()
            if (schematic.isPresent) {
                val raw: IStaticSchematic = schematic.get().first()
                val origin: BlockPos = schematic.get().second()
                val schem: ISchematic = applyMapArtAndSelection(origin, raw)
                this.build(raw.toString(), schem, origin)
            } else {
                logDirect("No schematic currently open")
            }
        } else {
            logDirect("Schematica is not present")
        }
    }

    override fun buildOpenLitematic(i: Int) {
        if (LitematicaHelper.isLitematicaPresent()) {
            if (LitematicaHelper.hasLoadedSchematic(i)) {
                val schematic: Pair<IStaticSchematic, Vec3i> = LitematicaHelper.getSchematic(i)
                val correctedOrigin: Vec3i = schematic.second()
                val schematic2: ISchematic = applyMapArtAndSelection(correctedOrigin, schematic.first())
                build(schematic.first().toString(), schematic2, correctedOrigin)
            } else {
                logDirect(String.format("List of placements has no entry %s", i + 1))
            }
        } else {
            logDirect("Litematica is not present")
        }
    }

    override fun clearArea(corner1: BlockPos, corner2: BlockPos) {
        val origin = BlockPos(
            Math.min(corner1.getX(), corner2.getX()),
            Math.min(corner1.getY(), corner2.getY()),
            Math.min(corner1.getZ(), corner2.getZ())
        )
        val widthX = Math.abs(corner1.getX() - corner2.getX()) + 1
        val heightY = Math.abs(corner1.getY() - corner2.getY()) + 1
        val lengthZ = Math.abs(corner1.getZ() - corner2.getZ()) + 1
        build("clear area", FillSchematic(widthX, heightY, lengthZ, Blocks.AIR.defaultBlockState()), origin)
    }

    override fun getApproxPlaceable(): List<BlockState> {
        return ArrayList(approxPlaceable!!)
    }

    override fun isActive(): Boolean {
        return schematic != null
    }

    open fun placeAt(x: Int, y: Int, z: Int, current: BlockState?): BlockState? {
        if (!isActive()) {
            return null
        }
        if (!schematic!!.inSchematic(
                x - origin!!.getX(),
                y - origin!!.getY(),
                z - origin!!.getZ(),
                current
            )
        ) {
            return null
        }
        val state: BlockState = schematic!!.desiredState(
            x - origin!!.getX(),
            y - origin!!.getY(),
            z - origin!!.getZ(),
            current,
            this.approxPlaceable
        )!!
        if (state.getBlock() is AirBlock) {
            return null
        }
        return state
    }

    private fun toBreakNearPlayer(bcc: BuilderCalculationContext): Optional<Pair<BetterBlockPos, Rotation>> {
        val center: BetterBlockPos = ctx.playerFeet()
        val pathStart: BetterBlockPos = baritone.getPathingBehavior().pathStart()
        for (dx in -5..5) {
            for (dy in (if (Baritone.settings().breakFromAbove.value) -1 else 0)..5) {
                for (dz in -5..5) {
                    val x = center.getX() + dx
                    val y = center.getY() + dy
                    val z = center.getZ() + dz
                    if (dy == -1 && x == pathStart.getX() && z == pathStart.getZ()) {
                        continue
                    }
                    val desired: BlockState? = bcc.getSchematic(x, y, z, bcc.bsi.get0(x, y, z))
                    if (desired == null) {
                        continue
                    }
                    val curr: BlockState = bcc.bsi.get0(x, y, z)
                    if (curr.getBlock() !is AirBlock &&
                        !(curr.getBlock() === Blocks.WATER || curr.getBlock() === Blocks.LAVA) &&
                        !valid(curr, desired, false)
                    ) {
                        val pos = BetterBlockPos(x, y, z)
                        val rot: Optional<Rotation> = RotationUtils.reachable(
                            ctx,
                            pos,
                            ctx.playerController().getBlockReachDistance()
                        )
                        if (rot.isPresent) {
                            return Optional.of(Pair(pos, rot.get()))
                        }
                    }
                }
            }
        }
        return Optional.empty()
    }

    open class Placement(
        private val hotbarSelection: Int,
        private val placeAgainst: BlockPos,
        private val side: Direction,
        private val rot: Rotation
    ) {
        internal fun getHotbarSelection(): Int {
            return hotbarSelection
        }

        internal fun getPlaceAgainst(): BlockPos {
            return placeAgainst
        }

        internal fun getSide(): Direction {
            return side
        }

        internal fun getRot(): Rotation {
            return rot
        }
    }

    private fun searchForPlacables(
        bcc: BuilderCalculationContext,
        desirableOnHotbar: MutableList<BlockState>
    ): Optional<Placement> {
        val center: BetterBlockPos = ctx.playerFeet()
        for (dx in -5..5) {
            for (dy in -5..1) {
                for (dz in -5..5) {
                    val x = center.getX() + dx
                    val y = center.getY() + dy
                    val z = center.getZ() + dz
                    val desired: BlockState? = bcc.getSchematic(x, y, z, bcc.bsi.get0(x, y, z))
                    if (desired == null) {
                        continue
                    }
                    val curr: BlockState = bcc.bsi.get0(x, y, z)
                    if (MovementHelper.isReplaceable(x, y, z, curr, bcc.bsi) &&
                        !valid(curr, desired, false)
                    ) {
                        if (dy == 1 && bcc.bsi.get0(x, y + 1, z).getBlock() is AirBlock) {
                            continue
                        }
                        desirableOnHotbar.add(desired)
                        val opt: Optional<Placement> = possibleToPlace(desired, x, y, z, bcc.bsi)
                        if (opt.isPresent) {
                            return opt
                        }
                    }
                }
            }
        }
        return Optional.empty()
    }

    open fun placementPlausible(pos: BlockPos, state: BlockState?): Boolean {
        val voxelshape: VoxelShape = state!!.getCollisionShape(ctx.world(), pos)
        return voxelshape.isEmpty ||
            ctx.world().isUnobstructed(
                null,
                voxelshape.move(pos.getX().toDouble(), pos.getY().toDouble(), pos.getZ().toDouble())
            )
    }

    private fun possibleToPlace(
        toPlace: BlockState,
        x: Int,
        y: Int,
        z: Int,
        bsi: BlockStateInterface
    ): Optional<Placement> {
        var checkedPlaceable = false
        for (against: Direction in Direction.values()) {
            val placeAgainstPos: BetterBlockPos = BetterBlockPos(x, y, z).relative(against)
            val placeAgainstState: BlockState = bsi.get0(placeAgainstPos)
            if (MovementHelper.isReplaceable(
                    placeAgainstPos.getX(),
                    placeAgainstPos.getY(),
                    placeAgainstPos.getZ(),
                    placeAgainstState,
                    bsi
                )
            ) {
                continue
            }
            if (!checkedPlaceable) {
                val pos = BetterBlockPos(x, y, z)
                if (!toPlace.canSurvive(ctx.world(), pos) || !placementPlausible(pos, toPlace)) {
                    return Optional.empty()
                }
                checkedPlaceable = true
            }
            val shape: VoxelShape = placeAgainstState.getShape(ctx.world(), placeAgainstPos)
            if (shape.isEmpty) {
                continue
            }
            val aabb: AABB = shape.bounds()
            for (placementMultiplier: Vec3 in aabbSideMultipliers(against)) {
                val placeX = placeAgainstPos.getX() +
                    aabb.minX * placementMultiplier.x +
                    aabb.maxX * (1 - placementMultiplier.x)
                val placeY = placeAgainstPos.getY() +
                    aabb.minY * placementMultiplier.y +
                    aabb.maxY * (1 - placementMultiplier.y)
                val placeZ = placeAgainstPos.getZ() +
                    aabb.minZ * placementMultiplier.z +
                    aabb.maxZ * (1 - placementMultiplier.z)
                val rot: Rotation = RotationUtils.calcRotationFromVec3d(
                    RayTraceUtils.inferSneakingEyePosition(ctx.player()),
                    Vec3(placeX, placeY, placeZ),
                    ctx.playerRotations()
                )
                val actualRot: Rotation = baritone.getLookBehavior().getAimProcessor().peekRotation(rot)
                val result: HitResult? = RayTraceUtils.rayTraceTowards(
                    ctx.player(),
                    actualRot,
                    ctx.playerController().getBlockReachDistance(),
                    true
                )
                if (result != null &&
                    result.getType() === HitResult.Type.BLOCK &&
                    (result as BlockHitResult).getBlockPos().equals(placeAgainstPos) &&
                    result.getDirection() === against.getOpposite()
                ) {
                    val hotbar: OptionalInt = hasAnyItemThatWouldPlace(toPlace, result, actualRot)
                    if (hotbar.isPresent) {
                        return Optional.of(
                            Placement(hotbar.asInt, placeAgainstPos, against.getOpposite(), rot)
                        )
                    }
                }
            }
        }
        return Optional.empty()
    }

    private fun hasAnyItemThatWouldPlace(
        desired: BlockState,
        result: HitResult,
        rot: Rotation
    ): OptionalInt {
        for (i in 0 until 9) {
            val stack: ItemStack = ctx.player().getInventory().getNonEquipmentItems().get(i)
            if (stack.isEmpty || stack.getItem() !is BlockItem) {
                continue
            }
            val originalYaw: Float = ctx.player().getYRot()
            val originalPitch: Float = ctx.player().getXRot()
            ctx.player().setYRot(rot.getYaw())
            ctx.player().setXRot(rot.getPitch())
            val meme = BlockPlaceContext(
                object : UseOnContext(
                    ctx.world(),
                    ctx.player(),
                    InteractionHand.MAIN_HAND,
                    stack,
                    result as BlockHitResult
                ) {}
            )
            val wouldBePlaced: BlockState? =
                (stack.getItem() as BlockItem).getBlock().getStateForPlacement(meme)
            ctx.player().setYRot(originalYaw)
            ctx.player().setXRot(originalPitch)
            if (wouldBePlaced == null) {
                continue
            }
            if (!meme.canPlace()) {
                continue
            }
            if (valid(wouldBePlaced, desired, true)) {
                return OptionalInt.of(i)
            }
        }
        return OptionalInt.empty()
    }

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand? {
        return onTick(calcFailed, isSafeToCancel, 0)
    }

    private fun onTick(
        calcFailed: Boolean,
        isSafeToCancel: Boolean,
        recursions: Int
    ): PathingCommand? {
        if (recursions > 100) {
            return PathingCommand(null, PathingCommandType.SET_GOAL_AND_PATH)
        }
        approxPlaceable = approxPlaceable(36)
        if (baritone.getInputOverrideHandler().isInputForcedDown(Input.CLICK_LEFT)) {
            ticks = 5
        } else {
            ticks--
        }
        baritone.getInputOverrideHandler().clearAllKeys()
        if (paused) {
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }
        if (Baritone.settings().buildInLayers.value) {
            if (realSchematic == null) {
                realSchematic = schematic
            }
            val realSchematic: ISchematic? = this.realSchematic
            val minYInclusive: Int
            val maxYInclusive: Int
            if (Baritone.settings().layerOrder.value) {
                maxYInclusive = realSchematic!!.heightY() - 1
                minYInclusive = realSchematic.heightY() - layer * Baritone.settings().layerHeight.value
            } else {
                maxYInclusive = layer * Baritone.settings().layerHeight.value - 1
                minYInclusive = 0
            }
            schematic = object : ISchematic {
                override fun desiredState(
                    x: Int,
                    y: Int,
                    z: Int,
                    current: BlockState?,
                    approxPlaceable: List<BlockState>?
                ): BlockState? {
                    return realSchematic!!.desiredState(
                        x,
                        y,
                        z,
                        current,
                        this@BuilderProcess.approxPlaceable
                    )
                }

                override fun inSchematic(
                    x: Int,
                    y: Int,
                    z: Int,
                    currentState: BlockState?
                ): Boolean {
                    return super<ISchematic>.inSchematic(x, y, z, currentState) &&
                        y >= minYInclusive &&
                        y <= maxYInclusive &&
                        realSchematic!!.inSchematic(x, y, z, currentState)
                }

                override fun reset() {
                    realSchematic!!.reset()
                }

                override fun widthX(): Int {
                    return realSchematic!!.widthX()
                }

                override fun heightY(): Int {
                    return realSchematic!!.heightY()
                }

                override fun lengthZ(): Int {
                    return realSchematic!!.lengthZ()
                }
            }
        }
        val bcc = BuilderCalculationContext()
        if (!recalc(bcc)) {
            if (Baritone.settings().buildInLayers.value &&
                layer * Baritone.settings().layerHeight.value < stopAtHeight
            ) {
                logDirect("Starting layer " + layer)
                layer++
                return onTick(calcFailed, isSafeToCancel, recursions + 1)
            }
            val repeat: Vec3i = Baritone.settings().buildRepeat.value
            val max: Int = Baritone.settings().buildRepeatCount.value
            numRepeats++
            if (repeat.equals(Vec3i(0, 0, 0)) || (max != -1 && numRepeats >= max)) {
                logDirect("Done building")
                if (Baritone.settings().notificationOnBuildFinished.value) {
                    logNotification("Done building", false)
                }
                onLostControl()
                return null
            }
            layer = 0
            origin = BlockPos(origin!!.getX(), origin!!.getY(), origin!!.getZ()).offset(repeat)
            if (!Baritone.settings().buildRepeatSneaky.value) {
                schematic!!.reset()
            }
            logDirect("Repeating build in vector " + repeat + ", new origin is " + origin)
            return onTick(calcFailed, isSafeToCancel, recursions + 1)
        }
        if (Baritone.settings().distanceTrim.value) {
            trim()
        }

        val toBreak: Optional<Pair<BetterBlockPos, Rotation>> = toBreakNearPlayer(bcc)
        if (toBreak.isPresent && isSafeToCancel && ctx.player().onGround()) {
            val rot: Rotation = toBreak.get().second()
            val pos: BetterBlockPos = toBreak.get().first()
            baritone.getLookBehavior().updateTarget(rot, true)
            MovementHelper.switchToBestToolFor(ctx, bcc.get(pos))
            if (ctx.player().isCrouching() || ctx.player().isShiftKeyDown()) {
                baritone.getInputOverrideHandler().setInputForceState(Input.SNEAK, true)
            }
            if (ctx.isLookingAt(pos) || ctx.playerRotations().isReallyCloseTo(rot)) {
                baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_LEFT, true)
            }
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }
        val desirableOnHotbar: MutableList<BlockState> = ArrayList()
        val toPlace: Optional<Placement> = searchForPlacables(bcc, desirableOnHotbar)
        if (toPlace.isPresent && isSafeToCancel && ctx.player().onGround() && ticks <= 0) {
            val rot: Rotation = toPlace.get().getRot()
            baritone.getLookBehavior().updateTarget(rot, true)
            ctx.player().getInventory().setSelectedSlot(toPlace.get().getHotbarSelection())
            baritone.getInputOverrideHandler().setInputForceState(Input.SNEAK, true)
            if ((ctx.isLookingAt(toPlace.get().getPlaceAgainst()) &&
                    (ctx.objectMouseOver() as BlockHitResult?)!!.getDirection()
                        .equals(toPlace.get().getSide())) ||
                ctx.playerRotations().isReallyCloseTo(rot)
            ) {
                baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
            }
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }

        if (Baritone.settings().allowInventory.value) {
            val usefulSlots = ArrayList<Int>()
            val noValidHotbarOption: MutableList<BlockState> = ArrayList()
            outer@ for (desired: BlockState in desirableOnHotbar) {
                for (i in 0 until 9) {
                    if (valid(approxPlaceable!!.get(i), desired, true)) {
                        usefulSlots.add(i)
                        continue@outer
                    }
                }
                noValidHotbarOption.add(desired)
            }

            outer@ for (i in 9 until 36) {
                for (desired: BlockState in noValidHotbarOption) {
                    if (valid(approxPlaceable!!.get(i), desired, true)) {
                        if (!baritone.getInventoryBehavior().attemptToPutOnHotbar(
                                i,
                                { slot: Int -> usefulSlots.contains(slot) }
                            )
                        ) {
                            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                        }
                        break@outer
                    }
                }
            }
        }

        var goal: Goal? = assemble(bcc, approxPlaceable!!.subList(0, 9))
        if (goal == null) {
            goal = assemble(bcc, approxPlaceable!!, true)
            if (goal == null) {
                if (Baritone.settings().skipFailedLayers.value &&
                    Baritone.settings().buildInLayers.value &&
                    layer * Baritone.settings().layerHeight.value < realSchematic!!.heightY()
                ) {
                    logDirect("Skipping layer that I cannot construct! Layer #" + layer)
                    layer++
                    return onTick(calcFailed, isSafeToCancel, recursions + 1)
                }
                logDirect("Unable to do it. Pausing. resume to resume, cancel to cancel")
                paused = true
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
        }
        return PathingCommandContext(goal, PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH, bcc)
    }

    private fun recalc(bcc: BuilderCalculationContext): Boolean {
        if (incorrectPositions == null) {
            incorrectPositions = HashSet()
            fullRecalc(bcc)
            if (incorrectPositions!!.isEmpty()) {
                return false
            }
        }
        recalcNearby(bcc)
        if (incorrectPositions!!.isEmpty()) {
            fullRecalc(bcc)
        }
        return !incorrectPositions!!.isEmpty()
    }

    private fun trim() {
        val copy = HashSet<BetterBlockPos>(incorrectPositions!!)
        copy.removeIf { pos: BetterBlockPos -> pos.distSqr(ctx.player().blockPosition()) > 200 }
        if (!copy.isEmpty()) {
            incorrectPositions = copy
        }
    }

    private fun recalcNearby(bcc: BuilderCalculationContext) {
        val center: BetterBlockPos = ctx.playerFeet()
        val radius: Int = Baritone.settings().builderTickScanRadius.value
        var dx = -radius
        while (dx <= radius) {
            var dy = -radius
            while (dy <= radius) {
                var dz = -radius
                while (dz <= radius) {
                    val x = center.getX() + dx
                    val y = center.getY() + dy
                    val z = center.getZ() + dz
                    val desired: BlockState? = bcc.getSchematic(x, y, z, bcc.bsi.get0(x, y, z))
                    if (desired != null) {
                        val pos = BetterBlockPos(x, y, z)
                        if (valid(bcc.bsi.get0(x, y, z), desired, false)) {
                            incorrectPositions!!.remove(pos)
                            observedCompleted!!.add(BetterBlockPos.longHash(pos))
                        } else {
                            incorrectPositions!!.add(pos)
                            observedCompleted!!.remove(BetterBlockPos.longHash(pos))
                        }
                    }
                    dz++
                }
                dy++
            }
            dx++
        }
    }

    private fun fullRecalc(bcc: BuilderCalculationContext) {
        incorrectPositions = HashSet()
        var y = 0
        while (y < schematic!!.heightY()) {
            var z = 0
            while (z < schematic!!.lengthZ()) {
                var x = 0
                while (x < schematic!!.widthX()) {
                    val blockX = x + origin!!.getX()
                    val blockY = y + origin!!.getY()
                    val blockZ = z + origin!!.getZ()
                    val current: BlockState = bcc.bsi.get0(blockX, blockY, blockZ)
                    if (!schematic!!.inSchematic(x, y, z, current)) {
                        x++
                        continue
                    }
                    if (bcc.bsi.worldContainsLoadedChunk(blockX, blockZ)) {
                        if (valid(
                                bcc.bsi.get0(blockX, blockY, blockZ),
                                schematic!!.desiredState(x, y, z, current, this.approxPlaceable!!),
                                false
                            )
                        ) {
                            observedCompleted!!.add(BetterBlockPos.longHash(blockX, blockY, blockZ))
                        } else {
                            incorrectPositions!!.add(BetterBlockPos(blockX, blockY, blockZ))
                            observedCompleted!!.remove(BetterBlockPos.longHash(blockX, blockY, blockZ))
                            if (incorrectPositions!!.size > Baritone.settings().incorrectSize.value) {
                                return
                            }
                        }
                        x++
                        continue
                    }
                    if (!observedCompleted!!.contains(BetterBlockPos.longHash(blockX, blockY, blockZ))) {
                        incorrectPositions!!.add(BetterBlockPos(blockX, blockY, blockZ))
                        if (incorrectPositions!!.size > Baritone.settings().incorrectSize.value) {
                            return
                        }
                    }
                    x++
                }
                z++
            }
            y++
        }
    }

    private fun assemble(
        bcc: BuilderCalculationContext,
        approxPlaceable: List<BlockState>
    ): Goal? {
        return assemble(bcc, approxPlaceable, false)
    }

    private fun assemble(
        bcc: BuilderCalculationContext,
        approxPlaceable: List<BlockState>,
        logMissing: Boolean
    ): Goal? {
        val placeable: MutableList<BetterBlockPos> = ArrayList()
        val breakable: MutableList<BetterBlockPos> = ArrayList()
        val sourceLiquids: MutableList<BetterBlockPos> = ArrayList()
        val flowingLiquids: MutableList<BetterBlockPos> = ArrayList()
        val missing: MutableMap<BlockState, Int> = HashMap()
        val outOfBounds: MutableList<BetterBlockPos> = ArrayList()
        incorrectPositions!!.forEach { pos: BetterBlockPos ->
            val state: BlockState = bcc.bsi.get0(pos)
            if (state.getBlock() is AirBlock) {
                val desired: BlockState? = bcc.getSchematic(pos.getX(), pos.getY(), pos.getZ(), state)
                if (desired == null) {
                    outOfBounds.add(pos)
                } else if (containsBlockState(approxPlaceable, desired)) {
                    placeable.add(pos)
                } else {
                    missing.put(desired, 1 + missing.getOrDefault(desired, 0))
                }
            } else {
                if (state.getBlock() is LiquidBlock) {
                    if (!MovementHelper.possiblyFlowing(state)) {
                        sourceLiquids.add(pos)
                    } else {
                        flowingLiquids.add(pos)
                    }
                } else {
                    breakable.add(pos)
                }
            }
        }
        incorrectPositions!!.removeAll(outOfBounds)
        val toBreak: MutableList<Goal> = ArrayList()
        breakable.forEach { pos: BetterBlockPos -> toBreak.add(breakGoal(pos, bcc)) }
        val toPlace: MutableList<Goal> = ArrayList()
        val placeableSet: Set<BetterBlockPos> = HashSet(placeable)
        placeable.forEach { pos: BetterBlockPos ->
            if (!placeableSet.contains(pos.below()) && !placeableSet.contains(pos.below(2))) {
                toPlace.add(placementGoal(pos, bcc))
            }
        }
        sourceLiquids.forEach { pos: BetterBlockPos -> toPlace.add(GoalBlock(pos.above())) }

        if (!toPlace.isEmpty()) {
            return JankyGoalComposite(
                GoalComposite(toPlace.toTypedArray()),
                GoalComposite(toBreak.toTypedArray())
            )
        }
        if (toBreak.isEmpty()) {
            if (logMissing && !missing.isEmpty()) {
                logDirect("Missing materials for at least:")
                logDirect(
                    missing.entries.stream()
                        .map { e -> String.format("%sx %s", e.value, e.key) }
                        .collect(Collectors.joining("\n"))
                )
            }
            if (logMissing && !flowingLiquids.isEmpty()) {
                logDirect("Unreplaceable liquids at at least:")
                logDirect(
                    flowingLiquids.stream()
                        .map { p: BetterBlockPos ->
                            String.format("%s %s %s", p.getX(), p.getY(), p.getZ())
                        }
                        .collect(Collectors.joining("\n"))
                )
            }
            return null
        }
        return GoalComposite(toBreak.toTypedArray())
    }

    open class JankyGoalComposite(
        private val primary: Goal,
        private val fallback: Goal
    ) : Goal {

        override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
            return primary.isInGoal(x, y, z) || fallback.isInGoal(x, y, z)
        }

        override fun heuristic(x: Int, y: Int, z: Int): Double {
            return primary.heuristic(x, y, z)
        }

        override fun equals(o: Any?): Boolean {
            if (this === o) {
                return true
            }
            if (o == null || javaClass !== o.javaClass) {
                return false
            }

            val goal = o as JankyGoalComposite
            return Objects.equals(primary, goal.primary) &&
                Objects.equals(fallback, goal.fallback)
        }

        override fun hashCode(): Int {
            var hash = -1701079641
            hash = hash * 1196141026 + primary.hashCode()
            hash = hash * -80327868 + fallback.hashCode()
            return hash
        }

        override fun toString(): String {
            return "JankyComposite Primary: " + primary + " Fallback: " + fallback
        }
    }

    open class GoalBreak(pos: BlockPos) : GoalGetToBlock(pos) {

        override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
            if (y > this.y) {
                return false
            }
            return super.isInGoal(x, y, z)
        }

        override fun toString(): String {
            return String.format(
                "GoalBreak{x=%s,y=%s,z=%s}",
                SettingsUtil.maybeCensor(x),
                SettingsUtil.maybeCensor(y),
                SettingsUtil.maybeCensor(z)
            )
        }

        override fun hashCode(): Int {
            return super.hashCode() * 1636324008
        }
    }

    private fun placementGoal(pos: BlockPos, bcc: BuilderCalculationContext): Goal {
        if (ctx.world().getBlockState(pos).getBlock() !is AirBlock) {
            return GoalPlace(pos)
        }
        val allowSameLevel = ctx.world().getBlockState(pos.above()).getBlock() !is AirBlock
        val current: BlockState = ctx.world().getBlockState(pos)
        for (facing: Direction in Movement.HORIZONTALS_BUT_ALSO_DOWN_____SO_EVERY_DIRECTION_EXCEPT_UP) {
            if (MovementHelper.canPlaceAgainst(ctx, pos.relative(facing)) &&
                placementPlausible(
                    pos,
                    bcc.getSchematic(pos.getX(), pos.getY(), pos.getZ(), current)
                )
            ) {
                return GoalAdjacent(pos, pos.relative(facing), allowSameLevel)
            }
        }
        return GoalPlace(pos)
    }

    private fun breakGoal(pos: BlockPos, bcc: BuilderCalculationContext): Goal {
        if (Baritone.settings().goalBreakFromAbove.value &&
            bcc.bsi.get0(pos.above()).getBlock() is AirBlock &&
            bcc.bsi.get0(pos.above(2)).getBlock() is AirBlock
        ) {
            return JankyGoalComposite(
                GoalBreak(pos),
                object : GoalGetToBlock(pos.above()) {
                    override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
                        if (y > this.y || (x == this.x && y == this.y && z == this.z)) {
                            return false
                        }
                        return super.isInGoal(x, y, z)
                    }
                }
            )
        }
        return GoalBreak(pos)
    }

    open class GoalAdjacent(
        pos: BlockPos,
        no: BlockPos,
        allowSameLevel: Boolean
    ) : GoalGetToBlock(pos) {

        private var allowSameLevel: Boolean
        private var no: BlockPos

        init {
            this.no = no
            this.allowSameLevel = allowSameLevel
        }

        override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
            if (x == this.x && y == this.y && z == this.z) {
                return false
            }
            if (x == no.getX() && y == no.getY() && z == no.getZ()) {
                return false
            }
            if (!allowSameLevel && y == this.y - 1) {
                return false
            }
            if (y < this.y - 1) {
                return false
            }
            return super.isInGoal(x, y, z)
        }

        override fun heuristic(x: Int, y: Int, z: Int): Double {
            return this.y * 100 + super.heuristic(x, y, z)
        }

        override fun equals(o: Any?): Boolean {
            if (!super.equals(o)) {
                return false
            }

            val goal = o as GoalAdjacent
            return allowSameLevel == goal.allowSameLevel &&
                Objects.equals(no, goal.no)
        }

        override fun hashCode(): Int {
            var hash = 806368046
            hash = hash * 1412661222 + super.hashCode()
            hash = hash * 1730799370 + BetterBlockPos.longHash(no.getX(), no.getY(), no.getZ()).toInt()
            hash = hash * 260592149 + if (allowSameLevel) -1314802005 else 1565710265
            return hash
        }

        override fun toString(): String {
            return String.format(
                "GoalAdjacent{x=%s,y=%s,z=%s}",
                SettingsUtil.maybeCensor(x),
                SettingsUtil.maybeCensor(y),
                SettingsUtil.maybeCensor(z)
            )
        }
    }

    open class GoalPlace(placeAt: BlockPos) : GoalBlock(placeAt.above()) {

        override fun heuristic(x: Int, y: Int, z: Int): Double {
            return this.y * 100 + super.heuristic(x, y, z)
        }

        override fun hashCode(): Int {
            return super.hashCode() * 1910811835
        }

        override fun toString(): String {
            return String.format(
                "GoalPlace{x=%s,y=%s,z=%s}",
                SettingsUtil.maybeCensor(x),
                SettingsUtil.maybeCensor(y),
                SettingsUtil.maybeCensor(z)
            )
        }
    }

    override fun onLostControl() {
        incorrectPositions = null
        name = null
        schematic = null
        realSchematic = null
        layer = Baritone.settings().startAtLayer.value
        numRepeats = 0
        paused = false
        observedCompleted = null
    }

    override fun displayName0(): String {
        return if (paused) "Builder Paused" else "Building " + name
    }

    override fun getMinLayer(): Optional<Int> {
        if (Baritone.settings().buildInLayers.value) {
            return Optional.of(this.layer)
        }
        return Optional.empty()
    }

    override fun getMaxLayer(): Optional<Int> {
        if (Baritone.settings().buildInLayers.value) {
            return Optional.of(this.stopAtHeight)
        }
        return Optional.empty()
    }

    private fun approxPlaceable(size: Int): List<BlockState> {
        val result: MutableList<BlockState> = ArrayList()
        for (i in 0 until size) {
            val stack: ItemStack = ctx.player().getInventory().getNonEquipmentItems().get(i)
            if (stack.isEmpty || stack.getItem() !is BlockItem) {
                result.add(Blocks.AIR.defaultBlockState())
                continue
            }
            val itemState: BlockState? = (stack.getItem() as BlockItem)
                .getBlock()
                .getStateForPlacement(
                    BlockPlaceContext(
                        object : UseOnContext(
                            ctx.world(),
                            ctx.player(),
                            InteractionHand.MAIN_HAND,
                            stack,
                            BlockHitResult(
                                Vec3(
                                    ctx.player().position().x,
                                    ctx.player().position().y,
                                    ctx.player().position().z
                                ),
                                Direction.UP,
                                ctx.playerFeet(),
                                false
                            )
                        ) {}
                    )
                )
            if (itemState != null) {
                result.add(itemState)
            } else {
                result.add(Blocks.AIR.defaultBlockState())
            }
        }
        return result
    }

    open inner class BuilderCalculationContext : CalculationContext {

        private val placeable: List<BlockState>
        private val schematic: ISchematic?
        private val originX: Int
        private val originY: Int
        private val originZ: Int

        constructor() : super(this@BuilderProcess.baritone, true) {
            this.placeable = this@BuilderProcess.approxPlaceable(9)
            this.schematic = this@BuilderProcess.schematic
            this.originX = origin!!.getX()
            this.originY = origin!!.getY()
            this.originZ = origin!!.getZ()

            this.jumpPenalty += 10
            this.backtrackCostFavoringCoefficient = 1.0
        }

        fun getSchematic(x: Int, y: Int, z: Int, current: BlockState): BlockState? {
            if (schematic!!.inSchematic(x - originX, y - originY, z - originZ, current)) {
                return schematic.desiredState(
                    x - originX,
                    y - originY,
                    z - originZ,
                    current,
                    this@BuilderProcess.approxPlaceable
                )
            } else {
                return null
            }
        }

        override fun costOfPlacingAt(x: Int, y: Int, z: Int, current: BlockState): Double {
            if (isPossiblyProtected(x, y, z) || !worldBorder.canPlaceAt(x, z)) {
                return COST_INF
            }
            val sch: BlockState? = getSchematic(x, y, z, current)
            if (sch != null) {
                if (sch.getBlock() is AirBlock) {
                    return placeBlockCost * Baritone.settings().placeIncorrectBlockPenaltyMultiplier.value
                }
                if (placeable.contains(sch)) {
                    return 0.0
                }
                if (!hasThrowaway) {
                    return COST_INF
                }
                return placeBlockCost * 1.5 * Baritone.settings().placeIncorrectBlockPenaltyMultiplier.value
            } else {
                if (hasThrowaway) {
                    return placeBlockCost
                } else {
                    return COST_INF
                }
            }
        }

        override fun breakCostMultiplierAt(x: Int, y: Int, z: Int, current: BlockState): Double {
            if ((!allowBreak && !allowBreakAnyway.contains(current.getBlock())) ||
                isPossiblyProtected(x, y, z)
            ) {
                return COST_INF
            }
            val sch: BlockState? = getSchematic(x, y, z, current)
            if (sch != null) {
                if (sch.getBlock() is AirBlock) {
                    return 1.0
                }
                if (valid(bsi.get0(x, y, z), sch, false)) {
                    return Baritone.settings().breakCorrectBlockPenaltyMultiplier.value
                } else {
                    return 1.0
                }
            } else {
                return 1.0
            }
        }
    }

    companion object {

        private val ORIENTATION_PROPS: Set<Property<*>> = ImmutableSet.of<Property<*>>(
            RotatedPillarBlock.AXIS,
            HorizontalDirectionalBlock.FACING,
            StairBlock.FACING,
            StairBlock.HALF,
            StairBlock.SHAPE,
            PipeBlock.NORTH,
            PipeBlock.EAST,
            PipeBlock.SOUTH,
            PipeBlock.WEST,
            PipeBlock.UP,
            TrapDoorBlock.OPEN,
            TrapDoorBlock.HALF
        )

        @JvmStatic
        private fun aabbSideMultipliers(side: Direction): Array<Vec3> {
            when (side) {
                Direction.UP -> return arrayOf(
                    Vec3(0.5, 1.0, 0.5),
                    Vec3(0.1, 1.0, 0.5),
                    Vec3(0.9, 1.0, 0.5),
                    Vec3(0.5, 1.0, 0.1),
                    Vec3(0.5, 1.0, 0.9)
                )

                Direction.DOWN -> return arrayOf(
                    Vec3(0.5, 0.0, 0.5),
                    Vec3(0.1, 0.0, 0.5),
                    Vec3(0.9, 0.0, 0.5),
                    Vec3(0.5, 0.0, 0.1),
                    Vec3(0.5, 0.0, 0.9)
                )

                Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST -> {
                    val x = if (side.getStepX() == 0) 0.5 else (1 + side.getStepX()) / 2.0
                    val z = if (side.getStepZ() == 0) 0.5 else (1 + side.getStepZ()) / 2.0
                    return arrayOf(Vec3(x, 0.25, z), Vec3(x, 0.75, z))
                }

                else -> throw IllegalStateException("Unexpected side " + side)
            }
        }

        @JvmStatic
        private fun sameBlockstate(first: BlockState, second: BlockState): Boolean {
            if (first.getBlock() !== second.getBlock()) {
                return false
            }
            val ignoreDirection: Boolean = Baritone.settings().buildIgnoreDirection.value
            val ignoredProps: List<String> = Baritone.settings().buildIgnoreProperties.value
            if (!ignoreDirection && ignoredProps.isEmpty()) {
                return first.equals(second)
            }
            for (prop: Property<*> in first.getProperties()) {
                if (!Objects.equals(first.getValue(prop), second.getValue(prop)) &&
                    !(ignoreDirection && ORIENTATION_PROPS.contains(prop)) &&
                    !ignoredProps.contains(prop.getName())
                ) {
                    return false
                }
            }
            return true
        }

        @JvmStatic
        private fun containsBlockState(states: Collection<BlockState>, state: BlockState): Boolean {
            for (testee: BlockState in states) {
                if (sameBlockstate(testee, state)) {
                    return true
                }
            }
            return false
        }

        @JvmStatic
        private fun valid(current: BlockState, desired: BlockState?, itemVerify: Boolean): Boolean {
            if (desired == null) {
                return true
            }
            if (current.getBlock() is LiquidBlock && Baritone.settings().okIfWater.value) {
                return true
            }
            if (current.getBlock() is AirBlock && desired.getBlock() is AirBlock) {
                return true
            }
            if (current.getBlock() is AirBlock &&
                Baritone.settings().okIfAir.value.contains(desired.getBlock())
            ) {
                return true
            }
            if (desired.getBlock() is AirBlock &&
                Baritone.settings().buildIgnoreBlocks.value.contains(current.getBlock())
            ) {
                return true
            }
            if (current.getBlock() !is AirBlock &&
                Baritone.settings().buildIgnoreExisting.value &&
                !itemVerify
            ) {
                return true
            }
            if (Baritone.settings().buildValidSubstitutes.value
                    .getOrDefault(desired.getBlock(), Collections.emptyList())
                    .contains(current.getBlock()) &&
                !itemVerify
            ) {
                return true
            }
            if (current.equals(desired)) {
                return true
            }
            return sameBlockstate(current, desired)
        }
    }
}