package meow.ancient.module.modules.player

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.PLAYER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.InventoryUtil
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.client.util.movement.WindPearlPhysics
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.KeyPressEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.projectile.ProjectileUtil
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import sweetie.evaware.flora.api.Commando

object WindPearlModule : Module(name = "Wind Pearl", category = PLAYER) {
    enum class Mode(val label: String) { UP("Up"), CAMERA("Camera") }

    private val mode by enum("Mode", Mode.UP, nameMapper = { it.label })
    private val throwKey by keybind("Throw Key", InputConstants.UNKNOWN.value)

    private data class ItemUse(val hand: InteractionHand, val slot: Int)
    private data class PlayerPosition(val player: LocalPlayer, val position: Vec3)
    private class Attempt(val player: LocalPlayer, val level: ClientLevel, val look: Rotation, val requestedTick: Int) {
        var thrown: Thrown? = null
        var waitingForSlot = false
    }
    private class Thrown(val expected: WindPearlPhysics.Pearl, val tick: Int) {
        var observed: Observed? = null
    }
    private data class Observed(val entity: ThrownEnderpearl, val start: WindPearlPhysics.Pearl)

    private var attempt: Attempt? = null
    private var previousPosition: PlayerPosition? = null

    init {
        ClientEntityEvents.ENTITY_LOAD.register { entity, level ->
            val current = attempt ?: return@register
            val thrown = current.thrown ?: return@register
            if (level !== current.level || thrown.observed != null || entity !is ThrownEnderpearl
                || entity.owner !== current.player || entity.position().distanceToSqr(thrown.expected.position) > 1.0
                || entity.deltaMovement.distanceToSqr(thrown.expected.velocity) > 0.25) return@register
            thrown.observed = Observed(entity, WindPearlPhysics.Pearl(entity.position(), entity.deltaMovement, entity.gravity))
        }
    }

    override fun onDisable() = reset()

    internal fun isWaitingForSlot(): Boolean = attempt?.waitingForSlot == true

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    @Commando
    fun onKey(event: KeyPressEvent) {
        if (event.cancel || event.action != InputConstants.PRESS || event.key == InputConstants.UNKNOWN.value
            || event.key != throwKey || mc.gui.screen() != null || attempt != null) return
        val player = mc.player ?: return
        val level = mc.level ?: return
        if (!canThrow(player)) return
        event.cancel = true
        if (findUse(player, Items.ENDER_PEARL) == null || findUse(player, Items.WIND_CHARGE) == null) {
            ChatUtil.error("Wind Pearl: need a ready pearl and wind charge in the hotbar or offhand.")
            return
        }
        val camera = mc.gameRenderer.mainCamera()
        val look = when {
            mode == Mode.UP -> Rotation(player.yRot, -90f)
            camera.isInitialized -> Rotation(camera.yRot(), camera.xRot())
            else -> Rotation(player.yRot, player.xRot)
        }
        attempt = Attempt(player, level, look, player.tickCount)
    }

