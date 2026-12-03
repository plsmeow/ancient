package meow.ancient.client.navigation

import meow.ancient.client.extensions.movementForward
import meow.ancient.client.extensions.movementSideways
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.IBaritoneProvider
import meow.ancient.client.navigation.baritone.api.event.events.PacketEvent
import meow.ancient.client.navigation.baritone.api.event.events.PlayerUpdateEvent
import meow.ancient.client.navigation.baritone.api.event.events.RotationMoveEvent
import meow.ancient.client.navigation.baritone.api.event.events.SprintStateEvent
import meow.ancient.client.navigation.baritone.api.event.events.TickEvent
import meow.ancient.client.navigation.baritone.api.event.events.WorldEvent
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementAscend
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementDescend
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementDiagonal
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementDownward
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementFall
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementParkour
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementPillar
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementTraverse
import meow.ancient.client.navigation.baritone.process.ElytraProcess
import meow.ancient.client.navigation.baritone.cache.WorldProvider
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.action.ActionGroup
import meow.ancient.client.util.action.ActionOwner
import meow.ancient.client.util.inventory.SlownessManager
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.event.EventManager
import meow.ancient.event.events.MovementInputEvent
import meow.ancient.module.modules.movement.AirStuckModule
import meow.ancient.module.modules.movement.ElytraRecastModule
import meow.ancient.module.modules.movement.NoWebModule
import meow.ancient.module.modules.movement.InventoryMoveModule
import meow.ancient.module.modules.movement.FlyTargetModule
import meow.ancient.module.modules.movement.ScaffoldModule
import meow.ancient.module.modules.movement.StepModule
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet
import net.minecraft.world.phys.Vec3
import java.util.function.BiFunction
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

object BaritoneIntegration {
    private val owner = ActionOwner("Baritone", ActionGroup.UTILITY, 100)
    @Volatile private var provider: IBaritoneProvider? = null
    private var player: LocalPlayer? = null
    private var level: ClientLevel? = null
    private var tick: BiFunction<EventState, TickEvent.Type, TickEvent>? = null
    private var lastFlyMotion: Vec3? = null
    private var inputEvent: MovementInputEvent? = null

    fun init() {
        provider = BaritoneAPI.getProvider()
    }

    fun shutdown() {
        if (provider == null) return
        onPlayerReset()
        provider = null
        Baritone.shutdownExecutor()
        WorldProvider.saveAll()
        SettingsUtil.save(BaritoneAPI.getSettings())
    }

    @JvmStatic fun forPlayer(player: LocalPlayer?): IBaritone? =
        if (player == null) null else provider?.getBaritoneForPlayer(player)

    @JvmStatic fun forConnection(listener: ClientPacketListener): IBaritone? =
        provider?.getBaritoneForConnection(listener)

    @JvmStatic fun isActing(): Boolean = provider != null && ActionCoordinator.resolveOwner() === owner

    internal fun <T> withOwner(action: () -> T): T = ActionCoordinator.withOwner(owner, action)

    @JvmStatic fun blockingReason(): String? {
        val mc = Minecraft.getInstance()
        return if (mc.player == null || mc.level == null) "Join a world first" else null
    }

    private fun shouldPauseNavigation(player: LocalPlayer?): Boolean =
        AirStuckModule.isEnabled() || InventoryMoveModule.isInventoryActionSlowed() ||
            (player != null && FlyTargetModule.getMotion(player) != null)

    @JvmStatic fun onPlayerReset() {
        val current = provider ?: return
        withOwner {
            for (instance in current.getAllBaritones()) {
                (instance as Baritone).resetSession()
            }
        }
        if (RotationManager.rotationOwner == owner.name) RotationManager.resetImmediate()
        lastFlyMotion = null
        player = null
        level = null
    }

