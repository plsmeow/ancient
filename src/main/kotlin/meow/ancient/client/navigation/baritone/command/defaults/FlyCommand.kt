package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForBlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeCoordinate
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeGoal
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

internal class FlyCommand(baritone: IBaritone) : Command(baritone, "fly") {
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMin(1)
        val mc = ctx.minecraft()
        if (mc.player == null || mc.level == null) throw CommandInvalidStateException("No player or world loaded")
        val process = (baritone as Baritone).getFlyProcess()
        if (args.peekDatatypeOrNull(RelativeCoordinate.INSTANCE) != null) {
            args.requireMax(3)
            val goal = args.getDatatypePost(RelativeGoal.INSTANCE, ctx.playerFeet())
            process.start(goal)?.let { throw CommandInvalidStateException(it) }
            logDirect("Flying to: $goal")
        } else {
            args.requireExactly(1)
            val block = args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE)
            process.start(block)?.let { throw CommandInvalidStateException(it) }
            logDirect("Flying to: $block")
        }
    }

    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        val mc = ctx.minecraft()
        if (mc.player == null || mc.level == null) return Stream.empty()
        return completeFlyArguments(args, ctx.playerFeet())
    }

    override fun getShortDesc() = "Fly to a coordinate or block"

    override fun getLongDesc() = listOf(
        "Fly along a collision-aware route without enabling flight. The server can reject this movement.",
        "Use ~ for relative coordinates. Set flyspeed to control speed in blocks per tick.",
        "Usage:",
        "> fly <block>",
        "> fly <y>",
        "> fly <x> <z>",
        "> fly <x> <y> <z>"
    )
}

internal fun completeFlyArguments(args: IArgConsumer, origin: BetterBlockPos): Stream<String> {
    if (!args.hasAny() || !args.hasAtMost(3)) return Stream.empty()
    if (args.hasAtMostOne()) {
        val coordinates = args.copy().tabCompleteDatatype(RelativeGoal.INSTANCE)
        val blocks = args.tabCompleteDatatype(ForBlockOptionalMeta.INSTANCE)
        return Stream.concat(coordinates, blocks).onClose {
            coordinates.close()
            blocks.close()
        }
    }
    val count = args.getArgs().size
    for (index in 0 until count - 1) {
        val coordinateOrigin = if (index == 0) origin.x else origin.y
        if (args.getDatatypePostOrNull(RelativeCoordinate.INSTANCE, coordinateOrigin.toDouble()) == null) {
            return Stream.empty()
        }
    }
    return args.tabCompleteDatatype(RelativeCoordinate.INSTANCE)
}
