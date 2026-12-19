package meow.ancient.client.util.combat

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.event.EventManager
import meow.ancient.event.events.PacketSentEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PlayerMovementSentEvent
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.BlockTags
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket
import net.minecraft.world.entity.boss.enderdragon.EndCrystal
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CandleCakeBlock
import net.minecraft.world.level.block.SweetBerryBushBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.VoxelShape
import sweetie.evaware.flora.api.Commando
import net.minecraft.util.Mth
import kotlin.math.abs

/** Before flying, interactions use the position and look the server already knows. */
class AuraActionQueue(private var owner: Any, private val flushAfterMovement: Boolean = false) {
    private var player: LocalPlayer? = null
    private var level: ClientLevel? = null
    private var sentRotation = Rotation(0f, 0f)
    private var sentPosition = Vec3.ZERO
    private var hasMovement = false
    private var sentYawDelta = 0f
    private var lastPlaceYawDelta = Float.NaN
    private var rotated = false
    private var awaitingPlaceLook = false
    private var pending: (() -> Unit)? = null
    private var pendingReady: (() -> Boolean)? = null
    private val serverEyes get() = sentPosition.add(0.0, player?.eyeHeight?.toDouble() ?: 0.0, 0.0)

    init { EventManager.register(this) }

    fun beginTick() {
        pending = null
        pendingReady = null
        syncContext()
    }

    internal fun changeOwner(newOwner: Any) {
        if (owner == newOwner) return
        pending = null
        pendingReady = null
        owner = newOwner
    }

    private fun syncContext() {
        if (player !== mc.player || level !== mc.level) {
            reset()
            player = mc.player
            level = mc.level
            sentPosition = player?.position() ?: Vec3.ZERO
            sentRotation = Rotation(RotationManager.clientYaw, RotationManager.clientPitch)
        }
    }

    fun reset() {
        pending = null
        pendingReady = null
        player = null
        level = null
        hasMovement = false
        sentYawDelta = 0f
        lastPlaceYawDelta = Float.NaN
        rotated = false
        awaitingPlaceLook = false
    }

    @Commando(priority = -128)
    fun onPacket(event: PacketSentEvent) {
        if (!mc.isSameThread) return
        if (event.packet is ServerboundUseItemOnPacket
            && ActionCoordinator.resolveOwner() == ActionCoordinator.resolveOwner(owner)) {
            awaitingPlaceLook = true
            return
        }
        if (event.packet is ServerboundClientTickEndPacket) {
            finishPlaceLook()
            return
        }
        if (event.packet is ServerboundUseItemPacket) {
            syncContext()
            sentRotation = Rotation(Mth.wrapDegrees(event.packet.yRot()), Mth.wrapDegrees(event.packet.xRot()))
            return
        }
        val packet = event.packet as? ServerboundMovePlayerPacket ?: return
        syncContext()
        if (player == null || level == null) return
        if (packet.hasRotation()) {
            sentYawDelta = abs(Mth.wrapDegrees(packet.getYRot(sentRotation.yaw) - sentRotation.yaw))
            rotated = true
        }
        sentRotation = Rotation(packet.getYRot(sentRotation.yaw), packet.getXRot(sentRotation.pitch))
        sentPosition = Vec3(packet.getX(sentPosition.x), packet.getY(sentPosition.y), packet.getZ(sentPosition.z))
        hasMovement = true
        finishPlaceLook()
    }

    private fun finishPlaceLook() {
        if (!awaitingPlaceLook) return
        if (rotated) lastPlaceYawDelta = sentYawDelta
        rotated = false
        awaitingPlaceLook = false
    }