    @JvmStatic fun beforeTick() {
        val current = provider ?: return
        val mc = Minecraft.getInstance()
        if (mc.player != null && mc.level != null) ActionCoordinator.beginTick()
        if (player !== mc.player || level !== mc.level) {
            if (player != null || level != null) onPlayerReset()
            player = mc.player
            level = mc.level
        }
        val next = TickEvent.createNextProvider()
        tick = next
        withOwner {
            for (instance in current.getAllBaritones()) {
                val baritone = instance as Baritone
                val type = tickType(instance)
                if (type === TickEvent.Type.IN) {
                    val control = baritone.getPathingControlManager()
                    val navigationActive = control.hasActiveProcessOtherThan(null) || baritone.getPathingBehavior().hasPath()
                    if (instance === current.getPrimaryBaritone()) {
                        control.integrationPaused = navigationActive && shouldPauseNavigation(mc.player)
                    }
                }
                instance.getGameEventHandler().onTick(next.apply(EventState.PRE, type))
            }
        }
    }

    @JvmStatic fun afterTick() {
        val current = provider ?: return
        val event = tick ?: return
        tick = null
        withOwner {
            for (instance in current.getAllBaritones()) {
                instance.getGameEventHandler().onPostTick(event.apply(EventState.POST, tickType(instance)))
            }
        }
    }

    private fun tickType(baritone: IBaritone): TickEvent.Type {
        val client = baritone.getPlayerContext().minecraft()
        return if (client.player != null && client.level != null) TickEvent.Type.IN else TickEvent.Type.OUT
    }

    @JvmStatic fun worldChanged(next: ClientLevel?, state: EventState) {
        val current = provider ?: return
        if (state === EventState.PRE) {
            val previous = Minecraft.getInstance().level
            if (previous == null && next == null) return
            if (previous !== next) onPlayerReset()
        }
        current.getPrimaryBaritone().getGameEventHandler().onWorldEvent(WorldEvent(next, state))
    }

    @JvmStatic fun beforePlayerUpdate() {
        val baritone = forPlayer(Minecraft.getInstance().player) as? Baritone ?: return
        withOwner {
            val enabled = !baritone.getPathingControlManager().integrationPaused
            baritone.getLookBehavior().applyTarget(enabled)
            baritone.getInputOverrideHandler().applyActions(enabled && baritone.getLookBehavior().acceptsActions(), enabled)
        }
    }

    @JvmStatic fun playerUpdate(player: LocalPlayer, state: EventState) {
        val baritone = forPlayer(player) ?: return
        withOwner { baritone.getGameEventHandler().onPlayerUpdate(PlayerUpdateEvent(state)) }
    }

    @JvmStatic fun afterPlayerUpdate() {
        Minecraft.getInstance().player?.let { playerUpdate(it, EventState.POST) }
    }

    @JvmStatic fun afterInput(input: ClientInput, rotationRelative: Boolean) {
        ScaffoldModule.onBeforeInputUpdate()
        if (!rotationRelative) RotationManager.onInputUpdate(input)
        val event = inputEvent?.takeIf { it.input === input } ?: MovementInputEvent(input).also { inputEvent = it }
        EventManager.post(event)
        InventoryMoveModule.applySlownessInput(input)
        SlownessManager.applyToInput(input)
        ElytraRecastModule.onInputUpdate(input)
    }

    @JvmStatic fun motion(player: LocalPlayer): Vec3? {
        val baritone = forPlayer(player) as? Baritone ?: return null
        val next = if (baritone.getPathingControlManager().integrationPaused || blockingReason() != null) null
            else baritone.getFlyProcess().motion(player)
        if (next != null) {
            lastFlyMotion = next
            return next
        }
        val previous = lastFlyMotion ?: return null
        lastFlyMotion = null
        return if (player.deltaMovement == previous) Vec3.ZERO else null
    }

    @JvmStatic fun sprint(player: LocalPlayer, vanilla: Boolean): Boolean {
        val current = provider ?: return vanilla
        val baritone = forPlayer(player) ?: return vanilla
        val event = SprintStateEvent()
        baritone.getGameEventHandler().onPlayerSprintState(event)
        return event.getState() ?: (baritone === current.getPrimaryBaritone() && vanilla)
    }

