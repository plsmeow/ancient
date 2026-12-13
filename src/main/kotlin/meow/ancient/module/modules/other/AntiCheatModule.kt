package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule.SprintResetMode

object AntiCheatModule : Module(
    name = "AntiCheat",
    category = OTHER
) {
    val multiAction by multiMode(
        name = "MultiAction",
        value = setOf("Use", "Gui"),
        modes = listOf("Use", "Gui")
    )

    val sprintReset by mode(
        name = "Sprint Reset",
        value = "Packet",
        modes = SprintResetMode.names
    )

    val swapBypass by mode(
        name = "Swap Bypass",
        value = "Grim",
        modes = listOf("Off", "Grim", "GrimFast")
    )

    val silentSwap by mode(
        name = "Silent Swap",
        value = "Simple",
        modes = listOf("Simple", "New")
    )

    val healthSource by mode(
        name = "Health Source",
        value = "Entity",
        modes = listOf("Entity", "Scoreboard")
    )

    init {
        super.setEnabled(true)
    }

    override fun isEnabled(): Boolean = true

    override fun setEnabled(value: Boolean) {
        super.setEnabled(true)
    }

    override fun toggle() {
        super.setEnabled(true)
    }
}
