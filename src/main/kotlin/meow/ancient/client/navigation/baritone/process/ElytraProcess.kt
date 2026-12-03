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
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.event.events.*
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState
import meow.ancient.client.navigation.baritone.api.event.listener.AbstractGameEventListener
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalYLevel
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.pathing.path.IPathExecutor
import meow.ancient.client.navigation.baritone.api.process.IBaritoneProcess
import meow.ancient.client.navigation.baritone.api.process.IElytraProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementFall
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.process.elytra.*
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import meow.ancient.client.navigation.baritone.utils.PathingCommandContext
import meow.ancient.module.modules.movement.ElytraFlyModule
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.ChatFormatting
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.tags.BlockTags
import net.minecraft.core.BlockPos
import net.minecraft.core.NonNullList
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.ChunkSource
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.dimension.BuiltinDimensionTypes
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.phys.Vec3
import java.util.*
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

open class ElytraProcess private constructor(baritone: Baritone) :
    BaritoneProcessHelper(baritone), IBaritoneProcess, IElytraProcess, AbstractGameEventListener {

    @JvmField
    var state: State? = null

    private var goingToLandingSpot: Boolean = false
    private var landingSpot: BetterBlockPos? = null
    private var reachedGoal: Boolean = false
    private var goal: Goal? = null
    @Volatile private var behavior: ElytraBehavior? = null
    private var npfContext: NetherPathfinderContext? = null
    private var predictingTerrain: Boolean = false
    private var allowTight: Boolean = false
    private var allowAboveBuildLimit: Boolean = false
    private var allowAboveRoof: Boolean = false
    private val npfSema: Semaphore = Semaphore(1)

    private var landingColumnHeight: Int = SHORT_LANDING_COLUMN_HEIGHT
    private var badLandingSpots: MutableSet<BetterBlockPos> = HashSet()
    private var landingSearchState: LandingSearchState? = null

    init {
        baritone.getGameEventHandler().registerEventListener(this)
    }

    open override fun onLostControl() {
        onLostControl(true)
    }

    open fun onLostControl(destroyNpf: Boolean) {
        this.state = State.START_FLYING
        this.goingToLandingSpot = false
        this.landingSpot = null
        this.landingSearchState = null
        this.reachedGoal = false
        this.goal = null
        destroyBehaviorAsync()
        if (destroyNpf) {
            destroyNpfContextAsync()
        }
    }

    open override fun isActive(): Boolean {
        return this.behavior != null
    }

    internal fun ownsBehavior(value: ElytraBehavior): Boolean = this.behavior === value
    internal fun controlledFlyMotion(player: net.minecraft.client.player.LocalPlayer): Vec3? {
        if (!isActive() || !player.isFallFlying) return null
        return behavior?.controlledFlyMotion(player) ?: Vec3.ZERO
    }

    open override fun resetState() {
        val destination: BlockPos? = this.currentDestination()
        this.onLostControl()
        if (destination != null) {
            this.pathTo(destination)
            this.repackChunks()
        }
    }

    open override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        try {
            val inNether = ctx.world().dimension() === Level.NETHER
            val seedSetting: Long = Baritone.settings().elytraNetherSeed.value
            if (inNether && seedSetting != this.behavior!!.npfContext.getSeed()) {
                logDirect("Nether seed changed, recalculating path")
                this.resetState()
            }
            if (inNether && predictingTerrain != Baritone.settings().elytraPredictTerrain.value) {
                logDirect("elytraPredictTerrain setting changed, recalculating path from scratch")
                predictingTerrain = Baritone.settings().elytraPredictTerrain.value
                this.resetState()
            }
            if (allowTight != Baritone.settings().elytraAllowTightSpaces.value) {
                logDirect("elytraAllowTightSpaces setting changed, recalculating path from scratch")
                allowTight = Baritone.settings().elytraAllowTightSpaces.value
                this.resetState()
            }
            if (allowAboveBuildLimit != Baritone.settings().elytraAllowAboveBuildLimit.value) {
                logDirect("elytraAllowAboveBuildLimit setting changed, recalculating path from scratch")
                allowAboveBuildLimit = Baritone.settings().elytraAllowAboveBuildLimit.value
                this.resetState()
            }
            if (inNether && allowAboveRoof != Baritone.settings().elytraAllowAboveRoof.value) {
                logDirect("elytraAllowAboveRoof setting changed, recalculating path from scratch")
                allowAboveRoof = Baritone.settings().elytraAllowAboveRoof.value
                this.resetState()
            }
        } catch (e: IllegalArgumentException) {
            logDirect(e.message!!, ChatFormatting.RED)
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }

        this.behavior!!.onTick()

        if (calcFailed) {
            onLostControl()
            logDirect(AUTO_JUMP_FAILURE_MSG)
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }

        var safetyLanding: Boolean = false
        if (ctx.player()!!.isFallFlying() && shouldLandForSafety()) {
            if (Baritone.settings().elytraAllowEmergencyLand.value) {
                logDirect("Emergency landing - almost out of elytra durability or fireworks")
                safetyLanding = true
            } else {
                logDirect("almost out of elytra durability or fireworks, but I'm going to continue since elytraAllowEmergencyLand is false")
            }
        }
        if (ctx.player()!!.isFallFlying() &&
            this.state !== State.LANDING &&
            (this.behavior!!.pathManager.isComplete() || safetyLanding)
        ) {
            val last: BetterBlockPos? = this.behavior!!.pathManager.path.getLast()
            if (last != null &&
                (last.distToCenterSqr(ctx.player()!!.position()) < (48 * 48) || safetyLanding) &&
                (!goingToLandingSpot || (safetyLanding && this.landingSpot == null))
            ) {
                if (this.landingSearchState == null) {
                    logDirect("Path complete, searching for safe landing spot...")
                }
                val landingSpot: BetterBlockPos? = findSafeLandingSpot(ctx.playerFeet())
                if (landingSpot != null) {
                    logDirect("Found potential landing spot.")
                    this.pathTo0(landingSpot, true)
                    this.landingSpot = landingSpot
                    this.goingToLandingSpot = true
                } else {
                    this.goingToLandingSpot = false
                }
            }

            if (last != null && last.distToCenterSqr(ctx.player()!!.position()) < 1) {
                if (Baritone.settings().notificationOnPathComplete.value && !reachedGoal) {
                    logNotification("Pathing complete", false)
                }
                if (Baritone.settings().disconnectOnArrival.value && !reachedGoal) {
                    this.onLostControl()
                    val clientLevel = ctx.world()
                    if (clientLevel is ClientLevel) {
                        clientLevel.disconnect(Component.literal("[Ancient] Arrived at goal!"))
                    }
                    return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
                }
                reachedGoal = true

                if (this.goingToLandingSpot && this.landingSpot != null) {
                    this.state = State.LANDING
                    logDirect("Above the landing spot, landing...")
                }
            }
        }

        if (this.state === State.LANDING) {
            val endPos: BetterBlockPos? =
                if (this.landingSpot != null) this.landingSpot else behavior!!.pathManager.path.getLast()
            if (ctx.player()!!.isFallFlying() && endPos != null) {
                val from: Vec3 = ctx.player()!!.position()
                val to: Vec3 = Vec3(endPos.getX().toDouble() + 0.5, from.y, endPos.getZ().toDouble() + 0.5)
                val rotation: Rotation = RotationUtils.calcRotationFromVec3d(from, to, ctx.playerRotations())
                this.baritone.getLookBehavior().updateTarget(Rotation(rotation.getYaw(), 0.0f), false)

                if (ctx.player()!!.position().y < endPos.getY() - this.landingColumnHeight) {
                    logDirect("bad landing spot, trying again...")
                    landingSpotIsBad(endPos)
                }
            }
        }

        if (ctx.player()!!.isFallFlying()) {
            behavior!!.landingMode = this.state === State.LANDING
            this.goal = null
            this.baritone.getInputOverrideHandler().clearAllKeys()
            if (this.behavior!!.npfContext.tryAcquireReadLock()) {
                try {
                    behavior!!.tick()
                } finally {
                    this.behavior!!.npfContext.releaseReadLock()
                }
            }
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        } else if (this.state === State.LANDING) {
            if (ctx.playerMotion().multiply(1.0, 0.0, 1.0).length() > 0.001) {
                logDirect("Landed, but still moving, waiting for velocity to die down... ")
                this.baritone.getInputOverrideHandler().setInputForceState(Input.SNEAK, true)
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
            logDirect("Done :)")
            this.baritone.getInputOverrideHandler().clearAllKeys()
            this.onLostControl()
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }

        if (this.state === State.FLYING || this.state === State.START_FLYING) {
            this.state = if (ctx.player()!!.onGround() && Baritone.settings().elytraAutoJump.value) {
                State.LOCATE_JUMP
            } else {
                State.START_FLYING
            }
        }

        if (this.state === State.LOCATE_JUMP) {
            if (shouldLandForSafety()) {
                logDirect("Not taking off, because elytra durability or fireworks are so low that I would immediately emergency land anyway.")
                onLostControl()
                return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
            }
            if (this.goal == null) {
                this.goal = GoalYLevel(clampToDimension(ctx.world().dimensionType(), 31))
            }
            val executor: IPathExecutor? = this.baritone.getPathingBehavior().getCurrent()
            if (executor != null && executor.getPath().getGoal() === this.goal) {
                val fall: IMovement? = executor.getPath().movements().stream()
                    .filter { movement: IMovement -> movement is MovementFall }
                    .findFirst().orElse(null)

                if (fall != null) {
                    val from: BetterBlockPos = BetterBlockPos(
                        (fall.getSrc().getX() + fall.getDest().getX()) / 2,
                        (fall.getSrc().getY() + fall.getDest().getY()) / 2,
                        (fall.getSrc().getZ() + fall.getDest().getZ()) / 2
                    )
                    val currentBehavior = this.behavior!!
                    val world = ctx.world()
                    this.state = State.PAUSE
                    currentBehavior.pathManager.pathToDestination(from).whenComplete { _, ex ->
                        ctx.minecraft().execute {
                            if (!ownsBehavior(currentBehavior) || ctx.world() !== world) return@execute
                            if (ex == null) {
                                this.state = State.GET_TO_JUMP
                            } else {
                                onLostControl()
                            }
                        }
                    }
                } else {
                    onLostControl()
                    logDirect(AUTO_JUMP_FAILURE_MSG)
                    return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
                }
            }
            return PathingCommandContext(
                this.goal,
                PathingCommandType.SET_GOAL_AND_PAUSE,
                WalkOffCalculationContext(this.baritone)
            )
        }

        if (this.state === State.PAUSE) {
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }

        if (this.state === State.GET_TO_JUMP) {
            val executor: IPathExecutor? = this.baritone.getPathingBehavior().getCurrent()
            val canStartFlying: Boolean = ctx.player()!!.getDeltaMovement().y < -0.377 &&
                !isSafeToCancel &&
                executor != null &&
                executor.getPath().movements().get(executor.getPosition()) is MovementFall

            if (canStartFlying) {
                this.state = State.START_FLYING
            } else {
                return PathingCommand(null, PathingCommandType.SET_GOAL_AND_PATH)
            }
        }

        if (this.state === State.START_FLYING) {
            if (!isSafeToCancel) {
                this.baritone.getPathingBehavior().secretInternalSegmentCancel()
            }
            this.baritone.getInputOverrideHandler().clearAllKeys()
            if (ctx.player()!!.getDeltaMovement().y < -0.377) {
                this.baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, true)
            }
        }
        return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
    }

    open fun landingSpotIsBad(endPos: BetterBlockPos) {
        badLandingSpots.add(endPos)
        goingToLandingSpot = false
        this.landingSpot = null
        this.landingSearchState = null
        this.state = State.FLYING
    }

    private fun destroyBehaviorAsync() {
        val behavior: ElytraBehavior? = this.behavior
        if (behavior != null) {
            this.behavior = null
            behavior.stop()
            Baritone.getExecutor().execute {
                behavior.destroy()
            }
        }
    }

    open override fun priority(): Double {
        return 0.0
    }

    open override fun displayName0(): String {
        return "Elytra - " + this.state!!.description
    }

    open override fun repackChunks() {
        if (this.npfContext == null) return

        val chunkProvider: ChunkSource = ctx.world()!!.getChunkSource()
        val playerPos: BetterBlockPos = ctx.playerFeet()

        val playerChunkX: Int = playerPos.getX() shr 4
        val playerChunkZ: Int = playerPos.getZ() shr 4

        val minX: Int = playerChunkX - 40
        val minZ: Int = playerChunkZ - 40
        val maxX: Int = playerChunkX + 40
        val maxZ: Int = playerChunkZ + 40

        var x: Int = minX
        while (x <= maxX) {
            var z: Int = minZ
            while (z <= maxZ) {
                val chunk: LevelChunk? = chunkProvider.getChunk(x, z, false)

                if (chunk != null && !chunk.isEmpty()) {
                    npfContext!!.queueForPacking(chunk)
                }
                z++
            }
            x++
        }
    }

    open override fun currentDestination(): BlockPos? {
        return if (this.behavior != null) this.behavior!!.destination else null
    }

    open override fun getPath(): List<BetterBlockPos> {
        return if (this.behavior != null) behavior!!.pathManager.getPath() else Collections.emptyList()
    }

    open override fun pathTo(destination: BlockPos) {
        if (!isSupportedPos(destination)) {
            throw IllegalArgumentException("The goal must be within bounds to use elytra flight.")
        }

        if (ctx.player() != null && !isSupportedPos(ctx.playerFeet())) {
            throw IllegalArgumentException("The player must be within bounds to use elytra flight.")
        }

        this.pathTo0(destination, false)
    }

    private fun pathTo0(destination: BlockPos, appendDestination: Boolean) {
        if (ctx.player() == null) {
            return
        }
        this.onLostControl(false)
        this.predictingTerrain = ctx.player()!!.level().dimension() === Level.NETHER &&
            Baritone.settings().elytraPredictTerrain.value
        this.allowTight = Baritone.settings().elytraAllowTightSpaces.value
        this.allowAboveBuildLimit = Baritone.settings().elytraAllowAboveBuildLimit.value
        this.allowAboveRoof = Baritone.settings().elytraAllowAboveRoof.value
        this.behavior = ElytraBehavior(this.baritone, this, getNpfContext(), destination, appendDestination)

        if (ctx.world() != null) {
            this.repackChunks()
        }
        this.behavior!!.pathTo()
    }

    open override fun pathTo(iGoal: Goal?) {
        val x: Int
        val y: Int
        val z: Int
        if (iGoal is GoalXZ) {
            val goal: GoalXZ = iGoal
            x = goal.getX()
            y = clampToDimension(ctx.world().dimensionType(), 64)
            z = goal.getZ()
        } else if (iGoal is GoalBlock) {
            val goal: GoalBlock = iGoal
            x = goal.x
            y = goal.y
            z = goal.z
        } else {
            throw IllegalArgumentException("The goal must be a GoalXZ or GoalBlock")
        }

        this.pathTo(BlockPos(x, y, z))
    }

    private fun isSupportedPos(pos: BlockPos): Boolean {
        val world = ctx.world()
        if (pos.getY() < world.dimensionType().minY()) return false
        val roofRestricted = world.dimension() === Level.NETHER && !Baritone.settings().elytraAllowAboveRoof.value
        return (!roofRestricted && Baritone.settings().elytraAllowAboveBuildLimit.value) || isInBounds(world, pos)
    }

    private fun shouldLandForSafety(): Boolean {
        val chest: ItemStack = ctx.player()!!.getItemBySlot(EquipmentSlot.CHEST)
        if (chest.getItem() !== Items.ELYTRA ||
            chest.getMaxDamage() - chest.getDamageValue() < Baritone.settings().elytraMinimumDurability.value
        ) {
            return true
        }
        if (ElytraFlyModule.canControl(ctx.player())) {
            return false
        }
        val inv: NonNullList<ItemStack> = ctx.player()!!.getInventory().getNonEquipmentItems()
        var qty: Int = 0
        var i: Int = 0
        while (i < 36) {
            if (ElytraBehavior.isFireworks(inv.get(i))) {
                qty += inv.get(i).getCount()
            }
            i++
        }
        if (qty <= Baritone.settings().elytraMinFireworksBeforeLanding.value) {
            return true
        }
        return false
    }

    open override fun isLoaded(): Boolean {
        return true
    }

    open override fun isSafeToCancel(): Boolean {
        return !this.isActive() || !(this.state === State.FLYING || this.state === State.START_FLYING)
    }

    enum class State(desc: String) {
        LOCATE_JUMP("Finding spot to jump off"),
        PAUSE("Waiting for elytra path"),
        GET_TO_JUMP("Walking to takeoff"),
        START_FLYING("Begin flying"),
        FLYING("Flying"),
        LANDING("Landing");

        @JvmField
        val description: String = desc
    }

    open override fun onRenderPass(event: RenderEvent) {
        if (this.behavior != null) this.behavior!!.onRenderPass(event)
    }

    open override fun onWorldEvent(event: WorldEvent) {
        if (event.getState() === EventState.POST) {
            onLostControl()
            badLandingSpots.clear()
        }
    }

    open override fun onChunkEvent(event: ChunkEvent) {
        if (this.behavior != null) this.behavior!!.onChunkEvent(event)
    }

    open override fun onBlockChange(event: BlockChangeEvent) {
        if (this.behavior != null) this.behavior!!.onBlockChange(event)
    }

    open override fun onReceivePacket(event: PacketEvent) {
        if (this.behavior != null) this.behavior!!.onReceivePacket(event)
    }

    open override fun onPostTick(event: TickEvent) {
        val procThisTick: IBaritoneProcess? =
            this.baritone.getPathingControlManager().mostRecentInControl().orElse(null)
        if (this.behavior != null && procThisTick === this) this.behavior!!.onPostTick(event)
    }

    class WalkOffCalculationContext(baritone: IBaritone) : CalculationContext(baritone, true) {

        init {
            this.allowFallIntoLava = true
            this.minFallHeight = 8
            this.maxFallHeightNoWater = 10000
        }

        open override fun costOfPlacingAt(x: Int, y: Int, z: Int, current: BlockState): Double {
            return COST_INF
        }

        open override fun breakCostMultiplierAt(x: Int, y: Int, z: Int, current: BlockState): Double {
            return COST_INF
        }

        open override fun placeBucketCost(): Double {
            return COST_INF
        }
    }

    private fun isSafeBlock(block: Block): Boolean {
        return block === Blocks.NETHERRACK ||
            block === Blocks.GRAVEL ||
            block === Blocks.SOUL_SAND ||
            block === Blocks.SOUL_SOIL ||
            (block === Blocks.NETHER_BRICKS && Baritone.settings().elytraAllowLandOnNetherFortress.value) ||
            block === Blocks.STONE ||
            block === Blocks.DEEPSLATE ||
            block === Blocks.GRASS_BLOCK ||
            block === Blocks.SAND ||
            block === Blocks.RED_SAND ||
            block === Blocks.TERRACOTTA ||
            block === Blocks.SNOW ||
            block === Blocks.ICE ||
            block === Blocks.MYCELIUM ||
            block === Blocks.PODZOL ||
            block === Blocks.DARK_OAK_LEAVES ||
            block === Blocks.JUNGLE_LEAVES ||
            block === Blocks.END_STONE ||
            block === Blocks.BEDROCK ||
            block === Blocks.OBSIDIAN ||
            block === Blocks.COBBLESTONE
    }

    private fun isSafeBlock(pos: BlockPos, state: BlockState = ctx.world().getBlockState(pos)): Boolean {
        val world = ctx.world()
        val block = state.getBlock()
        val type = world.dimensionTypeRegistration()
        if (type.`is`(BuiltinDimensionTypes.NETHER) || type.`is`(BuiltinDimensionTypes.OVERWORLD) ||
            type.`is`(BuiltinDimensionTypes.END) || type.`is`(BuiltinDimensionTypes.OVERWORLD_CAVES)) {
            return isSafeBlock(block)
        }
        return block !is LeavesBlock && !state.`is`(BlockTags.LEAVES) && !state.`is`(BlockTags.DANGEROUS_FOR_TELEPORTATION) &&
            block !== Blocks.MAGMA_BLOCK && block !== Blocks.SLIME_BLOCK &&
            !MovementHelper.avoidWalkingInto(state) && state.isCollisionShapeFullBlock(world, pos)
    }

    private fun isAtEdge(pos: BlockPos): Boolean {
        return !isSafeBlock(pos.north()) ||
            !isSafeBlock(pos.south()) ||
            !isSafeBlock(pos.east()) ||
            !isSafeBlock(pos.west()) ||
            !isSafeBlock(pos.north().west()) ||
            !isSafeBlock(pos.north().east()) ||
            !isSafeBlock(pos.south().west()) ||
            !isSafeBlock(pos.south().east())
    }

    private fun isColumnAir(landingSpot: BlockPos, minHeight: Int): Boolean {
        val mut: BlockPos.MutableBlockPos =
            BlockPos.MutableBlockPos(landingSpot.getX(), landingSpot.getY(), landingSpot.getZ())
        val maxY: Int = mut.getY() + minHeight
        var y: Int = mut.getY() + 1
        while (y <= maxY) {
            mut.set(mut.getX(), y, mut.getZ())
            if (!ctx.world().getBlockState(mut).isAir()) {
                return false
            }
            y++
        }
        return true
    }

    private fun hasAirBubble(pos: BlockPos): Boolean {
        val radius: Int = 4
        val mut: BlockPos.MutableBlockPos = BlockPos.MutableBlockPos()
        var x: Int = -radius
        while (x <= radius) {
            var y: Int = -radius
            while (y <= radius) {
                var z: Int = -radius
                while (z <= radius) {
                    mut.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z)
                    if (!ctx.world().getBlockState(mut).isAir()) {
                        return false
                    }
                    z++
                }
                y++
            }
            x++
        }

        return true
    }

    private fun checkLandingSpot(pos: BlockPos, checkedSpots: LongOpenHashSet): BetterBlockPos? {
        val mut: BlockPos.MutableBlockPos = BlockPos.MutableBlockPos(pos.getX(), pos.getY(), pos.getZ())
        while (mut.getY() >= ctx.world()!!.dimensionType().minY()) {
            if (checkedSpots.contains(mut.asLong())) {
                return null
            }
            checkedSpots.add(mut.asLong())
            val state = ctx.world().getBlockState(mut)

            if (isSafeBlock(mut, state)) {
                if (!isAtEdge(mut)) {
                    return BetterBlockPos(mut)
                }
                return null
            } else if (!state.isAir()) {
                return null
            }
            mut.set(mut.getX(), mut.getY() - 1, mut.getZ())
        }
        return null
    }

    private fun findSafeLandingSpot(start: BetterBlockPos): BetterBlockPos? {
        val useHeightmap: Boolean = ctx.player()!!.getY() >
            ctx.world()!!.getHeight(Heightmap.Types.MOTION_BLOCKING, start.getX(), start.getZ())
        if (this.landingSearchState == null ||
            !this.landingSearchState!!.isCompatible(start, useHeightmap)
        ) {
            this.landingSearchState = LandingSearchState(start, this.behavior!!.destination, useHeightmap)
        } else {
            this.landingSearchState!!.updateStartPosition(start)
        }

        val landingSpot: BetterBlockPos? = this.landingSearchState!!.advance()
        if (landingSpot != null || this.landingSearchState!!.exhausted) {
            this.landingSearchState = null
        }
        return landingSpot
    }

    private fun isChunkLoaded(pos: BetterBlockPos): Boolean {
        return ctx.world()!!.getChunkSource().hasChunk(pos.getX() shr 4, pos.getZ() shr 4)
    }

    private inner class LandingSearchState(
        private val origin: BetterBlockPos,
        dest: BetterBlockPos,
        private val useHeightmap: Boolean
    ) {
        private val queue: Queue<BetterBlockPos>
        private val visited: MutableSet<BetterBlockPos> = HashSet()
        private val checkedPositions: LongOpenHashSet = LongOpenHashSet()
        var exhausted: Boolean = false
            private set

        init {
            val target: BetterBlockPos = if (isChunkLoaded(dest)) dest else origin
            this.queue = PriorityQueue(
                Comparator.comparingInt<BetterBlockPos> { pos: BetterBlockPos ->
                    (pos.getX() - target.getX()) * (pos.getX() - target.getX()) +
                        (pos.getZ() - target.getZ()) * (pos.getZ() - target.getZ())
                }.thenComparingInt { pos: BetterBlockPos -> -pos.getY() }
            )
            this.queue.add(target)
        }

        fun isCompatible(start: BetterBlockPos, useHeightmap: Boolean): Boolean {
            return this.useHeightmap == useHeightmap && this.origin.distanceSq(start) <= (16 * 16)
        }

        fun updateStartPosition(start: BetterBlockPos) {
            if (this.visited.add(start)) {
                this.queue.add(start)
            }
        }

        fun advance(): BetterBlockPos? {
            val deadline: Long = System.nanoTime() + LANDING_SEARCH_BUDGET_NANOS
            while (!this.queue.isEmpty()) {
                if (System.nanoTime() >= deadline) {
                    return null
                }
                val qPos: BetterBlockPos = this.queue.poll()
                if (!isChunkLoaded(qPos)) {
                    continue
                }
                val landing: BetterBlockPos? = if (this.useHeightmap) {
                    this.advanceHeightmap(qPos)
                } else {
                    this.advanceUnderground(qPos)
                }
                if (landing != null) {
                    return landing
                }
            }
            this.exhausted = true
            return null
        }

        private fun advanceUnderground(pos: BetterBlockPos): BetterBlockPos? {
            if (isInBounds(ctx.world(), pos) && ctx.world().getBlockState(pos).isAir()) {
                val actualLandingSpot: BetterBlockPos? = checkLandingSpot(pos, this.checkedPositions)
                if (actualLandingSpot != null) {
                    landingColumnHeight = SHORT_LANDING_COLUMN_HEIGHT
                    if (isColumnAir(actualLandingSpot, landingColumnHeight) &&
                        hasAirBubble(actualLandingSpot.above(landingColumnHeight)) &&
                        !badLandingSpots.contains(actualLandingSpot.above(landingColumnHeight))
                    ) {
                        return actualLandingSpot.above(landingColumnHeight)
                    }
                }
                if (this.visited.add(pos.north())) this.queue.add(pos.north())
                if (this.visited.add(pos.east())) this.queue.add(pos.east())
                if (this.visited.add(pos.south())) this.queue.add(pos.south())
                if (this.visited.add(pos.west())) this.queue.add(pos.west())
                if (this.visited.add(pos.above())) this.queue.add(pos.above())
                if (this.visited.add(pos.below())) this.queue.add(pos.below())
            }
            return null
        }

        private fun advanceHeightmap(qPos: BetterBlockPos): BetterBlockPos? {
            val height: Int =
                ctx.world()!!.getHeight(Heightmap.Types.MOTION_BLOCKING, qPos.getX(), qPos.getZ())
            val pos: BetterBlockPos = BetterBlockPos(qPos.getX(), height + 1, qPos.getZ())
            if (isInBounds(ctx.world(), pos) && ctx.world().getBlockState(pos).isAir()) {
                val actualLandingSpot: BetterBlockPos? = checkLandingSpot(pos, this.checkedPositions)
                if (actualLandingSpot != null) {
                    landingColumnHeight =
                        if (ctx.playerFeet().getY() - actualLandingSpot.getY() < LONG_LANDING_COLUMN_HEIGHT) {
                            SHORT_LANDING_COLUMN_HEIGHT
                        } else {
                            LONG_LANDING_COLUMN_HEIGHT
                        }
                    if (hasAirBubble(actualLandingSpot.above(landingColumnHeight)) &&
                        !badLandingSpots.contains(actualLandingSpot.above(landingColumnHeight))
                    ) {
                        return actualLandingSpot.above(landingColumnHeight)
                    }
                }
                if (this.visited.add(pos.north())) this.queue.add(pos.north())
                if (this.visited.add(pos.east())) this.queue.add(pos.east())
                if (this.visited.add(pos.south())) this.queue.add(pos.south())
                if (this.visited.add(pos.west())) this.queue.add(pos.west())
            }
            return null
        }
    }

    private fun getNpfContext(): NetherPathfinderContext {
        if (this.npfContext == null) {
            npfSema.acquireUninterruptibly()
            this.npfContext = NetherPathfinderContext(
                Baritone.settings().elytraNetherSeed.value,
                if (Baritone.settings().elytraUseCache.value) {
                    this.baritone.getWorldProvider().getCurrentWorld()?.directory?.resolve("cache")
                } else {
                    null
                },
                ctx.world()!!
            )
        }
        return this.npfContext!!
    }

    private fun destroyNpfContextAsync() {
        val npf: NetherPathfinderContext? = this.npfContext
        if (npf != null) {
            this.npfContext = null
            npf.stop()
            Baritone.getExecutor().execute {
                try {
                    npf.destroy()
                } finally {
                    npfSema.release()
                }
            }
        }
    }

    companion object {
        private const val SHORT_LANDING_COLUMN_HEIGHT: Int = 15
        private const val LONG_LANDING_COLUMN_HEIGHT: Int = 39
        private val LANDING_SEARCH_BUDGET_NANOS: Long = TimeUnit.MILLISECONDS.toNanos(25L)
        private const val AUTO_JUMP_FAILURE_MSG: String =
            "Failed to compute a walking path to a spot to jump off from. Consider starting from a higher location, near an overhang. Or, you can disable elytraAutoJump and just manually begin gliding."

        @JvmStatic
        fun create(baritone: Baritone): IElytraProcess {
            return ElytraProcess(baritone)
        }

        @JvmStatic
        private fun isInBounds(dim: Level, pos: BlockPos): Boolean {
            val dimType = dim.dimensionType()
            val minY = dimType.minY()
            val buildLimit = minY + dimType.height().coerceAtLeast(1)
            val maxY = if (dim.dimension() === Level.NETHER && !Baritone.settings().elytraAllowAboveRoof.value) {
                minOf(buildLimit, NetherPathfinderContext.NETHER_ROOF_Y)
            } else buildLimit
            return pos.getY() >= minY && pos.getY() < maxY
        }

        private fun clampToDimension(type: DimensionType, y: Int): Int =
            y.coerceIn(type.minY(), type.minY() + type.height().coerceAtLeast(1) - 1)
    }
}