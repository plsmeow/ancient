package meow.ancient.client.navigation.baritone.selection

import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.event.events.RenderEvent
import meow.ancient.client.navigation.baritone.api.event.listener.AbstractGameEventListener
import meow.ancient.client.navigation.baritone.api.selection.ISelection
import meow.ancient.client.navigation.baritone.utils.IRenderer
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.world.phys.AABB

open class SelectionRenderer internal constructor(baritone: Baritone, private val manager: SelectionManager) : AbstractGameEventListener {
    init {
        baritone.getGameEventHandler().registerEventListener(this)
    }

    override fun onRenderPass(event: RenderEvent) {
        if (IRenderer.settings.renderSelection.value) renderSelections(manager.getSelections())
    }

    companion object {
        @JvmField
        val SELECTION_BOX_EXPANSION = .005

        private fun renderSelections(selections: Array<ISelection>) {
            if (selections.isEmpty()) return
            val settings = IRenderer.settings
            val theme = M3Theme.current
            val opacity = settings.selectionOpacity.value
            val ignoreDepth = settings.renderSelectionIgnoreDepth.value
            val lineWidth = settings.selectionLineWidth.value
            val fillAlpha = (opacity.coerceIn(0f, 1f) * 90f).toInt()
            val strokeAlpha = (opacity.coerceIn(0f, 1f) * 255f).toInt().coerceAtLeast(160)
            val selectionColor = IRenderer.themedColor(settings.colorSelection, theme.primary)
            val outline = IRenderer.blockStyle(selectionColor, lineWidth, strokeAlpha, fillAlpha)
            for (selection in selections) IRenderer.box(selection.aabb().inflate(SELECTION_BOX_EXPANSION), outline, ignoreDepth)
            if (settings.renderSelectionCorners.value) {
                val first = IRenderer.blockStyle(IRenderer.themedColor(settings.colorSelectionPos1, theme.secondary), lineWidth, strokeAlpha, fillAlpha)
                val second = IRenderer.blockStyle(IRenderer.themedColor(settings.colorSelectionPos2, theme.tertiary), lineWidth, strokeAlpha, fillAlpha)
                for (selection in selections) IRenderer.box(AABB(selection.pos1()), first, ignoreDepth)
                for (selection in selections) IRenderer.box(AABB(selection.pos2()), second, ignoreDepth)
            }
        }
    }
}
