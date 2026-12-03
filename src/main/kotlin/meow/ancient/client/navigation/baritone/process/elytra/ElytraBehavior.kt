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

package meow.ancient.client.navigation.baritone.process.elytra

import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.behavior.look.IAimProcessor
import meow.ancient.client.navigation.baritone.api.event.events.*
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.utils.*
import meow.ancient.client.navigation.baritone.api.utils.Pair
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.process.ElytraProcess
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.IRenderer
import meow.ancient.client.navigation.baritone.utils.PathRenderer
import meow.ancient.client.navigation.baritone.utils.accessor.IFireworkRocketEntity
import meow.ancient.client.navigation.baritone.utils.BaritoneMath.Companion.fastCeil
import meow.ancient.client.navigation.baritone.utils.BaritoneMath.Companion.fastFloor
import meow.ancient.module.modules.movement.ElytraBoosterModule
import meow.ancient.module.modules.movement.ElytraFlyModule
import meow.ancient.module.modules.movement.GrimElytraBoost
import meow.ancient.mixin.FireworkRocketEntityAccessor
import it.unimi.dsi.fastutil.floats.FloatArrayList
import it.unimi.dsi.fastutil.floats.FloatIterator
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.projectile.FireworkRocketEntity
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.awt.Color
import java.util.ArrayDeque
import java.util.ArrayList
import java.util.Collections
import java.util.LinkedList
import java.util.Optional
import java.util.OptionalInt
import java.util.Queue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.CancellationException
import java.util.concurrent.locks.LockSupport
import java.util.function.UnaryOperator

