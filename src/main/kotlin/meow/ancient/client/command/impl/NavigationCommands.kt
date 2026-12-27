package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.util.pathfinder.elytra.ElytraFlight
import meow.ancient.client.util.pathfinder.ground.WalkingMode
import meow.ancient.client.util.pathfinder.mine.MiningMode
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier

internal fun coordinate(token: String, origin: Double): Double? {
    val value = when {
        token == "~" -> origin
        token.startsWith('~') -> origin + (token.substring(1).toDoubleOrNull() ?: return null)
        else -> token.toDoubleOrNull() ?: return null
    }
    return value.takeIf { it.isFinite() }
}

object StopCommand : Command("stop", "Stops pathfinding or coordinate flight", "stop") {
    override fun execute(args: Array<String>) {
        if (args.isNotEmpty()) return sendUsage()
        NavigationManager.stop()
        FlyCommand.stop()
        ChatUtil.info("Navigation stopped.")
    }
}

private fun Array<String>.stopRequested(): Boolean {
    if (!singleOrNull().equals("stop", true)) return false
    StopCommand.execute(emptyArray())
    return true
}

object GotoCommand : Command("goto", "Walks to a block or XZ column", "goto <x> [y] <z> | goto stop") {
    override fun execute(args: Array<String>) {
        if (args.stopRequested()) return
        if (args.size !in 2..3) return sendUsage()
        val player = mc.player ?: return
        val level = mc.level ?: return
        val x = coordinate(args[0], player.x) ?: return sendUsage()
        val z = coordinate(args.last(), player.z) ?: return sendUsage()
        val horizontal = args.size == 2
        val y = if (horizontal) player.y else coordinate(args[1], player.y) ?: return sendUsage()
        if (!level.worldBorder.isWithinBounds(x, z) || y < level.minY || y >= level.maxY) {
            return ChatUtil.error("Destination is outside world bounds.")
        }
        val goal = BlockPos.containing(x, y, z)
        NavigationManager.start(player, level) { WalkingMode(player, level, it, goal, horizontal) }
    }
}

object MineCommand : Command("mine", "Mines matching blocks nearby", "mine <block_id> | mine stop") {
    override fun execute(args: Array<String>) {
        if (args.stopRequested()) return
        val token = args.singleOrNull() ?: return sendUsage()
        val player = mc.player ?: return
        val level = mc.level ?: return
        val id = Identifier.tryParse(token.lowercase()) ?: return ChatUtil.error("Invalid block ID.")
        val block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null)
        if (block == null || block.defaultBlockState().isAir || !block.defaultBlockState().fluidState.isEmpty) {
            return ChatUtil.error("Unknown or unmineable block: $id")
        }
        NavigationManager.start(player, level) { MiningMode(player, level, it, block) }
    }
}

object ElytraCommand : Command("elytra", "Glides to XZ with fireworks", "elytra <x> <z> | elytra stop") {
    override fun execute(args: Array<String>) {
        if (args.stopRequested()) return
        if (args.size != 2) return sendUsage()
        val player = mc.player ?: return
        val level = mc.level ?: return
        val x = coordinate(args[0], player.x) ?: return sendUsage()
        val z = coordinate(args[1], player.z) ?: return sendUsage()
        if (!level.worldBorder.isWithinBounds(x, z)) return ChatUtil.error("Destination is outside world bounds.")
        NavigationManager.start(player, level) { ElytraFlight(player, level, it, x, z) }
    }
}
