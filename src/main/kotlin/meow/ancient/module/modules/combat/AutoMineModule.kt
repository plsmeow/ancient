package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.combat.SurroundGeometry
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.target.TargetRepository
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.player.PacketMineModule
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.BlockHitResult
import sweetie.evaware.flora.api.Commando

object AutoMineModule : Module("AutoMine", COMBAT) {
    private val range by number("Range", 4.5, 1.0, 6.0, 0.1, 1)
    private val targetRange by number("Target Range", 6.0, 1.0, 12.0, 0.5, 1)
    private val feet by boolean("Feet", true)
    private val surround by boolean("Surround", true)
    private var targetId = -1
    private var world: Any? = null
    private fun reset() { PacketMineModule.releaseAutomaticTargets(this); targetId = -1; world = null }
    override fun onDisable() = reset()
    @Commando fun onDisconnect(event: ClientDisconnectEvent) = reset()

    @Commando(priority = 122) fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player ?: return reset()
        val level = mc.level ?: return reset()
        if (world !== level) { reset(); world = level }
        if (!PacketMineModule.interceptsMining()) { reset(); return }
        if (PacketMineModule.hasManualTarget() || mc.options.keyAttack.isDown) {
            PacketMineModule.releaseAutomaticTargets(this)
            targetId = -1
            return
        }
        if (!AnticheatManager.canUseContext(player) || !player.containerMenu.carried.isEmpty) return

        val maxDistance = targetRange * targetRange
        fun eligible(enemy: Player) = enemy !== player && enemy.isAlive && !enemy.isRemoved &&
            !enemy.isSpectator && !enemy.isCreative && player.distanceToSqr(enemy) <= maxDistance &&
            !FriendRepository.isFriend(enemy)

        PacketMineModule.automaticTarget(this)?.let { pos ->
            val enemy = level.getEntity(targetId) as? Player
            if (enemy != null && eligible(enemy) &&
                (surround && pos in SurroundGeometry.ring(enemy.boundingBox) ||
                    feet && pos in SurroundGeometry.feet(enemy.boundingBox)) &&
                PacketMineModule.automaticHit(pos, range) != null) return
            PacketMineModule.releaseAutomaticTargets(this)
        }
        targetId = -1

        val eye = player.eyePosition
        fun nearestHit(positions: Set<BlockPos>): BlockHitResult? = positions.asSequence()
            .mapNotNull { PacketMineModule.automaticHit(it, range) }
            .minByOrNull { eye.distanceToSqr(it.location) }
        val enemies = level.entitiesForRendering().asSequence().filterIsInstance<Player>().filter(::eligible)
            .sortedWith(compareByDescending<Player> { TargetRepository.isTarget(it) }.thenBy { player.distanceToSqr(it) })
        for (enemy in enemies) {
            val box = enemy.boundingBox
            val hit = (if (surround) nearestHit(SurroundGeometry.ring(box)) else null)
                ?: (if (feet) nearestHit(SurroundGeometry.feet(box)) else null) ?: continue
            if (PacketMineModule.selectAutomaticBlock(this, hit)) targetId = enemy.id
            return
        }
    }
}