class ElytraBehavior(private val baritone: Baritone, private val process: ElytraProcess, npf: NetherPathfinderContext, destination: BlockPos, private val appendDestination: Boolean) : Helper {
    private val ctx: IPlayerContext = baritone.getPlayerContext()
    private val sessionPlayer = ctx.player()
    private val sessionWorld = ctx.world()
    @Volatile private var stopped = false
    private fun isCurrent(): Boolean = !stopped && process.ownsBehavior(this) &&
        ctx.minecraft().player === sessionPlayer && ctx.minecraft().level === sessionWorld
    private val clearLines: MutableList<Pair<Vec3, Vec3>> = CopyOnWriteArrayList()
    private val blockedLines: MutableList<Pair<Vec3, Vec3>> = CopyOnWriteArrayList()
    private var simulationLine: List<Vec3>? = null
    private var aimPos: BlockPos? = null
    private var visiblePath: List<BetterBlockPos>? = null
    @JvmField var npfContext: NetherPathfinderContext = npf
    @JvmField var pathFinder: IElytraPathFinder
    @JvmField val pathManager = PathManager()
    private var remainingFireworkTicks = 0
    private var remainingSetBackTicks = 0
    @JvmField var landingMode = false
    private var minimumBoostTicks = 0
    private var deployedFireworkLastTick = false
    private val nextTickBoostCounter = IntArray(2)
    private var bsi: BlockStateInterface? = null
    @JvmField val destination = BetterBlockPos(destination)
    private val solverExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var solver: Future<Solution?>? = null
    private var pendingSolution: Solution? = null
    private var solveNextTick = false
    private var timeLastCacheCull = 0L
    private var invTickCountdown = 0
    private val invTransactionQueue: Queue<Runnable> = LinkedList()
    @Volatile private var controlledMotion: Vec3? = null
    internal fun controlledFlyMotion(player: net.minecraft.client.player.LocalPlayer): Vec3? =
        if (player === sessionPlayer && isCurrent()) controlledMotion else null
    init {
        pathFinder = if (ctx.world().dimension() === Level.NETHER) {
            if (Baritone.settings().elytraAllowAboveRoof.value && Baritone.settings().elytraAllowAboveBuildLimit.value) BuildLimitPathFinder(ctx, npfContext) else npfContext
        } else {
            if (Baritone.settings().elytraAllowAboveBuildLimit.value) BuildLimitPathFinder(ctx, npfContext) else npfContext
        }
    }
    inner class PathManager {
        @JvmField var path: NetherPath = NetherPath.emptyPath()
        private var completePath = false
        private var recalculating = false
        private var maxPlayerNear = 0
        private var ticksNearUnchanged = 0
        private var playerNear = 0
        init { clear() }
        fun tick() {
            updatePlayerNear()
            val prevMaxNear = maxPlayerNear
            maxPlayerNear = Math.max(maxPlayerNear, playerNear)
            if (maxPlayerNear == prevMaxNear && ctx.player().isFallFlying()) ticksNearUnchanged++ else ticksNearUnchanged = 0
            val minY = ctx.world().dimensionType().minY()
            val y = ctx.playerFeet().y
            npfContext.acquireReadLock()
            try { pathfindAroundObstacles() } finally { npfContext.releaseReadLock() }
            attemptNextSegment()
        }
        fun pathToDestination(): CompletableFuture<Void> = pathToDestination(ctx.playerFeet())
        fun pathToDestination(from: BlockPos): CompletableFuture<Void> {
            val start = System.nanoTime()
            return path0(from, destinationFixed(), UnaryOperator.identity<UnpackedSegment>())
                .thenRun {
                    if (!isCurrent()) return@thenRun
                    val distance = path[0].distanceTo(path[path.size - 1])
                    if (completePath) logVerbose(String.format("Computed path (%.1f blocks in %.4f seconds)", distance, (System.nanoTime() - start) / 1e9))
                    else logVerbose(String.format("Computed segment (Next %.1f blocks in %.4f seconds)", distance, (System.nanoTime() - start) / 1e9))
                }.whenComplete { _, ex ->
                    if (!isCurrent()) return@whenComplete
                    recalculating = false
                    if (ex != null) {
                        val cause = ex.cause
                        if (cause is PathCalculationException) logDirect("Failed to compute path to destination") else logUnhandledException(cause!!)
                    }
                }
        }
        fun pathRecalcSegment(upToIncl: OptionalInt): CompletableFuture<Void> {
            if (recalculating) throw IllegalStateException("already recalculating")
            recalculating = true
            val after: List<BetterBlockPos> = if (upToIncl.isPresent) path.subList(upToIncl.asInt + 1, path.size) else Collections.emptyList()
            val complete = completePath
            return path0(ctx.playerFeet(), if (upToIncl.isPresent) fixDestination(path[upToIncl.asInt]) else destinationFixed(), UnaryOperator { segment ->
                segment.append(after.stream(), complete || (segment.isFinished() && !upToIncl.isPresent))
            }).whenComplete { _, ex ->
                if (!isCurrent()) return@whenComplete
                recalculating = false
                if (ex != null) {
                    val cause = ex.cause
                    if (cause is PathCalculationException) logDirect("Failed to recompute segment") else logUnhandledException(cause!!)
                }
            }
        }
        fun pathNextSegment(afterIncl: Int) {
            if (recalculating) return
            recalculating = true
            val before = path.subList(0, afterIncl + 1)
            val start = System.nanoTime()
            val pathStart = path[afterIncl]
            path0(pathStart, destinationFixed(), UnaryOperator { segment -> segment.prepend(before.stream()) })
                .thenRun {
                    if (!isCurrent()) return@thenRun
                    val recompute = path.size - before.size - 1
                    val distance = if (recompute > 0) path[0].distanceTo(path[recompute]) else 0.0
                    if (completePath) logVerbose(String.format("Computed path (%.1f blocks in %.4f seconds)", distance, (System.nanoTime() - start) / 1e9))
                    else logVerbose(String.format("Computed segment (Next %.1f blocks in %.4f seconds)", distance, (System.nanoTime() - start) / 1e9))
                }.whenComplete { _, ex ->
                    if (!isCurrent()) return@whenComplete
                    recalculating = false
                    if (ex != null) {
                        val cause = ex.cause
                        if (cause is PathCalculationException) {
                            logDirect("Failed to compute next segment")
                            if (pathStart.distToCenterSqr(ctx.player().position()) < 16 * 16) {
                                logVerbose("Player is near the segment start, therefore repeating this calculation is pointless. Marking as complete")
                                completePath = true
                            }
                        } else logUnhandledException(cause!!)
                    }
                }
        }
        fun clear() {
            path = NetherPath.emptyPath()
            completePath = true
            recalculating = false
            playerNear = 0
            ticksNearUnchanged = 0
            maxPlayerNear = 0
        }
        private fun setPath(segment: UnpackedSegment) {
            val path = segment.collect()
            if (appendDestination) {
                val dest = destinationFixed()
                val last: BlockPos? = if (path.isNotEmpty()) path[path.size - 1] else null
                if (last != null && clearView(Vec3.atLowerCornerOf(dest), Vec3.atLowerCornerOf(last), false)) path.add(BetterBlockPos(dest))
                else {
                    logDirect("unable to land at $dest")
                    process.landingSpotIsBad(BetterBlockPos(dest))
                }
            }
            this.path = NetherPath(path)
            completePath = segment.isFinished()
            playerNear = 0
            ticksNearUnchanged = 0
            maxPlayerNear = 0
        }
        fun getPath(): NetherPath = path
        fun getNear(): Int = playerNear
        private fun path0(src: BlockPos, dst: BlockPos, operator: UnaryOperator<UnpackedSegment>): CompletableFuture<Void> =
            pathFinder.pathFindAsync(src, dst).thenApply(operator).thenAcceptAsync({
                if (!isCurrent()) throw CancellationException()
                setPath(it)
            }, Executor { ctx.minecraft().execute(it) })
        private fun pathfindAroundObstacles() {
            if (recalculating) return
            val rangeStartIncl = playerNear
            var rangeEndExcl = playerNear
            while (rangeEndExcl < path.size && npfContext.hasChunk(ChunkPos.containing(path[rangeEndExcl]))) rangeEndExcl++
            if (rangeStartIncl >= rangeEndExcl) return
            val rangeStart = path[rangeStartIncl]
            if (!passable(rangeStart.x, rangeStart.y, rangeStart.z, false)) return
            if (process.state !== ElytraProcess.State.LANDING && ticksNearUnchanged > 100) {
                pathRecalcSegment(OptionalInt.of(rangeEndExcl - 1)).thenRun { logVerbose("Recalculating segment, no progress in last 100 ticks") }
                ticksNearUnchanged = 0
                return
            }
            var canSeeAny = false
            for (i in rangeStartIncl until rangeEndExcl - 1) {
                if (!canSeeAny && (clearView(ctx.playerFeetAsVec(), path.getVec(i), false) || clearView(ctx.playerHead(), path.getVec(i), false))) canSeeAny = true
                if (!clearView(path.getVec(i), path.getVec(i + 1), false)) {
                    val dest = destinationFixed()
                    val rejoinMainPathAt = if (path[rangeEndExcl - 1].distanceSq(dest) < ctx.playerFeet().distanceSq(dest)) OptionalInt.of(rangeEndExcl - 1) else OptionalInt.empty()
                    val blockage = path[i]
                    val distance = ctx.playerFeet().distanceTo(path[rejoinMainPathAt.orElse(path.size - 1)])
                    val start = System.nanoTime()
                    pathRecalcSegment(rejoinMainPathAt).thenRun {
                        logVerbose(String.format("Recalculated segment around path blockage near %s %s %s (next %.1f blocks in %.4f seconds)",
                            SettingsUtil.maybeCensor(blockage.x), SettingsUtil.maybeCensor(blockage.y), SettingsUtil.maybeCensor(blockage.z), distance, (System.nanoTime() - start) / 1e9))
                    }
                    return
                }
            }
            if (!canSeeAny && rangeStartIncl < rangeEndExcl - 2 && process.state !== ElytraProcess.State.GET_TO_JUMP) pathRecalcSegment(OptionalInt.of(rangeEndExcl - 1)).thenRun { logVerbose("Recalculated segment since no path points were visible") }
        }
        private fun attemptNextSegment() {
            if (recalculating) return
            val last = path.size - 1
            val lastPos = path[path.size - 1]
            if (!completePath && ctx.world().getChunkSource().hasChunk(lastPos.x shr 4, lastPos.z shr 4)) pathNextSegment(last)
        }
        fun updatePlayerNear() {
            if (path.isEmpty()) return
            var index = playerNear
            val pos = ctx.playerFeet()
            var i = index
            while (i >= Math.max(index - 1000, 0)) {
                if (path[i].distanceSq(pos) < path[index].distanceSq(pos)) index = i
                i -= 10
            }
            i = index
            while (i < Math.min(index + 1000, path.size)) {
                if (path[i].distanceSq(pos) < path[index].distanceSq(pos)) index = i
                i += 10
            }
            i = index
            while (i >= Math.max(index - 50, 0)) {
                if (path[i].distanceSq(pos) < path[index].distanceSq(pos)) index = i
                i--
            }
            i = index
            while (i < Math.min(index + 50, path.size)) {
                if (path[i].distanceSq(pos) < path[index].distanceSq(pos)) index = i
                i++
            }
            playerNear = index
        }
        fun isComplete(): Boolean = completePath
    }
    fun onRenderPass(event: RenderEvent) {
        val settings = Baritone.settings()
        val theme = M3Theme.current
        visiblePath?.let {
            PathRenderer.drawPath(event.getModelViewStack(), it, 0, IRenderer.themedColor(settings.colorCurrentPath, theme.primary), false, 0, 0, 0.0)
        }
        aimPos?.let {
            PathRenderer.drawGoal(event.getModelViewStack(), ctx, GoalBlock(it), event.getPartialTicks(), IRenderer.themedColor(settings.colorGoalBox, theme.tertiary))
        }
        if (clearLines.isNotEmpty() && settings.elytraRenderRaytraces.value) {
            val bufferBuilder = IRenderer.startLines(theme.tertiary.toAwtColor(), 220f / 255f)
            for (line in clearLines) IRenderer.emitLine(bufferBuilder, event.getModelViewStack(), line.first(), line.second(), settings.pathRenderLineWidthPixels.value)
            IRenderer.endLines(bufferBuilder, settings.renderPathIgnoreDepth.value)
        }
        if (blockedLines.isNotEmpty() && Baritone.settings().elytraRenderRaytraces.value) {
            val bufferBuilder = IRenderer.startLines(theme.error.toAwtColor(), 220f / 255f)
            for (line in blockedLines) IRenderer.emitLine(bufferBuilder, event.getModelViewStack(), line.first(), line.second(), settings.pathRenderLineWidthPixels.value)
            IRenderer.endLines(bufferBuilder, settings.renderPathIgnoreDepth.value)
        }
        val simulation = simulationLine
        if (simulation != null && Baritone.settings().elytraRenderSimulation.value) {
            val bufferBuilder = IRenderer.startLines(theme.secondary.toAwtColor(), 230f / 255f)
            val offset = ctx.player().getPosition(event.getPartialTicks())
            for (i in 0 until simulation.size - 1) {
                val src = simulation[i].add(offset)
                val dst = simulation[i + 1].add(offset)
                IRenderer.emitLine(bufferBuilder, event.getModelViewStack(), src, dst, settings.pathRenderLineWidthPixels.value)
            }
            IRenderer.endLines(bufferBuilder, settings.renderPathIgnoreDepth.value)
        }
    }
    fun onChunkEvent(event: ChunkEvent) {
        if (event.isPostPopulate() && npfContext != null) {
            val chunk = ctx.world().getChunk(event.getX(), event.getZ())
            npfContext.queueForPacking(chunk)
        }
    }
    fun onBlockChange(event: BlockChangeEvent) { npfContext.queueBlockUpdate(event) }
    fun onReceivePacket(event: PacketEvent) {
        if (event.getPacket() is ClientboundPlayerPositionPacket) ctx.minecraft().execute {
            if (isCurrent()) remainingSetBackTicks = Baritone.settings().elytraFireworkSetbackUseDelay.value
        }
    }
    fun pathTo() {
        if (!Baritone.settings().elytraAutoJump.value || ctx.player().isFallFlying()) pathManager.pathToDestination()
    }
    fun stop() {
        stopped = true
        solver?.cancel(true)
        solverExecutor.shutdownNow()
        pendingSolution = null
        solveNextTick = false
        controlledMotion = null
        invTransactionQueue.clear()
        pathManager.clear()
    }

