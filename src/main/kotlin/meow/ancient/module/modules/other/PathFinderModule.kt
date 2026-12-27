package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.module.Module

object PathFinderModule : Module("PathFinder", OTHER) {
    val turnSpeed by number("Turn Speed", 30.0, 5.0, 90.0, 1.0, 0)
    val sprint by boolean("Sprint", true)
    val humanized by boolean("Humanized", true)
    val parkour by boolean("Parkour", true)
    val renderPath by boolean("Render Path", true)
    val allowBreak by boolean("Break Blocks", true)
    val allowPlace by boolean("Place Blocks", true)
    val maxDrop by number("Max Drop", 3.0, 1.0, 3.0, 1.0, 0, unit = "b")
    val mineRadius by number("Mine Radius", 24.0, 4.0, 64.0, 1.0, 0, unit = "b")
    val cruiseHeight by number("Elytra Height", 140.0, 32.0, 310.0, 1.0, 0, unit = "b")
    val rocketDelay by number("Rocket Delay", 40.0, 15.0, 120.0, 1.0, 0, unit = "t")

    init {
        super.setEnabled(true, false)
    }

    override fun isEnabled() = true
    override fun setEnabled(value: Boolean) = Unit
    override fun toggle() = Unit
}
