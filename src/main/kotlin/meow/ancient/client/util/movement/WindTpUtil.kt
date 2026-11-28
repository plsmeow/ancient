package meow.ancient.client.util.movement

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.InventoryUtil
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.network.SilentPacketQueue
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot

object WindTpUtil {
    data class Spot(
        val rotation: Rotation,
        val hitPos: Vec3,
        val distance: Double
    )

    fun canVanillaMove(player: LocalPlayer, level: ClientLevel, from: Vec3, to: Vec3): Boolean {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val dz = to.z - from.z
        val horizontalDist = hypot(dx, dz)

        if (horizontalDist > 1.5) return false
        if (dy < -3.5 || dy > 0.5) return false

        val mover = if (player.isPassenger) player.rootVehicle else player
        val baseBox = mover.boundingBox
        val dist = from.distanceTo(to)
        val steps = maxOf(2, ceil(dist / 0.25).toInt())

        for (i in 0..steps) {
            val progress = i / steps.toDouble()
            val pos = from.lerp(to, progress)
            val box = baseBox.move(pos.x - mover.x, pos.y - mover.y, pos.z - mover.z)
            if (level.getBlockCollisions(mover, box).iterator().hasNext()) return false
            if (!level.noCollision(mover, box)) return false
        }

        return true
    }