    @JvmStatic fun isWalking(player: LocalPlayer?): Boolean = forPlayer(player)?.getPathingBehavior()?.isPathing() == true
    @JvmStatic fun ridingUpdate(player: LocalPlayer) {
        val baritone = forPlayer(player) as? Baritone ?: return
        withOwner { baritone.getLookBehavior().pig() }
    }
    @JvmStatic fun allowSwimmingStart(player: LocalPlayer): Boolean =
        Baritone.settings().allowSwimming.value && isWalking(player) && player.isInWater && player.isSprinting

    @JvmStatic fun isPaused(): Boolean =
        (provider?.getPrimaryBaritone() as? Baritone)?.getPathingControlManager()?.let {
            it.commandPaused || it.integrationPaused
        } == true

    @JvmStatic fun isControllingMovement(player: LocalPlayer? = Minecraft.getInstance().player): Boolean {
        val baritone = forPlayer(player) as? Baritone ?: return false
        val control = baritone.getPathingControlManager()
        if (control.commandPaused || control.integrationPaused) return false
        return baritone.getPathingBehavior().isPathing()
            || baritone.getElytraProcess().isActive()
            || baritone.getFlyProcess().isActive()
            || baritone.getInputOverrideHandler().inControl()
    }

    @JvmStatic fun isControllingFlight(player: LocalPlayer? = Minecraft.getInstance().player): Boolean {
        val baritone = forPlayer(player) as? Baritone ?: return false
        val control = baritone.getPathingControlManager()
        if (control.commandPaused || control.integrationPaused) return false
        return baritone.getElytraProcess().isActive() || baritone.getFlyProcess().isActive()
    }

    @JvmStatic fun isElytraFlying(player: LocalPlayer? = Minecraft.getInstance().player): Boolean {
        if (player == null || !player.isFallFlying) return false
        val baritone = forPlayer(player) as? Baritone ?: return false
        val control = baritone.getPathingControlManager()
        return !control.commandPaused && !control.integrationPaused && baritone.getElytraProcess().isActive()
    }

    @JvmStatic fun elytraFlyMotion(player: LocalPlayer): Vec3? {
        if (!isElytraFlying(player)) return null
        val baritone = forPlayer(player) as? Baritone ?: return null
        return (baritone.getElytraProcess() as? ElytraProcess)?.controlledFlyMotion(player)
    }

    @JvmStatic fun shouldPauseScaffold(player: LocalPlayer? = Minecraft.getInstance().player): Boolean {
        if (!isControllingMovement(player)) return false
        val baritone = forPlayer(player) as? Baritone ?: return false
        if (baritone.getElytraProcess().isActive() || baritone.getFlyProcess().isActive()) return true
        val executor = baritone.getPathingBehavior().getCurrent() ?: return false
        val pos = executor.getPosition()
        val movements = executor.getPath().movements()
        if (pos !in movements.indices) return false
        val current = movements[pos]
        return current is MovementDescend || current is MovementFall || current is MovementParkour || current is MovementDownward
    }

    @JvmStatic fun effectiveMovementYaw(player: LocalPlayer): Float {
        if (isControllingMovement(player)) {
            val baritone = forPlayer(player) as? Baritone
            val desired = baritone?.getLookBehavior()?.desiredYaw()
            if (desired != null) return desired
        }
        return RotationManager.getMovementYaw(player.yRot)
    }

    @JvmStatic fun effectiveForward(player: LocalPlayer): Float {
        val baritone = forPlayer(player) as? Baritone
        if (baritone != null && isControllingMovement(player) && baritone.getInputOverrideHandler().inControl()) {
            val input = baritone.getInputOverrideHandler()
            return (if (input.isInputForcedDown(Input.MOVE_FORWARD)) 1f else 0f) -
                (if (input.isInputForcedDown(Input.MOVE_BACK)) 1f else 0f)
        }
        return player.input.movementForward
    }

