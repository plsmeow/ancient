package meow.ancient.client.util.pathfinder.ground

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.pathfinder.NavigationMode
import meow.ancient.client.util.pathfinder.action.BlockActions
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos

internal class WalkingMode(
    player: LocalPlayer,
    level: ClientLevel,
    controls: NavigationControls,
    goal: BlockPos,
    horizontalOnly: Boolean
) : NavigationMode {
    private val actions = BlockActions(player, level, controls)
    private val navigator = GroundNavigator(player, level, controls, actions, goal, horizontalOnly, mining = false)

    override fun tick(): String? = when (navigator.tick()) {
        GroundNavigator.Status.MOVING -> null
        GroundNavigator.Status.ARRIVED -> "Destination reached."
        GroundNavigator.Status.FAILED -> "No walkable route found. Check tools, building blocks and PathFinder settings."
    }

    override fun render() = navigator.render()

    override fun stop() = actions.reset()
}
