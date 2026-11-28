package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.movement.TeleportPath
import meow.ancient.client.util.movement.WindTpUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerTickEndEvent
import meow.ancient.module.Module
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.PositionAndRotation
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.ceil
object TpAuraModule : Module(
    name = "TpAura",
    category = COMBAT,
    description = "Packet teleport attacks through HitAura, on foot or in a boat"
) {
    enum class TpMode { Simple, Bypass, Vault, Paper, Wind }
    enum class StepsMode { TP, Steps }

    val tpModeSetting = enum("TP Mode", TpMode.Bypass)
    private val tpMode by tpModeSetting
    private val simpleMode by enum("Simple Mode", StepsMode.TP, isVisible = { tpMode == TpMode.Simple })
    private val bypassMode by enum("Bypass Mode", StepsMode.TP, isVisible = { tpMode == TpMode.Bypass })
    private val boatMode by enum("Boat Mode", StepsMode.TP, isVisible = { tpMode != TpMode.Paper && tpMode != TpMode.Wind })
    val maxDistance by number("Max Distance", 200.0, 1.0, 200.0, 1.0, 0)
    private val stepSize by number(
        "Step", 9.9, 0.5, 10.0, 0.1, 1,
        isVisible = {
            (tpMode == TpMode.Simple && simpleMode == StepsMode.Steps) ||
                (tpMode == TpMode.Bypass && bypassMode == StepsMode.Steps) ||
                (tpMode != TpMode.Paper && boatMode == StepsMode.Steps)
        }
    )
    private val packets by number("Packets", 10.0, 1.0, 50.0, 1.0, 0, isVisible = { tpMode == TpMode.Bypass })
    private val bypassOnGround by boolean("Bypass OnGround", true, isVisible = { tpMode == TpMode.Bypass })
    private val vaultDelay by number("Vault Delay", 0.0, 0.0, 2000.0, 50.0, 0, unit = "ms", isVisible = { tpMode == TpMode.Vault })
    private val boatGap by number("Boat Gap", 0.15, 0.0, 1.0, 0.05, 2, isVisible = { tpMode != TpMode.Paper })
    private val clipUp by boolean("Clip Up", true, isVisible = { tpMode == TpMode.Paper })
    private val clipHeight by number("Clip Height", 49.0, 5.0, 100.0, 1.0, 0, isVisible = { tpMode == TpMode.Paper && clipUp })
    private val paperPackets by number("Paper Packets", 6.0, 1.0, 20.0, 1.0, 0, isVisible = { tpMode == TpMode.Paper })
    private val horizontalOffset by number("Horizontal Offset", 0.05, 0.001, 0.99, 0.005, 3, isVisible = { tpMode == TpMode.Paper })
    private val yOffset by number("Y Offset", 0.01, 0.001, 0.99, 0.005, 3, isVisible = { tpMode == TpMode.Paper })

    private val offsetSigns = arrayOf(
        doubleArrayOf(1.0, 0.0),
        doubleArrayOf(-1.0, 0.0),
        doubleArrayOf(0.0, 1.0),
        doubleArrayOf(0.0, -1.0),
        doubleArrayOf(1.0, 1.0),
        doubleArrayOf(-1.0, -1.0),
        doubleArrayOf(-1.0, 1.0),
        doubleArrayOf(1.0, -1.0)
    )
    private var origin: Vec3? = null
    private var playerOrigin: Vec3? = null
    private var originYaw = 0f
    private var originPitch = 0f
    private var activePlayer: LocalPlayer? = null
    private var activeLevel: ClientLevel? = null
    private var activeBoat: AbstractBoat? = null
    private var activeMode = TpMode.Simple
    private var activeSteps = false
    private var activeDestination: Vec3? = null
    private var vaultReturnPending = false
    private var vaultReturnAt = 0L

    var currentTarget: LivingEntity? = null
        private set

    private val renderSteps = ArrayList<Vec3>()
    private var renderBaseBox: AABB? = null
    private var renderDestinationBox: AABB? = null
    private var renderRegistered = false

    val searchRange: Double
        get() {
            val player = mc.player ?: return 0.0
            if (!isEnabled() || !player.isAlive || TeleportPath.busy()) return 0.0
            if (player.isPassenger) {
                val boat = player.vehicle as? AbstractBoat ?: return 0.0
                if (boat.isRemoved || boat.controllingPassenger !== player) return 0.0
            }
            return maxDistance
        }

    fun isPendingVaultReturn(): Boolean = vaultReturnPending

    fun getRenderPosition(entity: Entity): Vec3? {
        if (searchRange <= 0.0 || origin != null) return null
        if (entity !is LivingEntity || !entity.isAlive || entity.isRemoved || entity === mc.player) return null
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        if (tpMode == TpMode.Paper) {
            val mover: Entity = (player.vehicle as? AbstractBoat) ?: player
            return paperDestination(mover, entity, player, level)
        }
        if (player.isPassenger) {
            val boat = player.vehicle as? AbstractBoat ?: return null
            return boatDestination(boat, entity)
        }
        return entity.position().takeIf { player.distanceToSqr(entity) <= maxDistance * maxDistance }
    }

    fun beforeAttack(entity: Entity): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val destination = getRenderPosition(entity) ?: return false
        val boat = player.vehicle as? AbstractBoat
        val mover: Entity = boat ?: player
        val start = mover.position()
        origin = start
        playerOrigin = player.position()
        originYaw = mover.yRot
        originPitch = mover.xRot
        activePlayer = player
        activeLevel = level
        activeBoat = boat
        activeMode = if (boat != null && tpMode != TpMode.Paper) TpMode.Simple else tpMode
        activeSteps = if (boat != null && tpMode != TpMode.Paper) boatMode == StepsMode.Steps else when (tpMode) {
            TpMode.Simple -> simpleMode == StepsMode.Steps
            TpMode.Bypass -> bypassMode == StepsMode.Steps
            TpMode.Vault, TpMode.Paper, TpMode.Wind -> false
        }
        activeDestination = destination
        currentTarget = entity as LivingEntity
        renderSteps.clear()
        val box = mover.boundingBox
        renderBaseBox = box.move(-mover.x, -mover.y, -mover.z)
        renderDestinationBox = renderBaseBox?.move(destination)
        try {
            if (activeMode == TpMode.Paper) {
                val rotation = RotationManager.getServerRotation()
                val yaw = if (boat != null) originYaw else rotation.yaw
                val pitch = if (boat != null) originPitch else rotation.pitch
                movePaperForward(mover, start, destination, yaw, pitch, player, level)
            } else if (boat != null) {
                moveBoat(boat, start, destination, originYaw, originPitch, true, player)
            } else {
                val rotation = RotationManager.getServerRotation()
                movePlayer(start, destination, rotation.yaw, rotation.pitch, true, player)
            }
        } catch (error: Throwable) {
            try {
                returnToOrigin()
            } finally {
                throw error
            }
        }
        return true
    }

    fun afterAttack() {
        if (origin == null) return
        if (activeBoat == null && activeMode == TpMode.Vault && vaultDelay > 0.0 && sameContext()) {
            vaultReturnPending = true
            vaultReturnAt = System.currentTimeMillis() + vaultDelay.toLong()
        } else {
            returnToOrigin()
        }
    }

    private fun sameContext(): Boolean = activePlayer === mc.player && activeLevel === mc.level && activePlayer?.isAlive == true

    private fun returnToOrigin() {
        try {
            val start = origin ?: return
            val player = activePlayer ?: return
            val level = activeLevel ?: return
            if (!sameContext()) return
            val boat = activeBoat
            if (boat != null && (boat.isRemoved || player.vehicle !== boat)) return
            val mover: Entity = boat ?: player
            if (activeMode == TpMode.Paper) {
                val destination = activeDestination ?: start
                movePaperReturn(mover, start, destination, originYaw, originPitch, player, level)
            } else if (boat != null) {
                moveBoat(boat, boat.position(), start, originYaw, originPitch, false, player)
                playerOrigin?.let { player.setPos(it) }
            } else {
                if (player.isPassenger) return
                movePlayer(player.position(), start, originYaw, originPitch, false, player)
            }
        } finally {
            clearReturnState()
        }
    }

    @Commando
    fun onTickEnd(event: PlayerTickEndEvent) {
        if (origin != null && !sameContext()) {
            resetState()
            return
        }
        if (vaultReturnPending && System.currentTimeMillis() >= vaultReturnAt) returnToOrigin()
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        resetState()
    }

    override fun onEnable() {
        resetState()
        if (!renderRegistered) {
            LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
                if (!isEnabled() || !inGame || currentTarget?.isAlive != true) return@register
                val color = M3Theme.current.primary
                val stepStyle = GizmoStyle.stroke(color.alpha(130).argb, 1.5f)
                val destinationStyle = GizmoStyle.strokeAndFill(color.alpha(200).argb, 2f, color.alpha(50).argb)
                val baseBox = renderBaseBox ?: return@register
                for (step in renderSteps) Gizmos.cuboid(baseBox.move(step), stepStyle).setAlwaysOnTop()
                renderDestinationBox?.let { Gizmos.cuboid(it, destinationStyle).setAlwaysOnTop() }
            }
            renderRegistered = true
        }
    }

    private fun movePlayer(from: Vec3, to: Vec3, yaw: Float, pitch: Float, forward: Boolean, player: LocalPlayer) {
        if (activeMode == TpMode.Wind) {
            val level = activeLevel ?: return
            if (forward) {
                val ok = WindTpUtil.execute(player, level, to, Rotation(yaw, pitch), false)
                if (ok) renderSteps.add(to)
            } else {
                player.setPos(to)
                sendPosition(to, yaw, pitch, player)
            }
            return
        }
        if (activeMode == TpMode.Vault) {
            val above = from.add(0.0, 129.0, 0.0)
            repeat(13) {
                player.connection.send(ServerboundMovePlayerPacket.StatusOnly(false, player.horizontalCollision))
            }
            sendPosition(above, yaw, pitch, player)
            sendPosition(Vec3(to.x, above.y, to.z), yaw, pitch, player)
            sendPosition(to, yaw, pitch, player)
            val destination = if (forward) to.add(0.0, 0.01, 0.0) else to
            sendPosition(destination, yaw, pitch, player)
            player.setPos(destination)
            if (forward) renderSteps.add(destination)
            return
        }
        val count = if (activeSteps) maxOf(1, ceil(from.distanceTo(to) / stepSize).toInt()) else 1
        for (i in 1..count) {
            val position = if (i == count) to else from.lerp(to, i / count.toDouble())
            player.setPos(position)
            val repeats = if (activeMode == TpMode.Bypass) packets.toInt() else 1
            repeat(repeats) { sendPosition(position, yaw, pitch, player) }
            if (forward) renderSteps.add(position)
        }
    }

    private fun sendPosition(position: Vec3, yaw: Float, pitch: Float, player: LocalPlayer) {
        val packet = if (activeMode == TpMode.Simple) {
            ServerboundMovePlayerPacket.PosRot(position, yaw, pitch, false, player.horizontalCollision)
        } else {
            ServerboundMovePlayerPacket.Pos(
                position.x, position.y, position.z,
                activeMode == TpMode.Bypass && bypassOnGround, player.horizontalCollision
            )
        }
        player.connection.send(packet)
    }

    private fun boatDestination(boat: AbstractBoat, target: Entity): Vec3? {
        val targetBox = target.boundingBox
        val center = targetBox.center
        val delta = center.subtract(boat.position())
        val distance = delta.length()
        if (distance > maxDistance || distance <= 0.001) return null
        val clearance = radius(targetBox) + radius(boat.boundingBox) + boatGap
        if (distance <= clearance) return null
        return center.subtract(delta.scale(clearance / distance))
    }

    private fun radius(box: AABB): Double = maxOf(box.xsize, box.ysize, box.zsize) * 0.5

    private fun moveBoat(boat: AbstractBoat, from: Vec3, to: Vec3, yaw: Float, pitch: Float, forward: Boolean, player: LocalPlayer) {
        val count = if (activeSteps) maxOf(1, ceil(from.distanceTo(to) / stepSize).toInt()) else 1
        for (i in 1..count) {
            val position = if (i == count) to else from.lerp(to, i / count.toDouble())
            boat.setPos(position)
            boat.yRot = yaw
            boat.xRot = pitch
            boat.positionRider(player)
            player.connection.send(ServerboundMoveVehiclePacket.fromEntity(boat))
            if (forward) renderSteps.add(position)
        }
    }

    private fun clearReturnState() {
        origin = null
        playerOrigin = null
        activePlayer = null
        activeLevel = null
        activeBoat = null
        activeDestination = null
        vaultReturnPending = false
        vaultReturnAt = 0L
    }

    private fun resetState() {
        clearReturnState()
        currentTarget = null
        renderSteps.clear()
        renderBaseBox = null
        renderDestinationBox = null
    }

    override fun onDisable() {
        try {
            returnToOrigin()
        } finally {
            resetState()
        }
    }

    private fun paperDestination(mover: Entity, target: LivingEntity, player: LocalPlayer, level: ClientLevel): Vec3? {
        val startPos = mover.position()
        val targetPos = target.position()
        val dist = startPos.distanceTo(targetPos)
        if (dist > maxDistance - 0.5) return null

        val yOffset = if (player.isPassenger) target.boundingBox.maxY + 0.3 else target.boundingBox.center.y
        val insideTarget = Vec3(targetPos.x, yOffset, targetPos.z)
        val finalPos = findNearestPos(insideTarget, mover, level) ?: return null

        if (clipUp) {
            val clip = minOf(clipHeight, maxOf(0.0, level.maxY - 2.0 - maxOf(startPos.y, finalPos.y)))
            if (clip < 2.0) return null
            val highPos = startPos.add(0.0, clip, 0.0)
            val aboveTarget = finalPos.add(0.0, clip, 0.0)
            if (isInvalid(highPos, mover, level) || isInvalid(aboveTarget, mover, level)
                || !hasClearPath(highPos, aboveTarget, mover, level)) return null
        }
        if (isInvalid(finalPos, mover, level)) return null
        return finalPos
    }

    private fun movePaperForward(
        mover: Entity,
        start: Vec3,
        destination: Vec3,
        yaw: Float,
        pitch: Float,
        player: LocalPlayer,
        level: ClientLevel
    ) {
        val spamCount = paperPackets.toInt()
        repeat(spamCount) {
            if (mover is AbstractBoat) {
                player.connection.send(ServerboundMoveVehiclePacket.fromEntity(mover))
            } else {
                player.connection.send(
                    ServerboundMovePlayerPacket.Rot(player.yRot, player.xRot, false, player.horizontalCollision)
                )
            }
        }

        if (clipUp) {
            val clip = minOf(clipHeight, maxOf(0.0, level.maxY - 2.0 - maxOf(start.y, destination.y)))
            val highPos = start.add(0.0, clip, 0.0)
            val aboveTarget = destination.add(0.0, clip, 0.0)

            sendPaperMove(mover, highPos, yaw, pitch, player)
            renderSteps.add(highPos)

            sendPaperMove(mover, aboveTarget, yaw, pitch, player)
            renderSteps.add(aboveTarget)
        }

        sendPaperMove(mover, destination, yaw, pitch, player)
        renderSteps.add(destination)
        setMoverPos(mover, destination, player)
    }

    private fun movePaperReturn(
        mover: Entity,
        start: Vec3,
        destination: Vec3,
        yaw: Float,
        pitch: Float,
        player: LocalPlayer,
        level: ClientLevel
    ) {
        if (clipUp) {
            val clip = minOf(clipHeight, maxOf(0.0, level.maxY - 2.0 - maxOf(start.y, destination.y)))
            val highPos = start.add(0.0, clip, 0.0)
            val aboveTarget = destination.add(0.0, clip, 0.0)

            sendPaperMove(mover, aboveTarget, yaw, pitch, player)
            sendPaperMove(mover, highPos, yaw, pitch, player)
        }

        sendPaperMove(mover, start, yaw, pitch, player)

        val offset = getOffset(start, mover, level)
        sendPaperMove(mover, offset, yaw, pitch, player)
        setMoverPos(mover, offset, player)
    }

    private fun sendPaperMove(mover: Entity, pos: Vec3, yaw: Float, pitch: Float, player: LocalPlayer) {
        if (mover is AbstractBoat) {
            mover.setPos(pos)
            mover.yRot = yaw
            mover.xRot = pitch
            mover.positionRider(player)
            player.connection.send(ServerboundMoveVehiclePacket(PositionAndRotation.of(pos, yaw, pitch), false))
        } else {
            player.connection.send(
                ServerboundMovePlayerPacket.PosRot(pos, yaw, pitch, false, player.horizontalCollision)
            )
        }
    }

    private fun setMoverPos(mover: Entity, pos: Vec3, player: LocalPlayer) {
        if (mover is AbstractBoat) {
            mover.setPos(pos)
            mover.positionRider(player)
        } else {
            player.setPos(pos)
        }
    }

    private fun getOffset(base: Vec3, mover: Entity, level: ClientLevel): Vec3 {
        val dx = horizontalOffset
        val dy = yOffset
        val startIndex = (System.currentTimeMillis() and 7).toInt()
        for (i in 0 until 8) {
            val entry = offsetSigns[(startIndex + i) and 7]
            val candidate = base.add(entry[0] * dx, dy, entry[1] * dx)
            if (!isInvalid(candidate, mover, level)) return candidate
        }
        val noHorizontal = base.add(0.0, dy, 0.0)
        if (!isInvalid(noHorizontal, mover, level)) return noHorizontal
        return base
    }

    private fun isInvalid(pos: Vec3, mover: Entity, level: ClientLevel): Boolean {
        val bp = BlockPos.containing(pos)
        if (!level.hasChunk(bp.x shr 4, bp.z shr 4)) return true
        val targetBox = mover.boundingBox.move(pos.x - mover.x, pos.y - mover.y, pos.z - mover.z)
        val minPos = BlockPos.containing(targetBox.minX + 1.0e-5, targetBox.minY + 1.0e-5, targetBox.minZ + 1.0e-5)
        val maxPos = BlockPos.containing(targetBox.maxX - 1.0e-5, targetBox.maxY - 1.0e-5, targetBox.maxZ - 1.0e-5)
        for (block in BlockPos.betweenClosed(minPos, maxPos)) {
            if (block.y < level.minY || block.y >= level.maxY) continue
            val state = level.getBlockState(block)
            if (state.`is`(Blocks.LAVA) || !state.getCollisionShape(level, block).isEmpty) return true
        }
        for (e in level.getEntities(mover, targetBox)) {
            if (e.isAlive && e.canBeCollidedWith(mover)) return true
        }
        return false
    }

    private fun hasClearPath(start: Vec3, end: Vec3, mover: Entity, level: ClientLevel): Boolean {
        if (isInvalid(start, mover, level) || isInvalid(end, mover, level)) return false
        val steps = maxOf(10, (start.distanceTo(end) * 2.5).toInt())
        for (i in 1 until steps) {
            val sample = start.lerp(end, i / steps.toDouble())
            if (isInvalid(sample, mover, level)) return false
        }
        return true
    }

    private fun findNearestPos(desired: Vec3, mover: Entity, level: ClientLevel): Vec3? {
        if (!isInvalid(desired, mover, level)) return desired
        var best: Vec3? = null
        var bestDist = Double.MAX_VALUE
        for (dx in -2..2) {
            for (dz in -2..2) {
                for (dy in -2..2) {
                    val test = desired.add(dx.toDouble(), dy.toDouble(), dz.toDouble())
                    if (isInvalid(test, mover, level)) continue
                    val dist = test.distanceToSqr(desired)
                    if (dist < bestDist) {
                        bestDist = dist
                        best = test
                     }
                 }
             }
         }
         return best
     }
}