    @JvmStatic fun effectiveSideways(player: LocalPlayer): Float {
        val baritone = forPlayer(player) as? Baritone
        if (baritone != null && isControllingMovement(player) && baritone.getInputOverrideHandler().inControl()) {
            val input = baritone.getInputOverrideHandler()
            return (if (input.isInputForcedDown(Input.MOVE_LEFT)) 1f else 0f) -
                (if (input.isInputForcedDown(Input.MOVE_RIGHT)) 1f else 0f)
        }
        return player.input.movementSideways
    }

    @JvmStatic fun effectiveJump(player: LocalPlayer): Boolean {
        val baritone = forPlayer(player) as? Baritone
        if (baritone != null && isControllingMovement(player) && baritone.getInputOverrideHandler().inControl()) {
            return baritone.getInputOverrideHandler().isInputForcedDown(Input.JUMP)
        }
        return Minecraft.getInstance().options.keyJump.isDown
    }

    @JvmStatic fun effectiveSneak(player: LocalPlayer): Boolean {
        val baritone = forPlayer(player) as? Baritone
        if (baritone != null && isControllingMovement(player) && baritone.getInputOverrideHandler().inControl()) {
            return baritone.getInputOverrideHandler().isInputForcedDown(Input.SNEAK)
        }
        return Minecraft.getInstance().options.keyShift.isDown
    }

    @JvmStatic fun speedMovement(player: LocalPlayer, desiredSpeed: Double): Vec3? {
        if (!isControllingMovement(player)) return null
        val baritone = forPlayer(player) as? Baritone ?: return null
        if (InventoryMoveModule.isInventoryActionSlowed()) return Vec3(0.0, player.deltaMovement.y, 0.0)
        if (NoWebModule.isEnabled() && NoWebModule.isInsideCobweb()) return null
        if (baritone.getElytraProcess().isActive() && player.isFallFlying) return null
        if (baritone.getFlyProcess().isActive()) return null
        val input = baritone.getInputOverrideHandler()
        if (!input.inControl()) return null
        val forward = (if (input.isInputForcedDown(Input.MOVE_FORWARD)) 1f else 0f) -
            (if (input.isInputForcedDown(Input.MOVE_BACK)) 1f else 0f)
        val sideways = (if (input.isInputForcedDown(Input.MOVE_LEFT)) 1f else 0f) -
            (if (input.isInputForcedDown(Input.MOVE_RIGHT)) 1f else 0f)
        val horizontalVel = hypot(player.deltaMovement.x, player.deltaMovement.z)
        if (forward == 0f && sideways == 0f) {
            return if (horizontalVel > 0.25) Vec3(0.0, player.deltaMovement.y, 0.0) else null
        }
        if (input.isInputForcedDown(Input.SNEAK)) return clampResidualSpeed(player, horizontalVel)
        var effectiveSpeed = desiredSpeed
        val executor = baritone.getPathingBehavior().getCurrent()
        if (executor != null) {
            val movements = executor.getPath().movements()
            val pos = executor.getPosition()
            if (pos in movements.indices) {
                val current = movements[pos]
                val precision = current is MovementPillar || current is MovementDownward ||
                    current is MovementFall || current is MovementParkour ||
                    (current is MovementTraverse && !MovementHelper.canWalkOn(baritone.getPlayerContext(), current.getDest().below())) ||
                    (current is MovementAscend && !Baritone.settings().assumeStep.value && StepModule.effectiveStepHeight() < (current.getDest().y - current.getSrc().y))
                if (precision) return clampResidualSpeed(player, horizontalVel)
                val dir = current.getDirection()
                var lastIdx = pos
                while (lastIdx + 1 < movements.size) {
                    val next = movements[lastIdx + 1]
                    val nextDir = next.getDirection()
                    if (nextDir.x != dir.x || nextDir.z != dir.z) break
                    if (lastIdx - pos > desiredSpeed * 2.0 + 4.0) break
                    val stepOk = when (next) {
                        is MovementTraverse -> MovementHelper.canWalkOn(baritone.getPlayerContext(), next.getDest().below())
                        is MovementDiagonal -> next.getDest().y == next.getSrc().y && MovementHelper.canWalkOn(baritone.getPlayerContext(), next.getDest().below())
                        is MovementAscend -> Baritone.settings().assumeStep.value || StepModule.effectiveStepHeight() >= (next.getDest().y - next.getSrc().y)
                        else -> false
                    }
                    if (!stepOk) break
                    val bsi = baritone.bsi
                    if (bsi != null && (next as? Movement)?.let { it.toBreak(bsi).isNotEmpty() || it.toPlace(bsi).isNotEmpty() } == true) break
                    lastIdx++
                }
                val endDest = movements[lastIdx].getDest()
                val distToEnd = hypot(endDest.x + 0.5 - player.x, endDest.z + 0.5 - player.z)
                if (distToEnd < desiredSpeed * 1.25) {
                    if (distToEnd <= 0.2) return clampResidualSpeed(player, horizontalVel)
                    effectiveSpeed = min(desiredSpeed, distToEnd * 0.75)
                }
            }
        }
        var yaw = effectiveMovementYaw(player)
        var strafe = 90.0f * sideways
        if (forward != 0.0f) strafe *= forward * 0.5f
        yaw -= strafe
        if (forward < 0.0f) yaw -= 180.0f
        val rad = Math.toRadians(yaw.toDouble())
        return Vec3(-sin(rad) * effectiveSpeed, player.deltaMovement.y, cos(rad) * effectiveSpeed)
    }

