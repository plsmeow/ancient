package meow.ancient.client.navigation

import meow.ancient.client.command.ClientCommandRouter
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.event.events.NavigationActionEvent
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.process.IBaritoneProcess
import meow.ancient.client.navigation.baritone.command.ExampleBaritoneControl
import meow.ancient.client.navigation.baritone.command.argument.ArgConsumer
import meow.ancient.client.navigation.baritone.command.argument.CommandArguments
import meow.ancient.client.navigation.baritone.command.manager.CommandManager
import meow.ancient.module.modules.render.HideModule
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import java.util.concurrent.CompletableFuture
object AncientBaritone {
    @get:JvmStatic val api: IBaritone
        get() = BaritoneAPI.getProvider().getPrimaryBaritone()

    @get:JvmStatic val settings: Settings
        get() = BaritoneAPI.getSettings()

    enum class State { DISCONNECTED, IDLE, RUNNING, PAUSED }

    data class Status(val state: State, val goal: Goal?, val process: IBaritoneProcess?, val blockingReason: String?)

    @get:JvmStatic val status: Status
        get() = onClientThread {
            val mc = Minecraft.getInstance()
            val process = api.getPathingControlManager().mostRecentInControl().orElse(null)
            val goal = api.getPathingBehavior().getGoal()
            val state = when {
                mc.player == null || mc.level == null -> State.DISCONNECTED
                BaritoneIntegration.isPaused() -> State.PAUSED
                process?.isActive() == true || api.getPathingBehavior().isPathing() -> State.RUNNING
                else -> State.IDLE
            }
            Status(state, goal, process, BaritoneIntegration.blockingReason())
        }

    @get:JvmStatic val path: IPath?
        get() = onClientThread { api.getPathingBehavior().getPath().orElse(null) }

    @JvmStatic fun forPlayer(player: LocalPlayer?): IBaritone? =
        if (player == null) null else BaritoneAPI.getProvider().getBaritoneForPlayer(player)

    @JvmStatic fun command(command: String?): Boolean = mutate("command") {
        if (command.isNullOrBlank()) return@mutate "Unknown Baritone command"
        if (HideModule.isActive) return@mutate "Baritone is hidden"
        val expanded = CommandManager.expand(command)
        val registered = api.getCommandManager().getCommand(expanded.first())
        if (registered != null && ExampleBaritoneControl.startsNavigation(registered.getNames()[0], expanded.second().firstOrNull()?.getValue())) {
            BaritoneIntegration.blockingReason()?.let { return@mutate it }
        }
        if (ClientCommandRouter.executeBaritone(command)) null else "Unknown Baritone command"
    }

    @JvmStatic fun goto(goal: Goal?): Boolean = mutate("goto") {
        if (goal == null) return@mutate "Invalid goal"
        navigationReason()?.let { return@mutate it }
        val baritone = api as Baritone
        if (baritone.getPathingControlManager().hasActiveProcessOtherThan(baritone.getCustomGoalProcess())) {
            return@mutate "Another Baritone process is active; use cancel first"
        }
        baritone.getCustomGoalProcess().setGoalAndPath(goal)
        null
    }

    @JvmStatic @JvmOverloads fun fly(goal: Goal?, speed: Double = settings.flySpeed.value): Boolean = mutate("fly") {
        if (goal == null) return@mutate "Invalid goal"
        navigationReason()?.let { return@mutate it }
        (api as Baritone).getFlyProcess().start(goal, speed)
    }

    @JvmStatic fun elytra(goal: Goal?): Boolean = mutate("elytra") {
        if (goal == null) return@mutate "Invalid goal"
        navigationReason()?.let { return@mutate it }
        if (goal !is GoalXZ && goal !is GoalBlock) return@mutate "Elytra requires GoalXZ or GoalBlock"
        if ((api as Baritone).getPathingControlManager().hasActiveProcessOtherThan(null)) {
            return@mutate "Another Baritone process is active; use cancel first"
        }
        try {
            api.getElytraProcess().pathTo(goal)
            null
        } catch (exception: IllegalArgumentException) {
            exception.message ?: "Invalid Elytra goal"
        }
    }
    @JvmStatic fun pause(): Boolean = executeControl("pause")
    @JvmStatic fun resume(): Boolean = executeControl("resume")
    @JvmStatic fun stop(): Boolean = executeControl("cancel")

    private fun executeControl(name: String): Boolean = mutate(name) {
        val mc = Minecraft.getInstance()
        if (mc.player == null || mc.level == null) return@mutate "Join a world first"
        val command = api.getCommandManager().getCommand(name)!!
        try {
            command.execute(name, ArgConsumer(api.getCommandManager(), CommandArguments.from("", false)))
            null
        } catch (exception: meow.ancient.client.navigation.baritone.api.command.exception.CommandException) {
            exception.message ?: "Command rejected"
        }
    }

    private fun navigationReason(): String? {
        BaritoneIntegration.blockingReason()?.let { return it }
        val player = Minecraft.getInstance().player!!
        return if (!player.isAlive || player.isPassenger) "Player cannot navigate in the current state" else null
    }

    private fun mutate(action: String, operation: () -> String?): Boolean = onClientThread {
        val reason = BaritoneIntegration.withOwner(operation)
        val accepted = reason == null
        api.getGameEventHandler().onNavigationAction(NavigationActionEvent(action, accepted, reason))
        accepted
    }

    private fun <T> onClientThread(operation: () -> T): T {
        val mc = Minecraft.getInstance()
        if (mc.isSameThread) return operation()
        val result = CompletableFuture<T>()
        mc.execute {
            try {
                result.complete(operation())
            } catch (exception: Throwable) {
                result.completeExceptionally(exception)
            }
        }
        return result.join()
    }
}
