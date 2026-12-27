package meow.ancient.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.util.bind.SettingBindingManager
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.ScissorUtil
import meow.ancient.module.modules.render.ClickGuiModule
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.client.gui.material.AnimFloat
import meow.ancient.module.Module
import meow.ancient.module.modules.other.AntiCheatModule
import meow.ancient.module.modules.other.PathFinderModule
import meow.ancient.module.setting.KeybindSetting
import net.minecraft.client.input.CharacterEvent
import org.joml.Matrix4f

internal class ModuleComponent(val module: Module) {
    private val locked = module === AntiCheatModule || module === PathFinderModule
    private val settings = module.settings.map(SettingComponentFactory::create)
    private val enabled = AnimFloat(if (module.isEnabled()) 1f else 0f)
    var top = 0f
    var height = 0f
        private set
    private var arrowX = 0f
    val header = 16f
    private var captured: SettingComponent? = null
    var binding = false
        private set
    val listening get() = visible.firstOrNull { it is KeybindComponent && it.isListening } as? KeybindComponent
    private val keyName get() = if (binding) "…" else KeybindSetting.formatKey(module.key)
    private val visible = ArrayList<SettingComponent>()
    private var expansion = if (module.isExpanded) 1f else 0f
    private val progress get() = expansion * expansion * (3f - 2f * expansion)
    val opening get() = module.isExpanded && expansion < 1f

    fun measure(width: Float, dt: Float) {
        val target = if (module.isExpanded) 1f else 0f
        expansion = if (ClickGuiModule.animations) {
            (expansion + (if (module.isExpanded) dt else -dt) / 0.19f).coerceIn(0f, 1f)
        } else target
        visible.clear()
        height = header
        if (expansion == 0f) return
        var fullHeight = 5f
        for (c in settings) {
            if (c.setting.isVisible()) {
                visible.add(c)
                if (c is ColorComponent) c.animate(dt)
                fullHeight += c.rowHeight(width - 5f) + 1f
            } else if (c.height > 0f) {
                release(c)
                c.height = 0f
            }
        }
        if (visible.isNotEmpty()) height += fullHeight * progress
    }

    fun render(matrix: Matrix4f, x: Float, y: Float, w: Float, clipTop: Float, clipEnd: Float,
               mx: Int, my: Int, dt: Float) {
        top = y
        val hot = my >= 0 && my >= y && my < y + header
        val active = module.isEnabled()
        val activeTint = enabled.update(if (active) 1f else 0f, dt)
        val expanded = visible.isNotEmpty()
        if (hot || expanded || activeTint > 0.01f) {
            val tint = if (hot) colors.stateHover else colors.primary.alpha((activeTint * 21f + if (expanded) 10f * progress else 0f).toInt())
            RenderUtils.roundedRect(matrix, x, y, w, header - 1f, tint, 2.5f, rect)
        }
        arrowX = x + w - 14f
        var right = x + w - 4f
        if (settings.isNotEmpty()) {
            matrix.arrow(x + w - 7f, y + 7.5f, module.isExpanded,
                if (hot || expanded) colors.primary else colors.outline.alpha(155), progress)
            right = arrowX
        }
        if (!locked && (binding || module.key != InputConstants.UNKNOWN.value)) {
            val key = keyName
            val keyWidth = minOf(w * 0.34f, Fonts.google_sans_medium.width(key, 6.1f))
            right -= keyWidth + 3f
            matrix.label(key, right, y + 7.5f, colors.tertiary, 6.1f, keyWidth + 0.1f)
        }
        matrix.label(module.name, x + 5f, y + 7.5f,
            if (active) colors.primary else colors.onSurface, 7.3f, right - x - 7f)

        if (!expanded || height <= header || y + header >= clipEnd) return
        val end = minOf(clipEnd, y + height)
        val pointerY = if (module.isExpanded && my < end) my else -1
        ScissorUtil.withScissor(x, y + header, w, height - header) {
            renderSettings(matrix, x, y, w, clipTop, end, mx, pointerY, dt)
        }
    }

