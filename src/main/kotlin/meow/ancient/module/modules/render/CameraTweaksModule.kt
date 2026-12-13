package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.module.Module

object CameraTweaksModule : Module(
    name = "CameraTweaks",
    category = RENDER
) {
    val cameraClip by boolean("Camera Clip", true)
    val distance by number("Distance", 4.0, 1.0, 20.0, 0.5, 1)
}
