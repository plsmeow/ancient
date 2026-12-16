package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.module.Module

object FullBrightModule : Module(
    name = "FullBright",
    category = RENDER
) {
    const val GAMMA = 16f
}
