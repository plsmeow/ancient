package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.module.Module

object WaypointsModule : Module("Waypoints", RENDER) {
    internal val size by number("Size", 1.0, 0.5, 2.5, 0.05, 2)

    init {
        setEnabled(true, notify = false)
    }
}