    fun destroy() {
        stop()
        try {
            solverExecutor.awaitTermination(5, TimeUnit.SECONDS)
        } catch (exception: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
    fun onTick() {
        if (!isCurrent()) return
        if (npfContext.tryAcquireReadLock()) {
            try { onTick0() } finally { npfContext.releaseReadLock() }
        }
        val now = System.currentTimeMillis()
        if ((now - timeLastCacheCull) / 1000 > Baritone.settings().elytraTimeBetweenCacheCullSecs.value) {
            npfContext.queueCacheCulling(ctx.player().chunkPosition().x(), ctx.player().chunkPosition().z(), Baritone.settings().elytraCacheCullDistance.value)
            timeLastCacheCull = now
        }
    }
    private fun onTick0() {
        pendingSolution = null
        val solver = solver
        if (solver != null) {
            if (solver.isDone) {
                try { pendingSolution = solver.get() } catch (ignored: Exception) {} finally { this.solver = null }
            } else {
                solver.cancel(true)
                this.solver = null
            }
        }
        tickInventoryTransactions()
        if (remainingFireworkTicks > 0) remainingFireworkTicks--
        if (remainingSetBackTicks > 0) remainingSetBackTicks--
        if (!getAttachedFirework().isPresent) minimumBoostTicks = 0
        clearLines.clear()
        blockedLines.clear()
        visiblePath = null
        simulationLine = null
        aimPos = null
        val path = pathManager.getPath()
        if (path.isEmpty()) return
        else if (destination == null) { pathManager.clear(); return }
        bsi = BlockStateInterface(ctx)
        pathManager.tick()
        val playerNear = pathManager.getNear()
        visiblePath = path.subList(Math.max(playerNear - 30, 0), Math.min(playerNear + 100, path.size))
    }
    fun tick() {
        if (!isCurrent()) return
        val player = ctx.player()
        val elytraFlyActive = ElytraFlyModule.canControl(player)
        if (pathManager.getPath().isEmpty()) {
            controlledMotion = if (elytraFlyActive) Vec3.ZERO else null
            return
        }
        trySwapElytra()
        if (player.horizontalCollision) logVerbose("hbonk")
        if (player.verticalCollision) logVerbose("vbonk")
        val solverContext = SolverContext(false)
        if (elytraFlyActive) {
            solveNextTick = false
            val solution = solveControlledFlight(solverContext)
            controlledMotion = solution?.controlledMotion ?: Vec3.ZERO
            if (solution == null) {
                logVerbose("no controlled flight solution")
                return
            }
            baritone.getLookBehavior().updateTarget(solution.rotation, false)
            aimPos = solution.goingTo?.let { BetterBlockPos(it.x, it.y, it.z) }
            if (ElytraFlyModule.usesFireworks()) {
                baritone.getLookBehavior().deferAction {
                    if (isCurrent()) tickUseFireworks(solverContext.start, solution.goingTo!!,
                        solverContext.boost.isBoosted(), false)
                }
            }
            return
        }
        controlledMotion = null
        solveNextTick = true
        val pending = pendingSolution
        val solution = if (pending != null && pending.context == solverContext) pending else solveAngles(solverContext)
        if (deployedFireworkLastTick) {
            nextTickBoostCounter[if (solverContext.boost.isBoosted()) 1 else 0]++
            deployedFireworkLastTick = false
        }
        val inLava = player.isInLava()
        if (inLava) baritone.getInputOverrideHandler().setInputForceState(Input.JUMP, true)
        if (solution == null) { logVerbose("no solution"); return }
        baritone.getLookBehavior().updateTarget(solution.rotation, false)
        if (!solution.solvedPitch) { logVerbose("no pitch solution, probably gonna crash in a few ticks LOL!!!"); return }
        else aimPos = BetterBlockPos(solution.goingTo!!.x, solution.goingTo.y, solution.goingTo.z)
        baritone.getLookBehavior().deferAction {
            if (isCurrent()) tickUseFireworks(solution.context.start, solution.goingTo!!,
                solution.context.boost.isBoosted(), solution.forceUseFirework || inLava)
        }
    }
    fun onPostTick(event: TickEvent) {
        if (!isCurrent() || baritone.getPathingControlManager().integrationPaused) return
        if (ElytraFlyModule.canControl(ctx.player())) {
            solveNextTick = false
            return
        }
        if (event.getType() === TickEvent.Type.IN && solveNextTick) {
            pathManager.updatePlayerNear()
            val context = SolverContext(true)
            solver = solverExecutor.submit<Solution?> {
                while (!npfContext.tryAcquireReadLock()) {
                    if (Thread.interrupted()) return@submit null
                    LockSupport.parkNanos(100_000L)
                }
                try { solveAngles(context) } finally { npfContext.releaseReadLock() }
            }
            solveNextTick = false
        }
    }
    private fun solveControlledFlight(context: SolverContext): Solution? {
        val path = context.path
        val playerNear = if (landingMode) path.size - 1 else context.playerNear
        val start = context.start
        val (hSpeed, vSpeed) = ElytraFlyModule.controlledSpeeds()
        if (landingMode) {
            val end = path[path.size - 1]
            val surfaceY = end.y + 1.0
            val flatDistance = Math.hypot(end.x + 0.5 - start.x, end.z + 0.5 - start.z)
            if (flatDistance < 0.2 && start.y >= surfaceY - 0.1 && start.y <= surfaceY + 0.4) {
                val destination = Vec3(end.x + 0.5, surfaceY, end.z + 0.5)
                return Solution(context, context.rotation, destination, true, false, Vec3(0.0, -Math.min(vSpeed, 0.08), 0.0))
            }
        }
        val minAvoidance = Baritone.settings().elytraMinimumAvoidance.value
        for (relaxation in 0 until 3) {
            val growth: Double? = if (relaxation == 2) null else if (relaxation == 0) 2 * minAvoidance else minAvoidance
            var i = Math.min(playerNear + 20, path.size - 1)
            while (i >= playerNear) {
                val point = path.getVec(i)
                val dest = if (appendDestination && i == path.size - 1)
                    Vec3(point.x + 0.5, point.y + 1.0001, point.z + 0.5) else point
                if (isHitboxClear(context, dest, growth)) {
                    val step = computeControlledVelocity(start, dest, hSpeed, vSpeed)
                    if (isStepPassable(context.boundingBox, step, context.ignoreLava)) {
                        val rot = RotationUtils.calcRotationFromVec3d(start, dest, ctx.playerRotations())
                        return Solution(context, rot, dest, true, false, step)
                    }
                }
                i--
            }
        }
        val point = path.getVec(playerNear)
        val fallbackDest = if (appendDestination && playerNear == path.size - 1)
            Vec3(point.x + 0.5, point.y + 1.0001, point.z + 0.5) else point
        val fallbackStep = computeControlledVelocity(start, fallbackDest, hSpeed, vSpeed)
        if (isStepPassable(context.boundingBox, fallbackStep, context.ignoreLava)) {
            val rot = RotationUtils.calcRotationFromVec3d(start, fallbackDest, ctx.playerRotations())
            return Solution(context, rot, fallbackDest, true, false, fallbackStep)
        }
        return null
    }
    private fun computeControlledVelocity(from: Vec3, to: Vec3, horizontalSpeed: Double, verticalSpeed: Double): Vec3 {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val dz = to.z - from.z
        val horizDist = Math.hypot(dx, dz)
        val vx: Double
        val vz: Double
        if (horizDist <= 1.0e-6) {
            vx = 0.0
            vz = 0.0
        } else {
            val scale = Math.min(horizontalSpeed, horizDist) / horizDist
            vx = dx * scale
            vz = dz * scale
        }
        val vy = Mth.clamp(dy, -verticalSpeed, verticalSpeed)
        return Vec3(vx, vy, vz)
    }
    private fun isStepPassable(boundingBox: AABB, motion: Vec3, ignoreLava: Boolean): Boolean {
        val inMotion = boundingBox.expandTowards(motion.x, motion.y, motion.z).inflate(0.01)
        val xmin = fastFloor(inMotion.minX); val xmax = fastCeil(inMotion.maxX)
        val ymin = fastFloor(inMotion.minY); val ymax = fastCeil(inMotion.maxY)
        val zmin = fastFloor(inMotion.minZ); val zmax = fastCeil(inMotion.maxZ)
        for (x in xmin until xmax) for (y in ymin until ymax) for (z in zmin until zmax) {
            if (!passable(x, y, z, ignoreLava)) return false
        }
        return true
    }
    private fun solveAngles(context: SolverContext): Solution? {
        val path = context.path
        val playerNear = if (landingMode) path.size - 1 else context.playerNear
        val start = context.start
        var solution: Solution? = null
        for (relaxation in 0 until 3) {
            val heights = if (context.boost.isBoosted()) intArrayOf(20, 10, 5, 0) else intArrayOf(0)
            val lookahead = if (relaxation == 0) 2 else 3
            val minStep = playerNear
            var i = Math.min(playerNear + 20, path.size - 1)
            while (i >= minStep) {
                if (Thread.interrupted()) return null
                val candidates = ArrayList<Pair<Vec3, Int>>()
                for (dy in heights) {
                    if (relaxation == 0 || i == minStep) candidates.add(Pair(path.getVec(i), dy))
                    else if (relaxation == 1) {
                        val interps = doubleArrayOf(1.0, 0.75, 0.5, 0.25)
                        for (interp in interps) {
                            val dest = if (interp == 1.0) path.getVec(i) else path.getVec(i).scale(interp).add(path.getVec(i - 1).scale(1.0 - interp))
                            candidates.add(Pair(dest, dy))
                        }
                    } else {
                        val delta = path.getVec(i).subtract(path.getVec(i - 1))
                        val steps = fastFloor(delta.length())
                        val step = delta.normalize()
                        var stepped = path.getVec(i)
                        for (interp in 0 until steps) { candidates.add(Pair(stepped, dy)); stepped = stepped.subtract(step) }
                    }
                }
                for (candidate in candidates) {
                    val augment = candidate.second()
                    var dest = candidate.first().add(0.0, augment.toDouble(), 0.0)
                    if (landingMode) dest = dest.add(0.5, 0.5, 0.5)
                    if (augment != 0) {
                        if (i + lookahead >= path.size) continue
                        if (start.distanceTo(dest) < 40) {
                            if (!clearView(dest, path.getVec(i + lookahead).add(0.0, augment.toDouble(), 0.0), false) || !clearView(dest, path.getVec(i + lookahead), false)) continue
                        } else if (!clearView(dest, path.getVec(i), false)) continue
                    }
                    val minAvoidance = Baritone.settings().elytraMinimumAvoidance.value
                    val growth: Double? = if (relaxation == 2) null else if (relaxation == 0) 2 * minAvoidance else minAvoidance
                    if (isHitboxClear(context, dest, growth)) {
                        val yaw = RotationUtils.calcRotationFromVec3d(start, dest, context.rotation).getYaw()
                        val pitch = solvePitch(context, dest, relaxation)
                        if (pitch == null) { solution = Solution(context, Rotation(yaw, context.rotation.getPitch()), null, false, false); continue }
                        return Solution(context, Rotation(yaw, pitch.first()), dest, true, pitch.second())
                    }
                }
                i--
            }
        }
        return solution
    }
    private fun tickUseFireworks(start: Vec3, goingTo: Vec3, isBoosted: Boolean, forceUseFirework: Boolean) {
        if (remainingSetBackTicks > 0) { logDebug("waiting for elytraFireworkSetbackUseDelay: $remainingSetBackTicks"); return }
        if (landingMode) return
        val useOnDescend = !Baritone.settings().elytraConserveFireworks.value || ctx.player().position().y < goingTo.y + 5
        val currentSpeed = Vec3(ctx.player().getDeltaMovement().x,
            if (ctx.player().position().y < goingTo.y) Math.max(0.0, ctx.player().getDeltaMovement().y) else ctx.player().getDeltaMovement().y,
            ctx.player().getDeltaMovement().z).lengthSqr()
        val elytraFireworkSpeed = Baritone.settings().elytraFireworkSpeed.value
        if (remainingFireworkTicks <= 0 && (forceUseFirework || (!isBoosted && useOnDescend && (ctx.player().position().y < goingTo.y - 5 || start.distanceTo(Vec3(goingTo.x + 0.5, ctx.player().position().y, goingTo.z + 0.5)) > 5) && currentSpeed < elytraFireworkSpeed * elytraFireworkSpeed))) {
            if (!baritone.getInventoryBehavior().throwaway(true, ::isBoostingFireworks) && !baritone.getInventoryBehavior().throwaway(true, ::isFireworks)) { logDirect("no fireworks"); return }
            logVerbose("attempting to use firework" + if (forceUseFirework) " (forced)" else "")
            ctx.playerController().processRightClick(ctx.player(), ctx.world(), InteractionHand.MAIN_HAND)
            minimumBoostTicks = 10 * (1 + getFireworkBoost(ctx.player().getItemInHand(InteractionHand.MAIN_HAND)).orElse(0))
            remainingFireworkTicks = 10
            deployedFireworkLastTick = true
        }
    }
    private inner class SolverContext(async: Boolean) {
        @JvmField val path = pathManager.getPath()
        @JvmField val playerNear = pathManager.getNear()
        @JvmField val start: Vec3 = ctx.playerFeetAsVec()
        @JvmField val motion: Vec3 = ctx.playerMotion()
        @JvmField val boundingBox: AABB = ctx.player().getBoundingBox()
        @JvmField val ignoreLava = ctx.player().isInLava()
        @JvmField val boost: FireworkBoost
        @JvmField val aimProcessor: IAimProcessor
        @JvmField val rotation: Rotation = ctx.playerRotations()
        @JvmField val booster = if (ElytraBoosterModule.isEnabled() && !ElytraFlyModule.isEnabled())
            ElytraBoosterModule.snapshotBoostModel(ctx.player()) else null
        @JvmField val boosterGrim: Boolean = booster?.mode == "Grim" && ElytraBoosterModule.canSimulateGrim(ctx.player())
        @JvmField val previousLook: Vec3 = if (boosterGrim) ElytraBoosterModule.previousLookVector() else Vec3.ZERO
        @JvmField val latencyTicks: Int = ((ctx.player().connection.getPlayerInfo(ctx.player().uuid)?.latency ?: 150).coerceAtLeast(0) + 49) / 50
        init {
            val rocket = getAttachedFirework().orElse(null)
            val fireworkAge = rocket?.let { (it as FireworkRocketEntityAccessor).`ancient$getLife`() }
            val fireworkTicksExisted: Int? = if (async && deployedFireworkLastTick && rocket == null) {
                val counter = nextTickBoostCounter
                if (counter[1] > counter[0]) 0 else null
            } else fireworkAge
            val boostTicks = rocket?.let { 10 * (1 + getFireworkBoost(it.item).orElse(0)) } ?: minimumBoostTicks
            boost = FireworkBoost(fireworkTicksExisted, boostTicks)
            val aim = baritone.getLookBehavior().getAimProcessor().fork()
            if (async) aim.advance(1)
            aimProcessor = aim
        }
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other == null || other.javaClass != javaClass) return false
            other as SolverContext
            return path === other.path && playerNear == other.playerNear && start == other.start && motion == other.motion && boundingBox == other.boundingBox && ignoreLava == other.ignoreLava && boost == other.boost && booster == other.booster && boosterGrim == other.boosterGrim && previousLook == other.previousLook && latencyTicks == other.latencyTicks
        }
    }
    private class FireworkBoost(private val fireworkTicksExisted: Int?, private val minimumBoostTicks: Int) {
        private val maximumBoostTicks = minimumBoostTicks + 11
        fun isBoosted(): Boolean = fireworkTicksExisted != null
        fun getGuaranteedBoostTicks(): Int = if (isBoosted()) Math.max(0, minimumBoostTicks - fireworkTicksExisted!!) else 0
        fun getMaximumBoostTicks(): Int = if (isBoosted()) Math.max(0, maximumBoostTicks - fireworkTicksExisted!!) else 0
        fun grimStrength(offset: Int, delay: Int, latencyTicks: Int): Double {
            val age = if (fireworkTicksExisted != null) fireworkTicksExisted + offset else offset - delay
            val lifetime = if (minimumBoostTicks > 0) minimumBoostTicks else 10
            return GrimElytraBoost.strength(age, lifetime, latencyTicks)
        }
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other == null || other.javaClass != javaClass) return false
            other as FireworkBoost
            if (!isBoosted() && !other.isBoosted()) return true
            return fireworkTicksExisted == other.fireworkTicksExisted && minimumBoostTicks == other.minimumBoostTicks && maximumBoostTicks == other.maximumBoostTicks
        }
    }
    private class PitchResult(@JvmField val pitch: Float, @JvmField val dot: Double, @JvmField val steps: List<Vec3>)
    private class Solution(@JvmField val context: SolverContext, @JvmField val rotation: Rotation, @JvmField val goingTo: Vec3?, @JvmField val solvedPitch: Boolean, @JvmField val forceUseFirework: Boolean, @JvmField val controlledMotion: Vec3? = null)
    private fun getAttachedFirework(): Optional<FireworkRocketEntity> = ctx.entitiesStream()
        .filter { it is FireworkRocketEntity }
        .filter { (it as IFireworkRocketEntity).getBoostedEntity() == ctx.player() }
        .map { it as FireworkRocketEntity }.findFirst()
    private fun isHitboxClear(context: SolverContext, dest: Vec3, growAmount: Double?): Boolean {
        val start = context.start
        val ignoreLava = context.ignoreLava
        if (!clearView(start, dest, ignoreLava)) return false
        if (growAmount == null) return true
        val bb = context.boundingBox.inflate(growAmount)
        val ox = dest.x - start.x; val oy = dest.y - start.y; val oz = dest.z - start.z
        val src = doubleArrayOf(
            bb.minX, bb.minY, bb.minZ,
            bb.minX, bb.minY, bb.maxZ,
            bb.minX, bb.maxY, bb.minZ,
            bb.minX, bb.maxY, bb.maxZ,
            bb.maxX, bb.minY, bb.minZ,
            bb.maxX, bb.minY, bb.maxZ,
            bb.maxX, bb.maxY, bb.minZ,
            bb.maxX, bb.maxY, bb.maxZ)
        val dst = doubleArrayOf(
            bb.minX + ox, bb.minY + oy, bb.minZ + oz,
            bb.minX + ox, bb.minY + oy, bb.maxZ + oz,
            bb.minX + ox, bb.maxY + oy, bb.minZ + oz,
            bb.minX + ox, bb.maxY + oy, bb.maxZ + oz,
            bb.maxX + ox, bb.minY + oy, bb.minZ + oz,
            bb.maxX + ox, bb.minY + oy, bb.maxZ + oz,
            bb.maxX + ox, bb.maxY + oy, bb.minZ + oz,
            bb.maxX + ox, bb.maxY + oy, bb.maxZ + oz)
        if (Baritone.settings().elytraRenderHitboxRaytraces.value) {
            var clear = true
            for (i in 0 until 8) {
                val s = Vec3(src[i * 3], src[i * 3 + 1], src[i * 3 + 2])
                val d = Vec3(dst[i * 3], dst[i * 3 + 1], dst[i * 3 + 2])
                if (!clearView(s, d, false)) clear = false
            }
            return clear
        }
        return raytrace(8, src, dst, NetherPathfinderContext.Visibility.ALL)
    }
    fun clearView(start: Vec3, dest: Vec3, ignoreLava: Boolean): Boolean {
        val clear = if (!ignoreLava) start == dest || raytrace(start, dest)
            else ctx.world().clip(ClipContext(start, dest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player())).getType() === HitResult.Type.MISS
        if (Baritone.settings().elytraRenderRaytraces.value) (if (clear) clearLines else blockedLines).add(Pair(start, dest))
        return clear
    }
    private fun interface IntTriFunction<T> {
        fun apply(first: Int, second: Int, third: Int): T
    }
    private class IntTriple(@JvmField val first: Int, @JvmField val second: Int, @JvmField val third: Int)
    private fun solvePitch(context: SolverContext, goal: Vec3, relaxation: Int): Pair<Float, Boolean>? {
        val desperate = relaxation == 2
        val goodPitch = RotationUtils.calcRotationFromVec3d(context.start, goal, context.rotation).getPitch()
        val pitches = pitchesToSolveFor(goodPitch, desperate)
        val solve = IntTriFunction<PitchResult?> { ticks, ticksBoosted, ticksBoostDelay -> solvePitch(context, goal, relaxation, pitches.iterator(), ticks, ticksBoosted, ticksBoostDelay) }
        val tests = ArrayList<IntTriple>()
        if (context.boost.isBoosted()) {
            val guaranteed = context.boost.getGuaranteedBoostTicks()
            if (guaranteed == 0) {
                val lookahead = Math.max(4, 10 - context.boost.getMaximumBoostTicks())
                tests.add(IntTriple(lookahead, 1, 0))
            } else if (guaranteed <= 5) tests.add(IntTriple(guaranteed + 5, guaranteed, 0))
            else tests.add(IntTriple(guaranteed + 1, guaranteed, 0))
        }
        val ticks = if (desperate) 3 else if (context.boost.isBoosted()) Math.max(5, context.boost.getGuaranteedBoostTicks()) else Baritone.settings().elytraSimulationTicks.value
        tests.add(IntTriple(ticks, if (context.boost.isBoosted()) ticks else 0, 0))
        val result = tests.stream().map { solve.apply(it.first, it.second, it.third) }.filter { it != null }.findFirst()
        if (result.isPresent) return Pair(result.get()!!.pitch, false)
        if (desperate) {
            val testsBoost = ArrayList<IntTriple>()
            testsBoost.add(IntTriple(ticks, 10, 3))
            testsBoost.add(IntTriple(ticks, 10, 2))
            testsBoost.add(IntTriple(ticks, 10, 1))
            val resultBoost = testsBoost.stream().map { solve.apply(it.first, it.second, it.third) }.filter { it != null }.findFirst()
            if (resultBoost.isPresent) return Pair(resultBoost.get()!!.pitch, true)
        }
        return null
    }
    private fun solvePitch(context: SolverContext, goal: Vec3, relaxation: Int, pitches: FloatIterator, ticks: Int, ticksBoosted: Int, ticksBoostDelay: Int): PitchResult? {
        val goalDelta = goal.subtract(context.start)
        val goalDirection = goalDelta.normalize()
        val bestResults = ArrayDeque<PitchResult>()
        while (pitches.hasNext()) {
            val pitch = pitches.nextFloat()
            val displacement = simulate(context, goalDelta, pitch, ticks, ticksBoosted, ticksBoostDelay) ?: continue
            val last = displacement[displacement.size - 1]
            var goodness = goalDirection.dot(last.normalize())
            if (landingMode) goodness = -goalDelta.subtract(last).length()
            val bestSoFar = bestResults.peek()
            if (bestSoFar == null || goodness > bestSoFar.dot) bestResults.push(PitchResult(pitch, goodness, displacement))
        }
        outer@ for (result in bestResults) {
            if (relaxation < 2) {
                var i = result.steps.size - 1
                while (i >= 1) {
                    if (!clearView(context.start.add(result.steps[i]), goal, context.ignoreLava)) continue@outer
                    i--
                }
            } else if (!clearView(context.start.add(result.steps[result.steps.size - 1]), goal, context.ignoreLava)) continue
            simulationLine = result.steps
            return result
        }
        return null
    }
    private fun simulate(context: SolverContext, goalDelta: Vec3, pitch: Float, ticks: Int, ticksBoosted: Int, ticksBoostDelay: Int): List<Vec3>? {
        val aimProcessor = context.aimProcessor.fork()
        var delta = goalDelta
        var motion = context.motion
        var hitbox = context.boundingBox
        val displacement = ArrayList<Vec3>(ticks + 1)
        displacement.add(Vec3.ZERO)
        var remainingTicksBoosted = ticksBoosted
        var prevLook = context.previousLook
        for (i in 0 until ticks) {
            if (delta.lengthSqr() < 1) break
            val rotation = aimProcessor.nextRotation(RotationUtils.calcRotationFromVec3d(Vec3.ZERO, delta, context.rotation).withPitch(pitch))
            val lookDirection = RotationUtils.calcLookDirectionFromRotation(rotation)
            motion = step(motion, lookDirection, rotation.getPitch())
            val grimStrength = if (context.boosterGrim && (context.boost.isBoosted() || i >= ticksBoostDelay))
                context.boost.grimStrength(i, ticksBoostDelay, context.latencyTicks) else 0.0
            if (context.boosterGrim && remainingTicksBoosted > 0) {
                motion = GrimElytraBoost.movement(motion, lookDirection, prevLook, grimStrength)
            }
            delta = delta.subtract(motion)
            val inMotion = hitbox.expandTowards(motion.x, motion.y, motion.z).inflate(0.01)
            val xmin = fastFloor(inMotion.minX); val xmax = fastCeil(inMotion.maxX)
            val ymin = fastFloor(inMotion.minY); val ymax = fastCeil(inMotion.maxY)
            val zmin = fastFloor(inMotion.minZ); val zmax = fastCeil(inMotion.maxZ)
            for (x in xmin until xmax) for (y in ymin until ymax) for (z in zmin until zmax) if (!passable(x, y, z, context.ignoreLava)) return null
            hitbox = hitbox.move(motion)
            displacement.add(displacement[displacement.size - 1].add(motion))
            if (i >= ticksBoostDelay && remainingTicksBoosted-- > 0) {
                val booster = context.booster
                motion = if (context.boosterGrim) {
                    GrimElytraBoost.boost(motion, lookDirection, prevLook, grimStrength)
                } else if (booster != null && booster.mode != "Grim") {
                    val falling = motion.y <= 0.0
                    val boostXZ = booster.speedXZ(rotation.getYaw(), rotation.getPitch(), falling)
                    val boostY = booster.speedY(rotation.getYaw(), rotation.getPitch(), falling)
                    motion.add(
                        lookDirection.x * 0.1 + (lookDirection.x * boostXZ - motion.x) * 0.5,
                        lookDirection.y * 0.1 + (lookDirection.y * boostY - motion.y) * 0.5,
                        lookDirection.z * 0.1 + (lookDirection.z * boostXZ - motion.z) * 0.5
                    )
                } else {
                    motion.add(
                        lookDirection.x * 0.1 + (lookDirection.x * 1.5 - motion.x) * 0.5,
                        lookDirection.y * 0.1 + (lookDirection.y * 1.5 - motion.y) * 0.5,
                        lookDirection.z * 0.1 + (lookDirection.z * 1.5 - motion.z) * 0.5
                    )
                }
            }
            prevLook = lookDirection
        }
        return displacement
    }
    private fun passable(x: Int, y: Int, z: Int, ignoreLava: Boolean): Boolean {
        if (ignoreLava) {
            val state = bsi!!.get0(x, y, z)
            return state.isAir() || MovementHelper.isLava(state)
        }
        return passable(x, y, z)
    }
    private fun tickInventoryTransactions() {
        if (invTickCountdown <= 0) {
            val r = invTransactionQueue.poll()
            if (r != null) { r.run(); invTickCountdown = Baritone.settings().ticksBetweenInventoryMoves.value }
        }
        if (invTickCountdown > 0) invTickCountdown--
    }
    private fun queueWindowClick(windowId: Int, slotId: Int, button: Int, type: ContainerInput) {
        invTransactionQueue.add { ctx.playerController().windowClick(windowId, slotId, button, type, ctx.player()) }
    }
    private fun findGoodElytra(): Int {
        val invy = ctx.player().getInventory().getNonEquipmentItems()
        for (i in 0 until invy.size) {
            val slot = invy[i]
            if (slot.getItem() === Items.ELYTRA && slot.getMaxDamage() - slot.getDamageValue() > Baritone.settings().elytraMinimumDurability.value) return i
        }
        return -1
    }
    private fun trySwapElytra() {
        if (!Baritone.settings().elytraAutoSwap.value || invTransactionQueue.isNotEmpty()) return
        val chest = ctx.player().getItemBySlot(EquipmentSlot.CHEST)
        if (chest.getItem() !== Items.ELYTRA || chest.getMaxDamage() - chest.getDamageValue() > Baritone.settings().elytraMinimumDurability.value) return
        val goodElytraSlot = findGoodElytra()
        if (goodElytraSlot != -1) {
            val CHEST_SLOT = 6
            val slotId = if (goodElytraSlot < 9) goodElytraSlot + 36 else goodElytraSlot
            queueWindowClick(ctx.player().inventoryMenu.containerId, slotId, 0, ContainerInput.PICKUP)
            queueWindowClick(ctx.player().inventoryMenu.containerId, CHEST_SLOT, 0, ContainerInput.PICKUP)
            queueWindowClick(ctx.player().inventoryMenu.containerId, slotId, 0, ContainerInput.PICKUP)
        }
    }
    fun logVerbose(message: String) { if (Baritone.settings().elytraChatSpam.value) logDebug(message) }
    private fun fixDestination(dst: BetterBlockPos): BetterBlockPos {
        if (ctx.world().dimension() === Level.NETHER) {
            if (ctx.player().getY() >= 128 && dst.y < 128) return BetterBlockPos(dst.x, 128, dst.z)
            else if (ctx.player().getY() < 128 && dst.y >= 128) return BetterBlockPos(dst.x, 64, dst.z)
        }
        return dst
    }
    private fun destinationFixed(): BetterBlockPos = fixDestination(destination)
    fun raytrace(startX: Double, startY: Double, startZ: Double, endX: Double, endY: Double, endZ: Double): Boolean {
        val maxHeight = npfContext.minY + npfContext.getMaxHeight()
        val minHeight = npfContext.minY
        val isOOB = startY >= maxHeight || endY >= maxHeight || startY < minHeight || endY < minHeight
        if (isOOB) {
            val start = Vec3(startX, startY, startZ)
            val end = Vec3(endX, endY, endZ)
            return ctx.world().clip(ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player())).getType() === HitResult.Type.MISS
        }
        return npfContext.raytrace(startX, startY, startZ, endX, endY, endZ)
    }
    fun raytrace(start: Vec3, end: Vec3): Boolean {
        val maxHeight = npfContext.minY + npfContext.getMaxHeight()
        val minHeight = npfContext.minY
        val isOOB = start.y >= maxHeight || end.y >= maxHeight || start.y < minHeight || end.y < minHeight
        if (isOOB) return ctx.world().clip(ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player())).getType() === HitResult.Type.MISS
        return npfContext.raytrace(start.x, start.y, start.z, end.x, end.y, end.z)
    }
    fun raytrace(count: Int, src: DoubleArray, dst: DoubleArray, visibility: Int): Boolean {
        if (src.size != count * 3 || src.size != dst.size) throw IllegalArgumentException("Expected source and dst to have length of " + count * 3)
        val maxHeight = npfContext.minY + npfContext.getMaxHeight()
        var isOOB = false
        var i = 1
        while (i < src.size) {
            if (src[i] >= maxHeight || src[i] < npfContext.minY || dst[i] >= maxHeight || dst[i] < npfContext.minY) { isOOB = true; break }
            i += 3
        }
        if (isOOB) {
            for (j in 0 until count) {
                val start = Vec3(src[j * 3], src[j * 3 + 1], src[j * 3 + 2])
                val end = Vec3(dst[j * 3], dst[j * 3 + 1], dst[j * 3 + 2])
                val clear = ctx.world().clip(ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.player())).getType() === HitResult.Type.MISS
                when (visibility) {
                    NetherPathfinderContext.Visibility.ALL -> if (!clear) return false
                    NetherPathfinderContext.Visibility.NONE -> if (clear) return false
                    NetherPathfinderContext.Visibility.ANY -> if (clear) return true
                    else -> throw IllegalArgumentException("Unknown visibility: $visibility")
                }
            }
            return visibility != NetherPathfinderContext.Visibility.ANY
        }
        return npfContext.raytrace(count, src, dst, visibility)
    }
    fun passable(x: Int, y: Int, z: Int): Boolean {
        if (y >= npfContext.minY + npfContext.getMaxHeight() || y < npfContext.minY) return true
        return npfContext.passable(x, y, z)
    }
    companion object {
        @JvmStatic fun isFireworks(itemStack: ItemStack): Boolean {
            if (itemStack.getItem() !== Items.FIREWORK_ROCKET) return false
            val fw = itemStack.get(DataComponents.FIREWORKS)
            return fw != null && fw.explosions().isEmpty()
        }
        @JvmStatic private fun isBoostingFireworks(itemStack: ItemStack): Boolean = getFireworkBoost(itemStack).isPresent
        @JvmStatic private fun getFireworkBoost(itemStack: ItemStack): OptionalInt {
            val fw = itemStack.get(DataComponents.FIREWORKS)
            if (fw != null && fw.explosions().isEmpty()) return OptionalInt.of(fw.flightDuration())
            return OptionalInt.empty()
        }
        @JvmStatic private fun pitchesToSolveFor(goodPitch: Float, desperate: Boolean): FloatArrayList {
            val minPitch = if (desperate) -90f else Math.max(goodPitch - Baritone.settings().elytraPitchRange.value, -89f)
            val maxPitch = if (desperate) 90f else Math.min(goodPitch + Baritone.settings().elytraPitchRange.value, 89f)
            val pitchValues: FloatArrayList = FloatArrayList(fastCeil((maxPitch - minPitch).toDouble()) + 1)
            var pitch = goodPitch
            while (pitch <= maxPitch) { pitchValues.add(pitch); pitch++ }
            pitch = goodPitch - 1
            while (pitch >= minPitch) { pitchValues.add(pitch); pitch-- }
            return pitchValues
        }
        @JvmStatic private fun step(motion: Vec3, lookDirection: Vec3, pitch: Float): Vec3 {
            var motionX = motion.x; var motionY = motion.y; var motionZ = motion.z
            val pitchRadians = pitch * RotationUtils.DEG_TO_RAD_F
            val pitchBase2 = Math.sqrt(lookDirection.x * lookDirection.x + lookDirection.z * lookDirection.z)
            val flatMotion = Math.sqrt(motionX * motionX + motionZ * motionZ)
            val thisIsAlwaysOne = lookDirection.length()
            var pitchBase3 = Mth.cos(pitchRadians.toDouble())
            pitchBase3 = (pitchBase3.toDouble() * pitchBase3.toDouble() * Math.min(1.0, thisIsAlwaysOne / 0.4)).toFloat()
            motionY += -0.08 + pitchBase3.toDouble() * 0.06
            if (motionY < 0 && pitchBase2 > 0) {
                val speedModifier = motionY * -0.1 * pitchBase3.toDouble()
                motionY += speedModifier
                motionX += lookDirection.x * speedModifier / pitchBase2
                motionZ += lookDirection.z * speedModifier / pitchBase2
            }
            if (pitchRadians < 0) {
                val anotherSpeedModifier = flatMotion * (-Mth.sin(pitchRadians.toDouble())).toDouble() * 0.04
                motionY += anotherSpeedModifier * 3.2
                motionX -= lookDirection.x * anotherSpeedModifier / pitchBase2
                motionZ -= lookDirection.z * anotherSpeedModifier / pitchBase2
            }
            if (pitchBase2 > 0) {
                motionX += (lookDirection.x / pitchBase2 * flatMotion - motionX) * 0.1
                motionZ += (lookDirection.z / pitchBase2 * flatMotion - motionZ) * 0.1
            }
            motionX *= 0.99f.toDouble()
            motionY *= 0.98f.toDouble()
            motionZ *= 0.99f.toDouble()
            return Vec3(motionX, motionY, motionZ)
        }
    }
}
