package meow.ancient.client.gui.hud

/** Reversing a transition keeps its current phase, including during a staggered entrance. */
internal class HudMotion {
    private var phase = 0f
    private var showing = false

    val alpha: Float get() {
        val t = (phase * 1.25f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    // Same back easing as the ClickGUI panels, with a shorter travel distance.
    val away: Float get() {
        val t = 1f - phase.coerceIn(0f, 1f)
        return t * t * (1.45f * t - 0.45f)
    }

    fun update(visible: Boolean, dt: Float, duration: Float, delay: Float = 0f) {
        if (visible && !showing && phase == 0f) phase = -delay / duration
        showing = visible
        phase = if (visible) (phase + dt / duration).coerceAtMost(1f)
                else (phase - dt / duration).coerceAtLeast(0f)
    }

    fun reset() {
        phase = 0f
        showing = false
    }

}

internal val HudAlignment.pivot: Float get() = when (this) {
    HudAlignment.RIGHT -> 1f
    HudAlignment.CENTER -> 0.5f
    else -> 0f
}