    fun findSpot(player: LocalPlayer, level: ClientLevel, base: Rotation = RotationManager.getServerRotation(), wallBox: AABB? = null): Spot? {
        val origin = player.eyePosition
        val playerPos = player.position()
        val candidateRotations = ArrayList<Rotation>()

        candidateRotations.add(Rotation(player.yRot, 90.0f))
        candidateRotations.add(Rotation(player.yRot, player.xRot))

        if (wallBox != null) {
            val nearest = Vec3(
                origin.x.coerceIn(wallBox.minX + 0.001, wallBox.maxX - 0.001),
                origin.y.coerceIn(wallBox.minY + 0.001, wallBox.maxY - 0.001),
                origin.z.coerceIn(wallBox.minZ + 0.001, wallBox.maxZ - 0.001)
            )
            candidateRotations.add(rotationTo(origin, nearest))
            candidateRotations.add(rotationTo(origin, wallBox.center))
        }

        val pBlock = BlockPos.containing(playerPos)
        for (mutable in BlockPos.betweenClosed(
            pBlock.x - 2, pBlock.y - 1, pBlock.z - 2,
            pBlock.x + 2, pBlock.y + 2, pBlock.z + 2
        )) {
            val pos = mutable.immutable()
            if (!level.hasChunk(pos.x shr 4, pos.z shr 4) || !level.worldBorder.isWithinBounds(pos)) continue
            val state = level.getBlockState(pos)
            val shape = state.getCollisionShape(level, pos)
            if (shape.isEmpty) continue
            val boxes = shape.toAabbs().map { it.move(pos) }
            for (box in boxes) {
                val nearest = Vec3(
                    origin.x.coerceIn(box.minX + 0.001, box.maxX - 0.001),
                    origin.y.coerceIn(box.minY + 0.001, box.maxY - 0.001),
                    origin.z.coerceIn(box.minZ + 0.001, box.maxZ - 0.001)
                )
                candidateRotations.add(rotationTo(origin, nearest))
                candidateRotations.add(rotationTo(origin, box.center))
                candidateRotations.add(rotationTo(origin, Vec3(box.minX, box.center.y, box.center.z)))
                candidateRotations.add(rotationTo(origin, Vec3(box.maxX, box.center.y, box.center.z)))
                candidateRotations.add(rotationTo(origin, Vec3(box.center.x, box.minY, box.center.z)))
                candidateRotations.add(rotationTo(origin, Vec3(box.center.x, box.maxY, box.center.z)))
                candidateRotations.add(rotationTo(origin, Vec3(box.center.x, box.center.y, box.minZ)))
                candidateRotations.add(rotationTo(origin, Vec3(box.center.x, box.center.y, box.maxZ)))
            }
        }

        for (pitch in -60..90 step 15) {
            for (yaw in 0..345 step 15) {
                candidateRotations.add(Rotation(yaw.toFloat(), pitch.toFloat()))
            }
        }

        var bestSpot: Spot? = null
        var bestDist = Double.POSITIVE_INFINITY
        var bestTurn = Float.POSITIVE_INFINITY
        val tested = HashSet<Long>()
        val playerRotation = Rotation(player.yRot, player.xRot)

        for (cand in candidateRotations) {
            val rot = GCDUtil.applyGCD(cand.clamped().normalizeTo(base), base)
            val yBits = (rot.yaw * 100).toInt().toLong()
            val pBits = (rot.pitch * 100).toInt().toLong()
            val key = (yBits shl 32) or (pBits and 0xFFFFFFFFL)
            if (!tested.add(key)) continue

            val dir = rot.toDirectionVec()
            val hit = level.clip(ClipContext(origin, origin.add(dir.scale(4.25)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
            if (hit.type != HitResult.Type.BLOCK) continue

            val hitPos = hit.location
            val normal = hit.direction
            val explodePos = hitPos.add(normal.stepX * 0.25, normal.stepY * 0.25, normal.stepZ * 0.25)

            if (playerPos.distanceToSqr(explodePos) > 2.35 * 2.35) continue
            if (!hasExplosionLineOfSight(level, explodePos, player)) continue

            val dist = origin.distanceTo(hitPos)
            val turn = playerRotation.angleTo(rot)
            if (dist < bestDist - 1e-4 || (abs(dist - bestDist) <= 1e-4 && turn < bestTurn)) {
                bestDist = dist
                bestTurn = turn
                bestSpot = Spot(rot, hitPos, dist)
            }
        }

        return bestSpot
    }

    private fun rotationTo(from: Vec3, to: Vec3): Rotation {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val dz = to.z - from.z
        val xz = hypot(dx, dz)
        val yaw = if (xz < 1e-6) 0f else Math.toDegrees(atan2(dz, dx)).toFloat() - 90f
        val pitch = Math.toDegrees(-atan2(dy, xz)).toFloat()
        return Rotation(yaw, pitch)
    }

    private fun hasExplosionLineOfSight(level: ClientLevel, explodePos: Vec3, player: LocalPlayer): Boolean {
        val samples = listOf(
            player.eyePosition,
            player.boundingBox.center,
            player.position().add(0.0, 0.2, 0.0)
        )
        for (sample in samples) {
            val ray = level.clip(ClipContext(explodePos, sample, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
            if (ray.type == HitResult.Type.MISS) return true
        }
        return false
    }

    fun execute(player: LocalPlayer, level: ClientLevel, destination: Vec3, base: Rotation = RotationManager.getServerRotation(), onGround: Boolean = false): Boolean {
        val from = player.position()
        if (canVanillaMove(player, level, from, destination)) {
            player.setPos(destination)
            player.deltaMovement = Vec3.ZERO
            SilentPacketQueue.send(
                player.connection.connection,
                ServerboundMovePlayerPacket.PosRot(destination, base.yaw, base.pitch, onGround, player.horizontalCollision)
            )
            return true
        }

        val hand = if (player.offhandItem.`is`(Items.WIND_CHARGE)) InteractionHand.OFF_HAND else InteractionHand.MAIN_HAND
        val slot = if (hand == InteractionHand.OFF_HAND) player.inventory.selectedSlot else InventoryUtil.findHotbarSlot(Items.WIND_CHARGE)
        if (slot !in 0..8) {
            ChatUtil.error("Wind TP: no wind charge in the hotbar or offhand.")
            return false
        }

        val spot = findSpot(player, level, base)
        if (spot == null) {
            ChatUtil.error("Wind TP: no valid spot to throw wind charge.")
            return false
        }

        RotationManager.setRotation(spot.rotation, moveFix = MoveFixMode.SILENT, gcd = false, keepTicks = 2, returnSpeed = 180f)
        val prevSlot = player.inventory.selectedSlot
        val needSwap = hand == InteractionHand.MAIN_HAND && prevSlot != slot
        if (needSwap) InventoryUtil.swapToSlot(slot)

        mc.gameMode?.startPrediction(level) { sequence ->
            ServerboundUseItemPacket(hand, sequence, spot.rotation.yaw, spot.rotation.pitch)
        }
        player.swing(hand, SwingAnimation.DEFAULT, false)

        if (needSwap) InventoryUtil.swapToSlot(prevSlot)

        player.setPos(destination)
        player.deltaMovement = Vec3.ZERO
        SilentPacketQueue.send(
            player.connection.connection,
            ServerboundMovePlayerPacket.Pos(destination.x, destination.y, destination.z, onGround, false)
        )
        return true
    }

    fun teleport(requester: Any, destination: Vec3, mode: String, n: Double?, allowWind: Boolean = true): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val cleanMode = mode.lowercase()

        return when (cleanMode) {
            "wind" -> {
                if (!allowWind) {
                    ChatUtil.error("Wind mode is not available for this command!")
                    false
                } else {
                    execute(player, level, destination, Rotation(player.yRot, player.xRot), player.onGround())
                }
            }
            "vault" -> {
                TeleportPath.forceClear()
                TeleportPath.start(requester, destination, TeleportPath.Type.Vault, 0, 0.0, false, player.yRot, player.xRot) {}
            }
            "step" -> {
                TeleportPath.forceClear()
                val stepDist = n ?: 4.0
                TeleportPath.start(requester, destination, TeleportPath.Type.Step, 0, stepDist, player.onGround(), player.yRot, player.xRot) {}
            }
            "bypass" -> {
                TeleportPath.forceClear()
                val packets = (n ?: 10.0).toInt().coerceAtLeast(1)
                TeleportPath.start(requester, destination, TeleportPath.Type.Bypass, packets, 0.0, true, player.yRot, player.xRot) {}
            }
            else -> {
                TeleportPath.forceClear()
                player.setPos(destination)
                player.deltaMovement = Vec3.ZERO
                SilentPacketQueue.send(
                    player.connection.connection,
                    ServerboundMovePlayerPacket.PosRot(destination, player.yRot, player.xRot, player.onGround(), player.horizontalCollision)
                )
                true
            }
        }
    }
}