    private fun renderSettings(matrix: Matrix4f, x: Float, y: Float, w: Float, clipTop: Float, clipEnd: Float,
                               mx: Int, my: Int, dt: Float) {
        var row = y + header + 1f
        for (c in visible) {
            val rowH = c.rowHeight(w - 5f)
            c.y = row
            c.height = rowH
            if (row + rowH > clipTop && row < clipEnd) {
                val hovered = my >= 0 && my >= row && my < row + rowH
                if (hovered) {
                    RenderUtils.roundedRect(matrix, x, row, w, rowH, colors.stateHover, 2f, rect)
                }
                if (c.setting.binding != null) {
                    RenderUtils.roundedRect(matrix, x, row + rowH * 0.5f - 2f, 3f, 4f, colors.tertiary, 1f, rect)
                }
                c.render(matrix, x + 3f, row, w - 5f, if (hovered) mx else -1, if (hovered) my else -1, dt)
            }
            row += rowH + 1f
        }
        matrix.divider(x + 5f, row + 1f, w - 9f)
    }

    private fun beginBind() {
        if (locked) return
        val next = !binding
        releaseInput()
        binding = next
    }

    private fun assign(key: Int) {
        module.key = key
        binding = false
        ConfigManager.saveCurrentConfig()
    }

    fun mouseBind(button: Int): Boolean {
        if (button <= InputConstants.MOUSE_BUTTON_MIDDLE) return false
        if (binding) assign(KeybindSetting.fromMouseButton(button))
        else return listening?.mouseClicked(0.0, 0.0, button) == true
        return true
    }

    fun click(mx: Double, my: Double, button: Int, modifiers: Int) {
        if (my < top + header) {
            if (button == 2) {
                beginBind()
                return
            }
            releaseInput()
            if (settings.isNotEmpty() && (button == 1 || button == 0 && mx >= arrowX)) {
                module.isExpanded = !module.isExpanded
            } else if (button == 0 && !locked) {
                module.toggle()
            }
            ConfigManager.saveCurrentConfig()
            return
        }
        if (!module.isExpanded) return
        binding = false
        val c = visible.firstOrNull { it.setting.isVisible() && my >= it.y && my < it.y + it.height }
        for (other in visible) if (other !== c) release(other)
        if (c == null) return
        if (SettingBindingManager.supports(c.setting) && (button == 1 || button == 2 ||
                button == 0 && c.setting.binding != null && mx < c.x)) {
            ClickGuiScreen.openSettingBinding(SettingBindingWindow(c.setting, mx.toFloat(), my.toFloat()))
        } else if (c.mouseClicked(mx, my, button, modifiers)) {
            captured = c
        }
    }

    fun drag(mx: Double, my: Double, button: Int, dx: Double, dy: Double) {
        captured?.mouseDragged(mx, my, button, dx, dy)
    }

    fun mouseUp(mx: Double, my: Double, button: Int) {
        captured?.mouseReleased(mx, my, button)
        captured = null
    }

    fun key(code: Int, scan: Int, modifiers: Int): Boolean {
        if (binding) {
            assign(when (code) {
                InputConstants.KEY_ESCAPE, InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> InputConstants.UNKNOWN.value
                else -> code
            })
            return true
        }
        return visible.any { it.setting.isVisible() && it.keyPressed(code, scan, modifiers) }
    }

    fun charTyped(event: CharacterEvent) = visible.any { it.setting.isVisible() && it.charTyped(event) }

    private fun release(c: SettingComponent, apply: Boolean = true) {
        c.mouseReleased(-1.0, -1.0, 0)
        if (captured === c) captured = null
        when (c) {
            is NumberComponent -> c.stopEditing(apply)
            is KeybindComponent -> c.stopListening()
            is TextComponent -> c.blur()
            is HitboxPointsComponent -> c.releaseInput()
        }
    }

    fun releaseInput(apply: Boolean = true) {
        binding = false
        for (c in visible) release(c, apply)
    }
}
