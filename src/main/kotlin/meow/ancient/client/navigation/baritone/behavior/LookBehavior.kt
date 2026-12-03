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

package meow.ancient.client.navigation.baritone.behavior

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.behavior.ILookBehavior
import meow.ancient.client.navigation.baritone.api.behavior.look.IAimProcessor
import meow.ancient.client.navigation.baritone.api.behavior.look.ITickableAimProcessor
import meow.ancient.client.navigation.baritone.api.event.events.*
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.behavior.look.ForkableRandom
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.Rotation as ClientRotation
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import java.util.ArrayDeque
import java.util.Deque
import java.util.Optional

class LookBehavior(baritone: Baritone) : Behavior(baritone), ILookBehavior {
    private var target: Target? = null
    private var serverRotation: Rotation? = null
    private var prevRotation: Rotation? = null
    private val processor = AimProcessor(baritone.getPlayerContext())
    private val smoothYawBuffer: Deque<Float> = ArrayDeque()
    private val smoothPitchBuffer: Deque<Float> = ArrayDeque()
    private var accepted = false
    private var afterAim: (() -> Unit)? = null

    internal fun deferAction(action: () -> Unit) {
        afterAim = action
    }

    internal fun acceptsActions(): Boolean = accepted &&
        (target == null && RotationManager.rotationOwner == null ||
            target?.mode === Target.Mode.NONE && RotationManager.rotationOwner == null ||
            RotationManager.rotationOwner == "Baritone")
    internal fun overridesMovementRotation(): Boolean = acceptsActions() && target != null
    internal fun desiredYaw(): Float? = target?.rotation?.getYaw()

    internal fun applyTarget(enabled: Boolean) {
        accepted = false
        val desired = target
        if (!enabled) {
            afterAim = null
            return
        }
        if (desired == null) {
            accepted = ActionCoordinator.canAct() && (RotationManager.rotationOwner == null || RotationManager.rotationOwner == "Baritone")
        } else if (desired.mode === Target.Mode.NONE) {
            accepted = ActionCoordinator.canAct() && (RotationManager.rotationOwner == null || RotationManager.rotationOwner == "Baritone")
        } else {
            val actual = processor.peekRotation(desired.rotation)
            RotationManager.setRotation(ClientRotation(actual.getYaw(), actual.getPitch()),
                moveFix = MoveFixMode.SILENT, gcd = false, keepTicks = 0,
                clientLook = desired.mode === Target.Mode.CLIENT)
            accepted = RotationManager.rotationOwner == "Baritone"
            if (accepted) {
                smoothYawBuffer.addLast(desired.rotation.getYaw())
                while (smoothYawBuffer.size > Baritone.settings().smoothLookTicks.value) smoothYawBuffer.removeFirst()
                smoothPitchBuffer.addLast(desired.rotation.getPitch())
                while (smoothPitchBuffer.size > Baritone.settings().smoothLookTicks.value) smoothPitchBuffer.removeFirst()
                val elytra = ctx.player().isFallFlying()
                if (desired.mode === Target.Mode.CLIENT &&
                    (if (elytra) Baritone.settings().elytraSmoothLook.value else Baritone.settings().smoothLook.value)) {
                    val yaw = smoothYawBuffer.stream().mapToDouble { it.toDouble() }.average().orElse(actual.getYaw().toDouble()).toFloat()
                    val pitch = if (elytra) smoothPitchBuffer.stream().mapToDouble { it.toDouble() }.average().orElse(actual.getPitch().toDouble()).toFloat()
                        else actual.getPitch()
                    RotationManager.setClientRotation(ClientRotation(yaw, pitch))
                }
            }
        }
        val action = afterAim
        afterAim = null
        if (acceptsActions()) action?.invoke()
    }

    internal fun resetSession() {
        target = null
        serverRotation = null
        prevRotation = null
        accepted = false
        afterAim = null
        smoothYawBuffer.clear()
        smoothPitchBuffer.clear()
    }

    override fun updateTarget(rotation: Rotation, blockInteract: Boolean) {
        target = Target(rotation, Target.Mode.resolve(ctx, blockInteract))
    }

    override fun getAimProcessor(): IAimProcessor = processor

    override fun onTick(event: TickEvent) {
        if (event.getType() == TickEvent.Type.IN) {
            processor.tick()
        }
    }

    override fun onPlayerUpdate(event: PlayerUpdateEvent) {
        if (event.getState() === EventState.POST) {
            target = null
            accepted = false
            afterAim = null
        }
    }

    override fun onSendPacket(event: PacketEvent) {
        if (event.getPacket() !is ServerboundMovePlayerPacket) {
            return
        }
        val packet = event.getPacket() as ServerboundMovePlayerPacket
        if (packet is ServerboundMovePlayerPacket.Rot || packet is ServerboundMovePlayerPacket.PosRot) {
            serverRotation = Rotation(packet.getYRot(0.0f), packet.getXRot(0.0f))
        }
    }

    override fun onWorldEvent(event: WorldEvent) {
        resetSession()
    }

    fun pig() {
        if (!acceptsActions()) return
        val rotation = RotationManager.getServerRotation()
        RotationManager.setClientRotation(rotation)
    }

    fun getEffectiveRotation(): Optional<Rotation> {
        val actual = RotationManager.getServerRotation()
        return Optional.of(Rotation(actual.yaw, actual.pitch))
    }

    override fun onPlayerRotationMove(event: RotationMoveEvent) {
        if (!acceptsActions() || target == null) return
        val actual = if (target!!.mode === Target.Mode.NONE) processor.peekRotation(target!!.rotation)
            else getEffectiveRotation().get()
        event.setYaw(actual.getYaw())
        event.setPitch(actual.getPitch())
    }

