package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PacketSendEvent
import meow.ancient.event.events.PlayerTickEndEvent
import meow.ancient.module.Module
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Items
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.floor

object BowBombModule : Module(
    name = "BowBomb",
    category = COMBAT
) {
    val modeSetting = mode("Mode", "Maximum", listOf("Normal", "Maximum", "Factorised", "Paper"))
    val mode by modeSetting
    val rotation = boolean("Rotation", false, isVisible = { mode != "Paper" })
    val factor = number("Factor", 1.0, 1.0, 20.0, 1.0, 0, isVisible = { mode != "Paper" })
    val exploitSetting = mode("Exploit", "Strong", listOf("Strong", "Fast", "Phobos"), isVisible = { mode != "Paper" })
    val exploit by exploitSetting
    val minimize = boolean("Minimize", false, isVisible = { mode != "Paper" })
    val delay = number("Delay", 5.0, 0.0, 10.0, 0.5, 1, isVisible = { mode != "Paper" })
    val paperTargets = targets(isVisible = { mode == "Paper" })
    val attackFriends by boolean("Attack Friends", false, isVisible = { mode == "Paper" })
    val interactAmount by number("Interact Amount", 1.0, 0.0, 15.0, 1.0, 0, isVisible = { mode == "Paper" })
    val prePackets by number("Spam Packets", 8.0, 0.0, 20.0, 1.0, 0, isVisible = { mode == "Paper" })
    val teleportHeight by number("Teleport Height", 60.0, 5.0, 130.0, 1.0, 0, isVisible = { mode == "Paper" })
    val maxDistance by number("Max Distance", 60.0, 5.0, 120.0, 1.0, 0, isVisible = { mode == "Paper" })
    val targetOffset by number("Above Target Offset", 0.01, 0.0, 10.0, 0.01, 2, isVisible = { mode == "Paper" })
    val horizontalOffset by number("Horizontal Offset", 0.05, 0.001, 0.99, 0.001, 3, isVisible = { mode == "Paper" })
    val yOffset by number("Y Offset", 0.01, 0.001, 0.99, 0.001, 3, isVisible = { mode == "Paper" })
    val bowMachinegun by boolean("Bow Machinegun", true, isVisible = { mode == "Paper" })
    val chargeTicks by number("Charge Ticks", 4.0, 4.0, 60.0, 1.0, 0,
        isVisible = { mode == "Paper" && bowMachinegun })

    val selection = multiMode(
        "Selection",
        setOf("Bows", "EPearls", "XP", "Eggs", "SplashPotions", "Snowballs"),
        listOf("Bows", "EPearls", "XP", "Eggs", "SplashPotions", "Snowballs", "LingeringPotions", "WindCharges", "Tridents")
    )

    private var lastActionTime = 0L
    private var sendingPaper = false
    private var bowChargeTimer = 0

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!inGame || event.cancel || sendingPaper) return
        val player = mc.player ?: return
        if (mode == "Paper") {
            onPaperPacket(event)
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastActionTime < (delay.value * 1000).toLong()) return

        val packet = event.packet

        val bowRelease = packet is ServerboundPlayerActionPacket
            && packet.action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
            && player.useItem.`is`(Items.BOW)
            && selection.isSelected("Bows")

        val interact = packet is ServerboundUseItemPacket
            && packet.hand == InteractionHand.MAIN_HAND
            && ((player.mainHandItem.`is`(Items.ENDER_PEARL) && selection.isSelected("EPearls"))
            || (player.mainHandItem.`is`(Items.EXPERIENCE_BOTTLE) && selection.isSelected("XP"))
            || (player.mainHandItem.`is`(Items.EGG) && selection.isSelected("Eggs"))
            || (player.mainHandItem.`is`(Items.SPLASH_POTION) && selection.isSelected("SplashPotions"))
            || (player.mainHandItem.`is`(Items.SNOWBALL) && selection.isSelected("Snowballs")))

        if (!bowRelease && !interact) return

        player.connection.send(ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING))

        val runs = getRuns()
        when (exploit) {
            "Fast" -> {
                for (i in 0 until runs) {
                    spoof(if (minimize.value) player.y else player.y - 1e-10, true)
                    spoof(player.y + 1e-10, false)
                }
            }
            "Strong" -> {
                for (i in 0 until runs) {
                    spoof(player.y + 1e-10, false)
                    spoof(if (minimize.value) player.y else player.y - 1e-10, true)
                }
            }
            "Phobos" -> {
                for (i in 0 until runs) {
                    spoof(player.y + 0.00000000000013, true)
                    spoof(player.y + 0.00000000000027, false)
                }
            }
        }

        lastActionTime = now
    }

    @Commando
    fun onTickEnd(event: PlayerTickEndEvent) {
        val player = mc.player
        if (mode != "Paper" || !bowMachinegun || player == null || !player.isUsingItem ||
            !player.useItem.`is`(Items.BOW) || !selection.isSelected("Bows")) {
            bowChargeTimer = 0
            return
        }
        if (++bowChargeTimer < chargeTicks.toInt()) return
        bowChargeTimer = 0
        player.connection.send(ServerboundPlayerActionPacket(
            ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN, 0
        ))
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = resetPaper()

    override fun onEnable() = resetPaper()

    override fun onDisable() = resetPaper()

    private fun resetPaper() {
        sendingPaper = false
        bowChargeTimer = 0
    }

    private fun onPaperPacket(event: PacketSendEvent) {
        val player = mc.player ?: return
        val level = mc.level ?: return
        val gameMode = mc.gameMode ?: return
        val packet = event.packet
        val release = packet is ServerboundPlayerActionPacket &&
            packet.action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM &&
            player.isUsingItem && isPaperAction(player.useItem)
        val interact = packet is ServerboundUseItemPacket && isPaperProjectile(player.getItemInHand(packet.hand))
        if (!release && !interact) return

        val mover = player.vehicle ?: player
        val target = level.entitiesForRendering().filter {
            it !== player && it !== mover && !it.isPassengerOfSameVehicle(player) &&
                it.isAlive && it.isAttackable && !it.isInvulnerable && paperTargets.isSelected(it) &&
                (attackFriends || it !is Player || !FriendRepository.isFriend(it)) &&
                player.distanceToSqr(it) <= maxDistance * maxDistance &&
                mover.distanceTo(it) <= maxDistance
        }.minByOrNull { player.distanceToSqr(it) } ?: return

        val home = mover.position()
        val top = Vec3(target.boundingBox.center.x, target.boundingBox.maxY, target.boundingBox.center.z)
        val aboveHome = home.add(0.0, teleportHeight, 0.0)
        val aboveTarget = top.add(0.0, teleportHeight, 0.0)
        val shot = top.add(0.0, targetOffset, 0.0)
        val offset = paperOffset(home, mover)
        if (listOf(aboveHome, aboveTarget, shot, home, offset).any { paperBlocked(it, mover) }) return
        val steps = maxOf(10, (aboveHome.distanceTo(aboveTarget) * 2.5).toInt())
        for (i in 1 until steps) {
            if (paperBlocked(aboveHome.lerp(aboveTarget, i.toDouble() / steps), mover)) return
        }

        event.cancel = true
        sendingPaper = true
        bowChargeTimer = 0
        try {
            repeat(prePackets.toInt()) {
                player.connection.send(if (mover === player)
                    ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision)
                else ServerboundMoveVehiclePacket.fromEntity(mover))
            }
            paperMove(mover, aboveHome)
            paperMove(mover, aboveTarget)
            paperMove(mover, shot)
            try {
                if (packet is ServerboundUseItemPacket) {
                    repeat(interactAmount.toInt()) {
                        gameMode.startPrediction(level) { sequence ->
                            ServerboundUseItemPacket(packet.hand, sequence, player.yRot, 90f)
                        }
                    }
                } else {
                    player.connection.send(packet)
                }
            } finally {
                paperMove(mover, aboveTarget)
                paperMove(mover, aboveHome)
                paperMove(mover, home)
                paperMove(mover, offset)
            }
        } finally {
            mover.setPos(offset)
            if (mover !== player) mover.positionRider(player)
            sendingPaper = false
        }
    }

    private fun isPaperAction(stack: ItemStack): Boolean =
        stack.`is`(Items.BOW) && selection.isSelected("Bows") ||
            stack.`is`(Items.TRIDENT) && selection.isSelected("Tridents")

    private fun isPaperProjectile(stack: ItemStack): Boolean = when (stack.item) {
        Items.ENDER_PEARL -> selection.isSelected("EPearls")
        Items.EXPERIENCE_BOTTLE -> selection.isSelected("XP")
        Items.EGG -> selection.isSelected("Eggs")
        Items.SPLASH_POTION -> selection.isSelected("SplashPotions")
        Items.SNOWBALL -> selection.isSelected("Snowballs")
        Items.LINGERING_POTION -> selection.isSelected("LingeringPotions")
        Items.WIND_CHARGE -> selection.isSelected("WindCharges")
        else -> false
    }

    private fun paperMove(mover: Entity, position: Vec3) {
        val player = mc.player ?: return
        mover.setPos(position)
        if (mover === player) {
            player.connection.send(ServerboundMovePlayerPacket.Pos(
                position.x, position.y, position.z, false, false
            ))
        } else {
            mover.positionRider(player)
            player.connection.send(ServerboundMoveVehiclePacket.fromEntity(mover))
        }
    }

    private fun paperBlocked(position: Vec3, mover: Entity): Boolean {
        val level = mc.level ?: return true
        val box = mover.boundingBox.move(position.subtract(mover.position()))
        if (box.minY < level.minY || box.maxY > level.maxY) return true
        for (block in BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
            BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (!level.hasChunk(block.x shr 4, block.z shr 4)) return true
            val state = level.getBlockState(block)
            if (state.`is`(Blocks.LAVA) || !state.getCollisionShape(level, block).isEmpty) return true
        }
        return level.getEntities(mover, box).any { it !== mc.player && it.canBeCollidedWith(mover) }
    }

    private fun paperOffset(home: Vec3, mover: Entity): Vec3 {
        val directions = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, -1 to 1, 1 to -1)
        for ((x, z) in directions.shuffled()) {
            val position = home.add(x * horizontalOffset, yOffset, z * horizontalOffset)
            if (!paperBlocked(position, mover)) return position
        }
        val vertical = home.add(0.0, yOffset, 0.0)
        return if (!paperBlocked(vertical, mover)) vertical else home
    }

    private fun spoof(y: Double, ground: Boolean) {
        val player = mc.player ?: return
        val collision = player.horizontalCollision
        if (rotation.value) {
            player.connection.send(ServerboundMovePlayerPacket.PosRot(player.x, y, player.z, player.yRot, player.xRot, ground, collision))
        } else {
            player.connection.send(ServerboundMovePlayerPacket.Pos(player.x, y, player.z, ground, collision))
        }
        player.connection.send(ServerboundClientTickEndPacket.INSTANCE)
    }

    private fun getRuns(): Int = when (mode) {
        "Normal" -> floor(factor.value).toInt().coerceIn(1, 20)
        "Factorised" -> (10 + factor.value.toInt() - 1).coerceIn(1, 20)
        else -> (30.0f * factor.value.toFloat()).toInt().coerceIn(1, 20)
    }

}
