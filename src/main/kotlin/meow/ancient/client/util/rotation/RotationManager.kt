package meow.ancient.client.util.rotation

import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.listener.Listener
import meow.ancient.module.modules.combat.AnchorAuraModule
import meow.ancient.module.modules.combat.CrystalAuraModule
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.movement.ScaffoldModule
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.Mth
import kotlin.math.atan2
import kotlin.math.hypot

object RotationManager : Listener() {
    var currentRotation: Rotation? = null
        private set
    var previousRotation: Rotation? = null
        private set
    var rotationOwner: String? = null
        private set
    var rotationPriority = 0
        private set

    var activeMoveFix: MoveFixMode = MoveFixMode.SILENT
        private set
    var targetInputYaw: Float? = null
        private set
    var returnSpeed: Float = 55.0f
        private set

    private var keepTicks: Int = 0
    private var updatedThisTick: Boolean = false

    private var savedYaw: Float = 0.0f
    private var savedPitch: Float = 0.0f
    private var packetRotationApplied: Boolean = false

    val clientYaw: Float
        get() = if (packetRotationApplied) savedYaw else mc.player?.yRot ?: 0.0f

    val clientPitch: Float
        get() = if (packetRotationApplied) savedPitch else mc.player?.xRot ?: 0.0f

    override fun init() {
    }

    fun isActive(): Boolean = inGame && currentRotation != null

    fun getServerRotation(): Rotation {
        return currentRotation ?: mc.player?.let { Rotation(it.yRot, it.xRot) } ?: Rotation(0.0f, 0.0f)
    }

    fun getPreviousServerRotation(): Rotation {
        return previousRotation ?: getServerRotation()
    }

    fun quantize(rotation: Rotation, previous: Rotation = getServerRotation()): Rotation =
        GCDUtil.applyGCD(rotation.normalizeTo(previous), previous)

    fun setCameraRotation(player: LocalPlayer, rotation: Rotation): Rotation {
        val look = quantize(rotation, Rotation(player.yRot, player.xRot))
        player.yRot = look.yaw
        player.xRot = look.pitch
        return look
    }

    fun setRotation(
        rotation: Rotation,
        moveFix: MoveFixMode = MoveFixMode.SILENT,
        gcd: Boolean = true,
        keepTicks: Int = 1,
        returnSpeed: Float = 55.0f,
        clientLook: Boolean = false
    ) {
        if (!inGame) return
        val localPlayer = mc.player ?: return
        val owner = ActionCoordinator.resolveOwner()
        if (!ActionCoordinator.canAct(owner) || updatedThisTick && owner.priority < rotationPriority) return

        val basePrev = currentRotation ?: Rotation(localPlayer.yRot, localPlayer.xRot)
        val finalRot = if (gcd) quantize(rotation, basePrev) else rotation.normalizeTo(basePrev)

        this.previousRotation = basePrev
        this.currentRotation = finalRot
        this.activeMoveFix = moveFix
        this.keepTicks = keepTicks
        this.returnSpeed = returnSpeed
        this.updatedThisTick = true
        this.rotationOwner = owner.name
        this.rotationPriority = owner.priority

        if (clientLook) {
            localPlayer.yRot = finalRot.yaw
            localPlayer.xRot = finalRot.pitch
        }
    }

    fun resetImmediate() {
        currentRotation = null
        previousRotation = null
        rotationOwner = null
        rotationPriority = 0
        keepTicks = 0
        updatedThisTick = false
        targetInputYaw = null
        MoveFixProcessor.reset()
    }

    fun onPreUpdate() {
        if (!inGame) {
            resetImmediate()
            return
        }
        val localPlayer = mc.player ?: run {
            resetImmediate()
            return
        }
        previousRotation = currentRotation ?: Rotation(localPlayer.yRot, localPlayer.xRot)
        updatedThisTick = false
    }

    fun onPostUpdate() {
        if (!inGame) {
            resetImmediate()
            return
        }
        val localPlayer = mc.player ?: run {
            resetImmediate()
            return
        }

        if (ActionCoordinator.manualUseActive()) {
            resetImmediate()
            return
        }

        val current = currentRotation ?: return
        if (updatedThisTick) return

        if (keepTicks > 0) {
            keepTicks--
            return
        }

        val cameraRot = Rotation(localPlayer.yRot, localPlayer.xRot).normalizeTo(current)
        val dYaw = Mth.wrapDegrees(cameraRot.yaw - current.yaw)
        val dPitch = cameraRot.pitch - current.pitch
        val dist = hypot(dYaw, dPitch)

        if (dist <= 1.2f || returnSpeed >= 180.0f) {
            resetImmediate()
            return
        }

        val stepFactor = (returnSpeed / dist).coerceIn(0.0f, 1.0f)
        val stepped = Rotation(
            current.yaw + dYaw * stepFactor,
            (current.pitch + dPitch * stepFactor).coerceIn(-90.0f, 90.0f)
        )
        val finalRot = quantize(stepped, current)
        if (finalRot.angleTo(cameraRot) <= 1.2f) {
            resetImmediate()
        } else {
            currentRotation = finalRot
        }
    }

    fun onInputUpdate(input: ClientInput) {
        targetInputYaw = null
        val player = mc.player ?: return
        val rotation = currentRotation
        if (rotation != null && activeMoveFix != MoveFixMode.TARGET) {
            MoveFixProcessor.applyMoveFix(input, activeMoveFix, rotation.yaw, player.yRot)
            return
        }

        val target = when (rotationOwner) {
            null, HitAuraModule.name -> HitAuraModule.moveFixTarget
            AnchorAuraModule.name -> AnchorAuraModule.currentTarget
            ScaffoldModule.name -> HitAuraModule.currentTarget ?: CrystalAuraModule.currentTarget ?: AnchorAuraModule.currentTarget
            CrystalAuraModule.name, ActionCoordinator.crystalTerrainOwner().name,
            ActionCoordinator.boostedCrystalTerrainOwner().name -> CrystalAuraModule.currentTarget
            else -> null
        } ?: return
        if (!target.isAlive || target.isRemoved || target.level() !== player.level()) return

        val center = target.boundingBox.center
        val dx = center.x - player.x
        val dz = center.z - player.z
        if (dx * dx + dz * dz < 1e-8) return
        val targetYaw = Math.toDegrees(atan2(-dx, dz)).toFloat()
        val baseYaw = rotation?.yaw ?: player.yRot
        targetInputYaw = baseYaw
        MoveFixProcessor.applyMoveFix(input, MoveFixMode.TARGET, baseYaw, targetYaw)
    }

    fun getMovementYaw(defaultYaw: Float): Float {
        targetInputYaw?.let { return it }
        if (activeMoveFix == MoveFixMode.OFF || activeMoveFix == MoveFixMode.TARGET) return defaultYaw
        return currentRotation?.yaw ?: defaultYaw
    }

    fun lockOutgoingRotation() {
        if (currentRotation == null) return
        updatedThisTick = true
    }


    fun onPreSendChanges(localPlayer: LocalPlayer) {
        val rot = currentRotation ?: return
        savedYaw = localPlayer.yRot
        savedPitch = localPlayer.xRot
        localPlayer.yRot = rot.yaw
        localPlayer.xRot = rot.pitch
        packetRotationApplied = true
    }

    fun onPostSendChanges(localPlayer: LocalPlayer) {
        if (!packetRotationApplied) return
        localPlayer.yRot = savedYaw
        localPlayer.xRot = savedPitch
        packetRotationApplied = false
    }
}