    @Commando(priority = 120)
    fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player ?: run { reset(); return }
        val position = player.position()
        val movement = previousPosition?.takeIf { it.player === player }?.let { position.subtract(it.position) }
            ?: player.knownMovement
        previousPosition = PlayerPosition(player, position)
        val current = attempt ?: return
        current.waitingForSlot = false
        if (current.player !== player || mc.level !== current.level || !canThrow(player)) {
            attempt = null
            return
        }
        val thrown = current.thrown
        if (thrown == null) {
            if (player.tickCount - current.requestedTick > 8) end("couldn't start the throw.")
            else start(current, movement)
            return
        }
        val age = player.tickCount - thrown.tick
        val observed = thrown.observed
        if (age > WindPearlPhysics.MAX_DELAY || observed?.entity?.isRemoved == true) {
            end(if (observed == null) "the server did not confirm the pearl in time." else "the interception window closed.")
            return
        }
        if (observed == null || age < 1 || !ActionCoordinator.canAct(this)) return
        val use = findUse(player, Items.WIND_CHARGE) ?: return
        val plan = plan(current, observed.start, age, movement, 0) ?: run {
            end("no clear intercept for this throw.")
            return
        }
        if (plan.delay == 0 && use(current, use, plan.rotation)) attempt = null
    }

    private fun start(current: Attempt, movement: Vec3) {
        val player = current.player
        if (!ActionCoordinator.canAct(this)) return
        val pearlUse = findUse(player, Items.ENDER_PEARL)
        if (pearlUse == null || findUse(player, Items.WIND_CHARGE) == null) {
            end("pearl or wind charge is no longer ready.")
            return
        }
        val launch = WindPearlPhysics.Launch(player.eyePosition, inheritedMovement(movement, player.onGround()))
        val pearl = WindPearlPhysics.launchPearl(launch, current.look)
        val latency = player.connection.getPlayerInfo(player.uuid)?.latency ?: 0
        val confirmDelay = (latency.coerceAtLeast(0) / 50 + 1).coerceAtMost(WindPearlPhysics.MAX_DELAY)
        if (plan(current, pearl, 0, movement, confirmDelay) == null) {
            end("no clear intercept along that direction.")
        } else if (use(current, pearlUse, current.look)) {
            current.thrown = Thrown(pearl, player.tickCount)
        }
    }

    private fun plan(current: Attempt, pearl: WindPearlPhysics.Pearl, age: Int, movement: Vec3, minDelay: Int): WindPearlPhysics.Intercept? {
        val player = current.player
        val level = current.level
        val path = WindPearlPhysics.trace(pearl, { position ->
            val block = BlockPos.containing(position)
            val fluid = level.getFluidState(block)
            fluid.`is`(FluidTags.WATER) && position.y < block.y + fluid.getHeight(level, block)
        }, { from, to -> clear(level, player, from, to, false) })
        val launches = predictLaunches(player, level, movement, WindPearlPhysics.MAX_DELAY - age)
        return WindPearlPhysics.intercept(path, age, launches, minDelay, current.look.yaw) { from, to ->
            to.y < level.maxY + 30 && clear(level, player, from, to, true)
        }
    }

    private fun predictLaunches(player: LocalPlayer, level: ClientLevel, movement: Vec3, horizon: Int): List<WindPearlPhysics.Launch> = buildList {
        var eye = player.eyePosition
        var box = player.boundingBox
        var grounded = player.onGround()
        var velocity = player.deltaMovement
        var previousMove = movement
        repeat(horizon + 1) { delay ->
            add(WindPearlPhysics.Launch(eye, inheritedMovement(previousMove, grounded)))
            if (delay == horizon) return@buildList
            val desired = if (grounded) Vec3(movement.x, -0.08, movement.z) else velocity
            val step = Entity.collideBoundingBox(player, desired, box, level, emptyList())
            grounded = desired.y < 0 && step.y != desired.y
            previousMove = step
            eye = eye.add(step)
            box = box.move(step)
            velocity = Vec3(step.x * 0.91f, ((if (step.y == desired.y) step.y else 0.0) - player.gravity) * 0.98f, step.z * 0.91f)
        }
    }

    private fun inheritedMovement(movement: Vec3, grounded: Boolean): Vec3 =
        if (grounded) Vec3(movement.x, 0.0, movement.z) else movement

    private fun clear(level: ClientLevel, player: LocalPlayer, from: Vec3, to: Vec3, wind: Boolean): Boolean {
        if (!level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(to))) return false
        val clip = ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())
        if (level.clipIncludingBorder(clip).type != HitResult.Type.MISS) return false
        return ProjectileUtil.getEntityHitResult(level, player, from, to, AABB(from, to).inflate(0.5), { entity ->
            entity.canBeHitByProjectile() && (!wind || !entity.noPhysics && !entity.`is`(EntityTypes.END_CRYSTAL)
                && !entity.`is`(EntityTypes.WIND_CHARGE) && !entity.`is`(EntityTypes.BREEZE_WIND_CHARGE))
        }, 0f) == null
    }

    private fun findUse(player: LocalPlayer, item: Item): ItemUse? {
        val selected = player.inventory.selectedSlot
        if (player.mainHandItem.`is`(item) && !player.cooldowns.isOnCooldown(player.mainHandItem)) return ItemUse(InteractionHand.MAIN_HAND, selected)
        if (player.offhandItem.`is`(item) && !player.cooldowns.isOnCooldown(player.offhandItem)) return ItemUse(InteractionHand.OFF_HAND, -1)
        for (slot in 0..8) {
            val stack = player.inventory.getItem(slot)
            if (stack.`is`(item) && !player.cooldowns.isOnCooldown(stack)) return ItemUse(InteractionHand.MAIN_HAND, slot)
        }
        return null
    }

    private fun use(current: Attempt, itemUse: ItemUse, rotation: Rotation): Boolean {
        val owner = ActionCoordinator.resolveOwner(this)
        return ActionCoordinator.withOwner(owner) {
            if (itemUse.hand == InteractionHand.OFF_HAND) return@withOwner InventoryUtil.useItemPacket(itemUse.hand, rotation)
            var sent = false
            current.waitingForSlot = true
            SilentSwapUtil.withSlot(itemUse.slot) {
                current.waitingForSlot = false
                sent = SilentSwapUtil.withServerSelection { InventoryUtil.useItemPacket(itemUse.hand, rotation) }
            }
            sent
        }
    }

    private fun canThrow(player: LocalPlayer): Boolean = player.isAlive && !player.isSpectator && !player.isPassenger
        && player.connection.hasClientLoaded() && player.connection.connection.isConnected && mc.gameMode != null
        && mc.gui.screen() == null && player.containerMenu === player.inventoryMenu && player.inventoryMenu.carried.isEmpty
        && AnticheatManager.canUseContext(player)

    private fun end(reason: String) {
        attempt = null
        ChatUtil.error("Wind Pearl: $reason")
    }

    private fun reset() {
        attempt = null
        previousPosition = null
    }
}