    @Commando(priority = -128)
    fun onPreMovement(event: PlayerPreMovementEvent) {
        if (flushAfterMovement) {
            flushReady()
            return
        }
        val action = pending ?: return
        pending = null
        pendingReady = null
        if (player !== mc.player || level !== mc.level || !hasMovement || !ActionCoordinator.canAct(owner)) return
        ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(owner)) { action() }
    }

    @Commando(priority = -128)
    fun onMovementSent(event: PlayerMovementSentEvent) {
        if (flushAfterMovement) flushReady()
    }

    private fun flushReady() {
        val action = pending ?: return
        if (player !== mc.player || level !== mc.level || !hasMovement || !ActionCoordinator.canAct(owner)
            || pendingReady?.invoke() != true) return
        pending = null
        pendingReady = null
        ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(owner)) { action() }
    }

    /** Placement can precede local jump/collision physics when the previously sent look already matches. */
    fun placeBeforePhysics(): Boolean {
        val action = pending ?: return false
        if (player !== mc.player || level !== mc.level || !hasMovement || !ActionCoordinator.canAct(owner)
            || pendingReady?.invoke() != true) return false
        pending = null
        pendingReady = null
        ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(owner)) { action() }
        return true
    }

    fun block(hit: BlockHitResult, range: Double, rotations: Boolean, moveFix: MoveFixMode,
              exactFace: Boolean = false, wallCheck: Boolean = true, throughWalls: Boolean = false,
              action: (BlockHitResult) -> Unit): Boolean {
        if (!prepareBlock(hit, range, rotations, moveFix, exactFace, wallCheck, throughWalls)) return false
        pendingReady = { blockHit(hit, range, exactFace, wallCheck, throughWalls) != null }
        pending = { blockHit(hit, range, exactFace, wallCheck, throughWalls)?.let(action) }
        return true
    }

    fun prepareBlock(hit: BlockHitResult, range: Double, rotations: Boolean, moveFix: MoveFixMode,
                     exactFace: Boolean = false, wallCheck: Boolean = true, throughWalls: Boolean = false): Boolean {
        val current = player ?: return false
        val reach = minOf(range, current.blockInteractionRange())
        val accepts: (Rotation) -> Boolean = { rotation ->
            val actual = trace(serverEyes, rotation, reach, hit.blockPos.takeIf { !wallCheck || throughWalls })
            actual != null && actual.blockPos == hit.blockPos && (!exactFace || actual.direction == hit.direction)
                && current.eyePosition.distanceToSqr(actual.location) <= reach * reach
        }
        if (!rotations) return true
        var rotation: Rotation? = null
        visibleHit(current, hit.blockPos, range, hit.direction.takeIf { exactFace }, wallCheck,
            eyes = serverEyes, preferred = hit.location, secondaryEyes = current.eyePosition, throughWalls = throughWalls) { candidate ->
            rotation = aimingRotation(blockAimPoint(candidate), accepts)
            rotation != null
        } ?: return false
        applyAim(rotation ?: return false, moveFix)
        return true
    }

    /** Refresh supports from the same eye position that will be used to send the interaction. */
    fun placementHit(pos: BlockPos, range: Double, wallCheck: Boolean = true, rotations: Boolean = false,
                     overrides: Map<BlockPos, BlockState> = emptyMap(), throughWalls: Boolean = false): BlockHitResult? {
        val current = player ?: return null
        val reach = minOf(range, current.blockInteractionRange())
        return Companion.placementHit(current, pos, range, wallCheck, overrides, eyes = serverEyes,
            secondaryEyes = current.eyePosition, throughWalls = throughWalls) { hit ->
            !rotations || aimingRotation(blockAimPoint(hit)) { rotation ->
                val actual = trace(serverEyes, rotation, reach, hit.blockPos.takeIf { !wallCheck || throughWalls }, overrides)
                actual != null && actual.blockPos == hit.blockPos && actual.direction == hit.direction
                    && current.eyePosition.distanceToSqr(actual.location) <= reach * reach
            } != null
        }
    }

    fun visibleHit(pos: BlockPos, range: Double, wallCheck: Boolean = true, preferred: Vec3? = null,
                   rotations: Boolean = false, overrides: Map<BlockPos, BlockState> = emptyMap(),
                   throughWalls: Boolean = false): BlockHitResult? {
        val current = player ?: return null
        val reach = minOf(range, current.blockInteractionRange())
        return Companion.visibleHit(current, pos, range, wallCheck = wallCheck, overrides = overrides, eyes = serverEyes,
            preferred = preferred, secondaryEyes = current.eyePosition, throughWalls = throughWalls) { hit ->
            !rotations || aimingRotation(blockAimPoint(hit)) { rotation ->
                val actual = trace(serverEyes, rotation, reach, pos.takeIf { !wallCheck || throughWalls }, overrides)
                actual != null && actual.blockPos == pos && current.eyePosition.distanceToSqr(actual.location) <= reach * reach
            } != null
        }
    }

    fun visibleBoxPoint(box: AABB, range: Double, wallCheck: Boolean, rotations: Boolean,
                        overrides: Map<BlockPos, BlockState>): Vec3? {
        val current = player ?: return null
        val reach = minOf(range, current.entityInteractionRange())
        return Companion.visibleBoxPoint(current, box, reach, wallCheck, overrides, serverEyes, current.eyePosition) { point ->
            !rotations || aimingRotation(point) { hitsBox(serverEyes, it, box, reach, wallCheck, overrides) } != null
        }
    }

    fun blockHit(hit: BlockHitResult, range: Double, exactFace: Boolean = false, wallCheck: Boolean = true,
                 throughWalls: Boolean = false): BlockHitResult? {
        val current = player ?: return null
        if (!hasMovement || current !== mc.player || level !== mc.level) return null
        val reach = minOf(range, current.blockInteractionRange())
        val actual = if (wallCheck) trace(serverEyes, sentRotation, reach, hit.blockPos.takeIf { throughWalls }) else {
            val world = level ?: return null
            world.getBlockState(hit.blockPos).getShape(world, hit.blockPos)
                .clip(serverEyes, blockAimPoint(hit), hit.blockPos)
        } ?: return null
        // Use one position for the ray and its visible face, even while walking locally.
        return actual.takeIf { it.blockPos == hit.blockPos && (!exactFace || it.direction == hit.direction)
            && serverEyes.distanceToSqr(it.location) <= reach * reach
            && current.eyePosition.distanceToSqr(it.location) <= reach * reach }
    }

    fun crystal(crystal: EndCrystal, range: Double, rotations: Boolean, moveFix: MoveFixMode,
                wallCheck: Boolean = true, action: () -> Unit): Boolean {
        if (!prepareCrystal(crystal, range, rotations, moveFix, wallCheck)) return false
        pendingReady = { crystalReady(crystal, range, wallCheck) }
        pending = { if (crystalReady(crystal, range, wallCheck)) action() }
        return true
    }

    fun prepareCrystal(crystal: EndCrystal, range: Double, rotations: Boolean, moveFix: MoveFixMode,
                       wallCheck: Boolean = true): Boolean {
        val current = player ?: return false
        val reach = minOf(range, current.entityInteractionRange())
        var rotation: Rotation? = null
        visibleCrystalPoint(current, crystal, reach, wallCheck, eyes = serverEyes, secondaryEyes = current.eyePosition) { point ->
            if (!rotations) true else {
                rotation = aimingRotation(point) { hitsCrystal(serverEyes, it, crystal, reach, wallCheck) }
                rotation != null
            }
        } ?: return false
        if (rotations) applyAim(rotation ?: return false, moveFix)
        return true
    }

    fun crystalReady(crystal: EndCrystal, range: Double, wallCheck: Boolean = true): Boolean {
        val current = player ?: return false
        val reach = minOf(range, current.entityInteractionRange())
        return hasMovement && current === mc.player && level === mc.level && crystal.isAlive
            && hitsCrystal(serverEyes, sentRotation, crystal, reach, wallCheck)
            && withinReach(current.eyePosition, crystal.boundingBox, reach)
    }

    fun item(pitch: Float, moveFix: MoveFixMode, action: () -> Unit): Boolean {
        if (player == null || level == null) return false
        val base = RotationManager.getServerRotation()
        applyAim(GCDUtil.applyGCD(Rotation(sentRotation.yaw, pitch).normalizeTo(base), base), moveFix)
        pendingReady = { hasMovement && abs(sentRotation.pitch - pitch) <= maxOf(1f, GCDUtil.getGCD()) }
        pending = { if (hasMovement && abs(sentRotation.pitch - pitch) <= maxOf(1f, GCDUtil.getGCD())) action() }
        return true
    }

    private fun blockAimPoint(hit: BlockHitResult): Vec3 =
        BlockFaceResolver.aimPoint(serverEyes, hit)

    private fun withinReach(eyes: Vec3, box: AABB, reach: Double) =
        eyes.distanceToSqr(RotationUtil.getNearestPoint(eyes, box)) <= reach * reach

    private fun aimingRotation(point: Vec3, accepts: (Rotation) -> Boolean): Rotation? {
        if (player == null) return null
        val desired = RotationUtil.getRotationToVec(point, serverEyes).normalizeTo(sentRotation)
        val pitchOnly = Rotation(sentRotation.yaw, desired.pitch)
        val base = RotationManager.getServerRotation()
        val quantized = GCDUtil.applyGCD(desired.normalizeTo(base), base)
        // Check the rounded ray too: near an exposed edge, rounding can move it into a wall.
        var next = sequenceOf(sentRotation, pitchOnly, quantized)
            .map { GCDUtil.applyGCD(it.normalizeTo(base), base) }.firstOrNull(accepts)
            ?: quantizedNeighbors(quantized, GCDUtil.getGCD()).firstOrNull(accepts) ?: return null
        val delta = abs(Mth.wrapDegrees(next.yaw - sentRotation.yaw))
        // Resolve duplicate turns with another valid ray, never by indefinitely rejecting a site.
        if (lastPlaceYawDelta > 2f && (abs(delta - lastPlaceYawDelta) < 0.0001f
                || delta < 0.0001f && rotated && abs(sentYawDelta - lastPlaceYawDelta) < 0.0001f)) {
            val step = GCDUtil.getGCD().coerceAtLeast(0.01f)
            val alternative = (1..4).asSequence().flatMap { n -> sequenceOf(n, -n) }.map { n ->
                GCDUtil.applyGCD(Rotation(next.yaw + step * n, next.pitch), base)
            }.firstOrNull { candidate ->
                val turn = abs(Mth.wrapDegrees(candidate.yaw - sentRotation.yaw))
                turn > 0.0001f && abs(turn - lastPlaceYawDelta) >= 0.0001f && accepts(candidate)
            }
            if (alternative != null) next = alternative
        }
        return next
    }

    private fun applyAim(rotation: Rotation, moveFix: MoveFixMode) {
        ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(owner)) {
            RotationManager.setRotation(rotation, moveFix = moveFix, gcd = false, keepTicks = 3)
        }
    }

    private fun hitsCrystal(eyes: Vec3, rotation: Rotation, crystal: EndCrystal, reach: Double, wallCheck: Boolean): Boolean {
        return hitsBox(eyes, rotation, crystal.boundingBox, reach, wallCheck)
    }

    private fun hitsBox(eyes: Vec3, rotation: Rotation, box: AABB, reach: Double, wallCheck: Boolean,
                        overrides: Map<BlockPos, BlockState> = emptyMap()): Boolean {
        if (box.contains(eyes)) return true
        val end = eyes.add(rotation.toDirectionVec().scale(reach))
        val hit = box.clip(eyes, end).orElse(null) ?: return false
        if (!wallCheck) return true
        val block = trace(eyes, rotation, reach, overrides = overrides)
        return block == null || eyes.distanceToSqr(hit) < eyes.distanceToSqr(block.location)
    }

    private fun trace(eyes: Vec3, rotation: Rotation, reach: Double, targetOnly: BlockPos? = null,
                      overrides: Map<BlockPos, BlockState> = emptyMap()): BlockHitResult? {
        val world = level ?: return null
        val end = eyes.add(rotation.toDirectionVec().scale(reach))
        if (targetOnly != null) return (overrides[targetOnly] ?: world.getBlockState(targetOnly))
            .getShape(world, targetOnly).clip(eyes, end, targetOnly)
        if (overrides.isNotEmpty()) return MeteorDamageHelper.raycast(eyes, end,
            ExplosionDamageUtil.ExposureRaycastContext(eyes, end), ExplosionDamageUtil.RaycastFactory { ray, pos ->
                (overrides[pos] ?: world.getBlockState(pos)).getShape(world, pos).clip(ray.start, ray.end, pos)
            })
        return world.clip(ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player!!))
            .takeIf { it.type == HitResult.Type.BLOCK }
    }

    companion object {
        fun visibleCrystalPoint(player: LocalPlayer, crystal: EndCrystal, range: Double, wallCheck: Boolean = true,
                                eyes: Vec3 = player.eyePosition, secondaryEyes: Vec3? = null,
                                accepts: (Vec3) -> Boolean = { true }): Vec3? {
            val box = crystal.boundingBox
            return visibleBoxPoint(player, box, range, wallCheck, eyes = eyes, secondaryEyes = secondaryEyes,
                preferred = RotationUtil.getNearestPoint(eyes, box.deflate(0.05)), accepts = accepts)
        }

        fun visibleBoxPoint(player: LocalPlayer, box: AABB, range: Double, wallCheck: Boolean = true,
                            overrides: Map<BlockPos, BlockState> = emptyMap(), eyes: Vec3 = player.eyePosition,
                            secondaryEyes: Vec3? = null, preferred: Vec3? = null,
                            accepts: (Vec3) -> Boolean = { true }): Vec3? {
            val level = mc.level ?: return null
            val reach = minOf(range, player.entityInteractionRange())
            val cache = HashMap<BlockPos, VoxelShape>()
            fun shape(pos: BlockPos) = cache.getOrPut(pos.immutable()) {
                (overrides[pos] ?: level.getBlockState(pos)).getShape(level, pos)
            }
            return HitboxPointResolver.find(eyes, box, reach, preferred, secondaryEyes,
                trace = { start, end ->
                    if (!wallCheck) null else if (overrides.isEmpty()) level.clip(ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
                        .takeIf { it.type == HitResult.Type.BLOCK }
                    else MeteorDamageHelper.raycast(start, end, ExplosionDamageUtil.ExposureRaycastContext(start, end),
                        ExplosionDamageUtil.RaycastFactory { ray, pos -> shape(pos).clip(ray.start, ray.end, pos) })
                }, shapes = { pos -> shape(pos).toAabbs().map { it.move(pos) } }, accepts = accepts)
        }

        fun visibleHit(player: LocalPlayer, pos: BlockPos, range: Double, face: Direction? = null,
                       wallCheck: Boolean = true, overrides: Map<BlockPos, BlockState> = emptyMap(),
                       eyes: Vec3 = player.eyePosition, preferred: Vec3? = null, secondaryEyes: Vec3? = null,
                       throughWalls: Boolean = false,
                       accepts: (BlockHitResult) -> Boolean = { true }): BlockHitResult? {
            val level = mc.level ?: return null
            val reach = minOf(range, player.blockInteractionRange())
            val shapes = HashMap<BlockPos, VoxelShape>()
            val shapeCache = HashMap<BlockPos, List<AABB>>()
            fun shape(block: BlockPos) = shapes.getOrPut(block.immutable()) {
                (overrides[block] ?: level.getBlockState(block)).getShape(level, block)
            }
            fun boxes(block: BlockPos) = shapeCache.getOrPut(block.immutable()) {
                shape(block).toAabbs().map { it.move(block) }
            }
            val targetBoxes = boxes(pos)
            return BlockFaceResolver.find(eyes, pos, targetBoxes, reach, face, preferred, secondaryEyes,
                trace = { start, end ->
                    if (!wallCheck || throughWalls) shape(pos).clip(start, end, pos)
                    else if (overrides.isEmpty()) {
                        level.clip(ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
                            .takeIf { it.type == HitResult.Type.BLOCK }
                    } else MeteorDamageHelper.raycast(start, end, ExplosionDamageUtil.ExposureRaycastContext(start, end),
                        ExplosionDamageUtil.RaycastFactory { ray, block ->
                            shape(block).clip(ray.start, ray.end, block)
                        })
                }, shapes = ::boxes, accepts = accepts)
        }

        private fun quantizedNeighbors(rotation: Rotation, step: Float): Sequence<Rotation> = sequence {
            for (radius in 1..2) for (yaw in -radius..radius) for (pitch in -radius..radius) {
                if (maxOf(abs(yaw), abs(pitch)) != radius) continue
                val y = rotation.pitch + pitch * step
                if (y in -90f..90f) yield(Rotation(rotation.yaw + yaw * step, y))
            }
        }

        fun placementHit(player: LocalPlayer, pos: BlockPos, range: Double, wallCheck: Boolean = true,
                         overrides: Map<BlockPos, BlockState> = emptyMap(), eyes: Vec3 = player.eyePosition,
                         secondaryEyes: Vec3? = null, throughWalls: Boolean = false,
                         accepts: (BlockHitResult) -> Boolean = { true }): BlockHitResult? {
            val level = mc.level ?: return null
            val hits = ArrayList<BlockHitResult>()
            for (side in Direction.entries) {
                val neighbor = pos.relative(side.opposite)
                val state = overrides[neighbor] ?: level.getBlockState(neighbor)
                if (state.canBeReplaced()) continue
                // A right click must place the held block instead of opening/toggling the support.
                if (!player.isSecondaryUseActive && (state.hasBlockEntity() || state.getMenuProvider(level, neighbor) != null
                        || state.`is`(BlockTags.DOORS) || state.`is`(BlockTags.TRAPDOORS) || state.`is`(BlockTags.BUTTONS)
                        || state.`is`(BlockTags.FENCE_GATES) || state.`is`(BlockTags.BEDS) || state.`is`(Blocks.LEVER)
                        || state.`is`(Blocks.NOTE_BLOCK) || state.`is`(Blocks.RESPAWN_ANCHOR) || state.`is`(Blocks.CAKE)
                        || state.block is CandleCakeBlock || state.block is SweetBerryBushBlock)) continue
                val hit = visibleHit(player, neighbor, range, side, wallCheck, overrides, eyes = eyes,
                    secondaryEyes = secondaryEyes, throughWalls = throughWalls, accepts = accepts) ?: continue
                if (hit.blockPos.relative(hit.direction) == pos) hits.add(hit)
            }
            return hits.minByOrNull { eyes.distanceToSqr(it.location) }
        }
    }
}