    @JvmStatic fun shouldPauseVulcanSpeed(player: LocalPlayer): Boolean {
        if (!isControllingMovement(player)) return false
        if (effectiveJump(player) || effectiveSneak(player)) return true
        val baritone = forPlayer(player) as? Baritone ?: return false
        val executor = baritone.getPathingBehavior().getCurrent() ?: return false
        val movements = executor.getPath().movements()
        val pos = executor.getPosition()
        if (pos !in movements.indices) return false
        val current = movements[pos]
        if (current !is MovementTraverse && current !is MovementDiagonal) return true
        if (current is MovementTraverse && !MovementHelper.canWalkOn(baritone.getPlayerContext(), current.getDest().below())) return true
        val dir = current.getDirection()
        var lastIdx = pos
        while (lastIdx + 1 < movements.size) {
            val next = movements[lastIdx + 1]
            val nextDir = next.getDirection()
            if (nextDir.x != dir.x || nextDir.z != dir.z) break
            if (next !is MovementTraverse && !(next is MovementDiagonal && next.getDest().y == next.getSrc().y)) break
            lastIdx++
        }
        val endDest = movements[lastIdx].getDest()
        return hypot(endDest.x + 0.5 - player.x, endDest.z + 0.5 - player.z) < 1.0
    }

    private fun clampResidualSpeed(player: LocalPlayer, horizontalVel: Double): Vec3? {
        if (horizontalVel <= 0.2873) return null
        val scale = 0.21585 / horizontalVel
        return Vec3(player.deltaMovement.x * scale, player.deltaMovement.y, player.deltaMovement.z * scale)
    }

    @JvmStatic fun movementRotation(player: LocalPlayer, type: RotationMoveEvent.Type, yaw: Float, pitch: Float): RotationMoveEvent? {
        val baritone = forPlayer(player) ?: return null
        val event = RotationMoveEvent(type, yaw, pitch)
        baritone.getGameEventHandler().onPlayerRotationMove(event)
        return event
    }
    @JvmStatic fun overridesMovementRotation(entity: Entity): Boolean =
        entity is LocalPlayer && (forPlayer(entity) as? Baritone)?.getLookBehavior()?.overridesMovementRotation() == true


    @JvmStatic fun packet(connection: Connection, packet: Packet<*>, state: EventState, outgoing: Boolean) {
        val current = provider ?: return
        for (baritone in current.getAllBaritones()) {
            if (baritone.getPlayerContext().minecraft().player?.connection?.connection !== connection) continue
            val event = PacketEvent(connection, state, packet)
            if (outgoing) baritone.getGameEventHandler().onSendPacket(event)
            else baritone.getGameEventHandler().onReceivePacket(event)
        }
    }
}