    private class AimProcessor(ctx: IPlayerContext) : AbstractAimProcessor(ctx) {
        override fun getPrevRotation(): Rotation {
            // Implementation will use LookBehavior.serverRotation
            return ctx.playerRotations()
        }
    }

    private abstract class AbstractAimProcessor : ITickableAimProcessor {
        @JvmField protected val ctx: IPlayerContext
        private val rand: ForkableRandom
        private var randomYawOffset: Double = 0.0
        private var randomPitchOffset: Double = 0.0

        constructor(ctx: IPlayerContext) {
            this.ctx = ctx
            rand = ForkableRandom()
        }

        private constructor(source: AbstractAimProcessor) {
            ctx = source.ctx
            rand = source.rand.fork()
            randomYawOffset = source.randomYawOffset
            randomPitchOffset = source.randomPitchOffset
        }

        final override fun peekRotation(rotation: Rotation): Rotation {
            val prev = getPrevRotation()
            var desiredYaw = rotation.getYaw()
            var desiredPitch = rotation.getPitch()
            // In other words, the target doesn't care about the pitch, so it used playerRotations().getPitch()
            // and it's safe to adjust it to a normal level
            if (desiredPitch == prev.getPitch()) {
                desiredPitch = nudgeToLevel(desiredPitch)
            }
            desiredYaw = (desiredYaw + randomYawOffset).toFloat()
            desiredPitch = (desiredPitch + randomPitchOffset).toFloat()
            return Rotation(
                calculateMouseMove(prev.getYaw(), desiredYaw),
                calculateMouseMove(prev.getPitch(), desiredPitch)
            ).clamp()
        }

        final override fun tick() {
            // randomLooking
            randomYawOffset = (rand.nextDouble() - 0.5) * Baritone.settings().randomLooking.value
            randomPitchOffset = (rand.nextDouble() - 0.5) * Baritone.settings().randomLooking.value
            // randomLooking113
            var random = rand.nextDouble() - 0.5
            if (Math.abs(random) < 0.1) {
                random *= 4
            }
            randomYawOffset += random * Baritone.settings().randomLooking113.value
        }

        final override fun advance(ticks: Int) {
            for (i in 0 until ticks) {
                tick()
            }
        }

        override fun nextRotation(rotation: Rotation): Rotation {
            val actual = peekRotation(rotation)
            tick()
            return actual
        }

        final override fun fork(): ITickableAimProcessor {
            return object : AbstractAimProcessor(this) {
                private var prev = this@AbstractAimProcessor.getPrevRotation()

                override fun nextRotation(rotation: Rotation): Rotation {
                    prev = super.nextRotation(rotation)
                    return prev
                }

                override fun getPrevRotation(): Rotation = prev
            }
        }

        protected abstract fun getPrevRotation(): Rotation

        private fun nudgeToLevel(pitch: Float): Float {
            if (pitch < -20) {
                return pitch + 1
            } else if (pitch > 10) {
                return pitch - 1
            }
            return pitch
        }

        private fun calculateMouseMove(current: Float, target: Float): Float {
            val delta = target - current
            val deltaPx = angleToMouse(delta) // yes, even the mouse movements use double
            return current + mouseToAngle(deltaPx)
        }

        private fun angleToMouse(angleDelta: Float): Double {
            val minAngleChange = mouseToAngle(1.0)
            return Math.round(angleDelta / minAngleChange).toDouble()
        }

        private fun mouseToAngle(mouseDelta: Double): Float {
            // casting float literals to double gets us the precise values used by mc
            val f = ctx.minecraft().options.sensitivity().get() * 0.6f.toDouble() + 0.2f.toDouble()
            return (mouseDelta * f * f * f * 8.0).toFloat() * 0.15f // yes, one double and one float scaling factor
        }
    }

    private class Target(@JvmField val rotation: Rotation, @JvmField val mode: Mode) {
        enum class Mode {
            CLIENT,
            SERVER,
            NONE;

            companion object {
                @JvmStatic fun resolve(ctx: IPlayerContext, blockInteract: Boolean): Mode {
                    val settings = Baritone.settings()
                    val antiCheat = settings.antiCheatCompatibility.value
                    val blockFreeLook = settings.blockFreeLook.value
                    if (ctx.player().isFallFlying()) {
                        // always need to set angles while flying
                        return if (settings.elytraFreeLook.value) SERVER else CLIENT
                    } else if (settings.allowSwimming.value && ctx.player().isSwimming()) {
                        // same idea as fall flying: pitch is what actually steers you up and down while
                        // swimming, so the angles always need to be set. SERVER restores the free look camera
                        // afterwards, so the user's view stays put either way.
                        // unless we're mining: the crosshair has to actually be on the block or objectMouseOver
                        // never sees it and we swim in place clicking at the user's view forever. same rule as
                        // the freeLook branch below
                        if (blockInteract && !blockFreeLook) {
                            return CLIENT
                        }
                        return if (settings.freeLook.value) SERVER else CLIENT
                    } else if (settings.freeLook.value) {
                        // Regardless of if antiCheatCompatibility is enabled, if a blockInteract is requested then the player
                        // rotation needs to be set somehow, otherwise Baritone will halt since objectMouseOver() will just be
                        // whatever the player is mousing over visually. Let's just settle for setting it silently.
                        if (blockInteract) {
                            return if (blockFreeLook) SERVER else CLIENT
                        }
                        return if (antiCheat) SERVER else NONE
                    }
                    // all freeLook settings are disabled so set the angles
                    return CLIENT
                }
            }
        }
    }
}
