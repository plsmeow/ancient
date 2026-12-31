package meow.ancient.client.util.movement

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.currentScreen
import meow.ancient.client.extensions.mc
import meow.ancient.client.extensions.movementForward
import meow.ancient.client.extensions.movementSideways
import meow.ancient.client.listener.listeners.InputListener
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.module.modules.movement.AutoSprintModule
import meow.ancient.module.modules.movement.InventoryMoveModule
import net.minecraft.client.KeyMapping
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

object MoveUtil {

    val movementKeys: Array<KeyMapping> by lazy {
        arrayOf(
            mc.options.keySprint,
            mc.options.keyUp,
            mc.options.keyDown,
            mc.options.keyLeft,
            mc.options.keyRight,
            mc.options.keyJump
        )
    }

    val allMovementKeys: Array<KeyMapping> by lazy {
        arrayOf(
            mc.options.keySprint,
            mc.options.keyUp,
            mc.options.keyDown,
            mc.options.keyLeft,
            mc.options.keyRight,
            mc.options.keyJump,
            mc.options.keyShift
        )
    }

    @JvmStatic
    fun standingBox(player: LocalPlayer): AABB =
        player.getDimensions(Pose.STANDING).makeBoundingBox(player.position())

    @JvmStatic
    fun hasGlidingEquipment(player: LocalPlayer): Boolean =
        EquipmentSlot.VALUES.any { LivingEntity.canGlideUsing(player.getItemBySlot(it), it) }

    fun isMoving(): Boolean {
        val player = mc.player ?: return false
        return player.input.movementForward != 0f || player.input.movementSideways != 0f
    }

    fun isKeyPressed(keyMapping: KeyMapping): Boolean {
        if (keyMapping.isUnbound) return false
        val key = keyMapping.key
        return if (key.type == InputConstants.Type.MOUSE) {
            when (key.value) {
                InputConstants.MOUSE_BUTTON_LEFT,
                InputConstants.MOUSE_BUTTON_MIDDLE,
                InputConstants.MOUSE_BUTTON_RIGHT -> InputListener.isMouseButtonDown(key.value)
                else -> false
            }
        } else {
            InputConstants.isKeyDown(key.value)
        }
    }

    // Screens release vanilla key mappings. Read movement without changing vanilla input.
    val KeyMapping.movementDown: Boolean
        get() {
            val screen = currentScreen ?: return isDown
            return !InventoryMoveModule.isInventoryActionSlowed() && InventoryMoveModule.acceptsModuleInput(screen)
                && key.type != InputConstants.Type.MOUSE && isKeyPressed(this)
        }

    fun updateMovementKeys(includeSneak: Boolean = false) {
        val screen = currentScreen
        if (!mc.isWindowActive || screen != null && !InventoryMoveModule.canMoveInScreen(screen)) {
            resetMovementKeys()
            mc.player?.isSprinting = false
            return
        }
        if (InventoryMoveModule.isInventoryActionSlowed()) {
            resetMovementKeys()
            mc.player?.isSprinting = false
            return
        }
        val keys = if (includeSneak) allMovementKeys else movementKeys
        for (key in keys) {
            if (key === mc.options.keySprint) {
                key.isDown = isKeyPressed(key) || AutoSprintModule.shouldSprint()
            } else {
                key.isDown = isKeyPressed(key)
            }
        }
    }

    fun resetMovementKeys() {
        for (key in allMovementKeys) {
            key.isDown = false
        }
    }

    fun getDistanceToGround(): Float {
        val player = mc.player ?: return 0f
        val level = mc.level ?: return 0f
        val pos = player.position()
        val startY = pos.y - 1e-5
        val mutablePos = BlockPos.MutableBlockPos()

        val bottomY = level.minY
        var y = floor(startY).toInt()
        while (y >= bottomY) {
            mutablePos.set(pos.x, y.toDouble(), pos.z)
            val state = level.getBlockState(mutablePos)
            val collisionShape = state.getCollisionShape(level, mutablePos)
            if (!collisionShape.isEmpty) {
                val surfaceHeight = y + collisionShape.max(Direction.Axis.Y)
                return (pos.y - surfaceHeight).toFloat()
            }
            y--
        }
        return (pos.y - bottomY).toFloat()
    }

    fun isAboveWater(): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        return player.isUnderWater || level.getBlockState(player.blockPosition().below()).block == Blocks.WATER
    }

    fun isInWeb(): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val box = player.boundingBox
        val pos = player.blockPosition()
        val mutablePos = BlockPos.MutableBlockPos()

        for (x in pos.x - 2..pos.x + 2) {
            for (y in pos.y - 1..pos.y + 4) {
                for (z in pos.z - 2..pos.z + 2) {
                    mutablePos.set(x, y, z)
                    if (level.getBlockState(mutablePos).block == Blocks.COBWEB && box.intersects(AABB(mutablePos))) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun movementVector(player: LocalPlayer, speed: Double = 1.0, vertical: Double = 0.0): Vec3 {
        val input = player.input.moveVector
        val side = input.x.toDouble()
        val forward = input.y.toDouble()
        val length = hypot(side, forward)
        if (length == 0.0) return Vec3(0.0, vertical, 0.0)
        val radians = Math.toRadians((RotationManager.targetInputYaw ?: player.yRot).toDouble())
        val sine = sin(radians)
        val cosine = cos(radians)
        val scale = speed / length
        return Vec3((side * cosine - forward * sine) * scale, vertical, (side * sine + forward * cosine) * scale)
    }

    fun setSpeed(speed: Double) {
        val player = mc.player ?: return
        player.deltaMovement = movementVector(player, speed, player.deltaMovement.y)
    }
}
