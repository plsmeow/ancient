package meow.ancient.client.gui.material

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.input.InputQuirks
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.components.*
import meow.ancient.client.interfaces.IRenderable
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.engine.controls.MatrixControl
import meow.ancient.module.modules.render.ClickGuiModule
import meow.ancient.module.setting.KeybindSetting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

object ClickGuiScreen : Screen(Component.literal("Ancient ClickGUI")), IRenderable {
    private val browser by lazy { ModuleBrowser() }
    private val overlayOpen get() = editorWindows.isNotEmpty() || activeSettingBinding != null ||
        activePicker != null || activeColorPicker != null || Dropdown.active != null

    @JvmField
    var parentScreen: Screen? = null
    var activeColorPicker: ColorPickerWindow? = null
        set(value) {
            field?.close()
            if (value != null) {
                closePicker()
                if (activeSettingBinding?.owns(value.setting) == false) closeSettingBinding()
                clearAllListening()
                browser.release()
            }
            field = value
        }
    private var activePicker: PickerWindow? = null
    private var activeSettingBinding: SettingBindingWindow? = null
    private val editorWindows = ArrayDeque<EditorWindow>()

    fun openEditor(window: EditorWindow) {
        editorWindows.lastOrNull()?.releaseInput()
        activeColorPicker = null
        closePicker()
        closeSettingBinding()
        clearAllListening()
        browser.release()
        editorWindows.addLast(window)
    }

    private fun pruneEditors() {
        while (editorWindows.lastOrNull()?.closed == true) editorWindows.removeLast()
    }

    private fun closeEditors() {
        while (editorWindows.isNotEmpty()) editorWindows.removeLast().close()
    }

    fun openSettingBinding(window: SettingBindingWindow) {
        activeColorPicker = null
        closePicker()
        closeSettingBinding()
        clearAllListening(applyNumberEdits = false)
        browser.release()
        activeSettingBinding = window
    }

    private fun closeSettingBinding() {
        val window = activeSettingBinding ?: return
        activeColorPicker = null
        closePicker()
        window.close()
        activeSettingBinding = null
        clearFocus()
        CustomTextField.clearFocus()
    }

    fun openPicker(picker: PickerWindow) {
        if (activeSettingBinding?.owns(picker.setting) == false) closeSettingBinding()
        activeColorPicker = null
        closePicker()
        clearAllListening()
        browser.release()
        activePicker = picker
        picker.focusSearch()
    }

    private fun closePicker() {
        activePicker?.close()
        activePicker = null
        clearFocus()
        CustomTextField.clearFocus()
    }

    private var lastFrameTime = System.currentTimeMillis()

    override fun init() {
        super.init()
        Dropdown.close()
        closePicker()
        closeSettingBinding()
        activeColorPicker = null
        clearAllListening()
        browser.release()
        lastFrameTime = System.currentTimeMillis()
        parentScreen?.init(width, height)
        ClickGuiAnimation.open()
    }

    override fun render(mouseX: Int, mouseY: Int) {
        if (RenderUtils.currentGraphics == null) return
        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameTime) / 1000f).coerceIn(0.0001f, 0.1f)
        lastFrameTime = now

        val matrix = MatrixControl.matrix4fStack
        val closing = ClickGuiAnimation.isClosing
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()

        if (parentScreen != null || (ClickGuiModule.blur && mc.options.getMenuBackgroundBlurriness() == 0)) {
            val alpha = when {
                closing -> (110 * (1f - ClickGuiAnimation.frame())).toInt()
                parentScreen != null -> 110
                else -> 80
            }
            RenderUtils.rect(matrix, 0f, 0f, screenW, screenH, Color4b(0, 0, 0, alpha).fade(backgroundOpacity), ClientRenderPipeline.LOW)
        }

        pruneEditors()
        RenderUtils.currentGraphics?.nextStratum()
        val blocked = closing || overlayOpen
        browser.render(matrix, if (blocked) -1 else mouseX, if (blocked) -1 else mouseY, dt)
        if (closing) return
        editorWindows.lastOrNull()?.let {
            RenderUtils.currentGraphics?.nextStratum()
            it.render(matrix, mouseX, mouseY, dt)
        }
        activeSettingBinding?.render(matrix, mouseX, mouseY, dt,
            activeColorPicker == null && activePicker == null && Dropdown.active == null)
        activeColorPicker?.let {
            RenderUtils.currentGraphics?.nextStratum()
            it.render(matrix, mouseX, mouseY, dt)
        }
        activePicker?.render(matrix, mouseX, mouseY, dt)
        Dropdown.active?.render(matrix, mouseX, mouseY, dt)
    }

    override fun extractRenderState(guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val previousGraphics = RenderUtils.currentGraphics
        RenderUtils.currentGraphics = guiGraphics
        try {
            render(mouseX, mouseY)
        } finally {
            RenderUtils.currentGraphics = previousGraphics
        }
    }

    override fun extractBackground(guiGraphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val parent = parentScreen
        if (parent != null) {
            parent.extractRenderStateWithTooltipAndSubtitles(guiGraphics, -1, -1, partialTick)
            guiGraphics.nextStratum()
        } else if (mc.level == null) {
            extractPanorama(guiGraphics, partialTick)
        }
        extractBlurredBackground(guiGraphics)
    }

    private fun normalizeButton(button: Int): Int = when (button) {
        InputConstants.MOUSE_BUTTON_LEFT -> 0
        InputConstants.MOUSE_BUTTON_RIGHT -> 1
        InputConstants.MOUSE_BUTTON_MIDDLE -> 2
        else -> button
    }

    fun clearAllListening(applyNumberEdits: Boolean = true) {
        activeSettingBinding?.releaseEditorInput(applyNumberEdits)
        browser.selected?.releaseInput(apply = applyNumberEdits)
        CustomTextField.clearFocus()
    }

    override fun mouseClicked(event: MouseButtonEvent, bl: Boolean): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        ClickGuiAnimation.finishOpen()
        val mouseX = event.x()
        val mouseY = event.y()
        val button = normalizeButton(event.button())
        Dropdown.active?.let {
            it.click(mouseX, mouseY, button)
            activeSettingBinding?.commit()
            return true
        }
        activePicker?.let {
            it.mouseClicked(event, button)
            activeSettingBinding?.commit()
            if (it.closed) closePicker()
            return true
        }

        val picker = activeColorPicker
        if (picker != null) {
            if (!picker.mouseClicked(mouseX, mouseY, button)) {
                activeColorPicker = null
            }
            activeSettingBinding?.commit()
            return true
        }
        activeSettingBinding?.let {
            it.mouseClicked(event, button)
            if (it.closed) closeSettingBinding()
            return true
        }
        editorWindows.lastOrNull()?.let {
            it.mouseClicked(event, button)
            pruneEditors()
            return true
        }
        if (browser.selected?.mouseBind(button) == true) return true
        if (button > InputConstants.MOUSE_BUTTON_MIDDLE && KeybindSetting.isMouseButton(ClickGuiModule.key) &&
            button == KeybindSetting.toMouseButton(ClickGuiModule.key)) {
            onClose()
            return true
        }
        browser.click(event, button)
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        val button = normalizeButton(event.button())
        Dropdown.active?.release()
        activePicker?.let {
            it.mouseReleased(event)
            activeSettingBinding?.commit()
            return true
        }
        activeColorPicker?.let {
            it.mouseReleased(button)
            activeSettingBinding?.commit()
            return true
        }
        activeSettingBinding?.let {
            it.mouseReleased(event, button)
            return true
        }
        editorWindows.lastOrNull()?.let {
            it.mouseReleased(event, button)
            pruneEditors()
            return true
        }
        browser.release()
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, deltaX: Double, deltaY: Double): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        val mouseX = event.x()
        val mouseY = event.y()
        val button = normalizeButton(event.button())
        Dropdown.active?.let { it.drag(mouseY); return true }
        activePicker?.let {
            it.mouseDragged(event, button)
            return true
        }
        activeColorPicker?.let {
            it.mouseDragged(mouseX, mouseY, button)
            return true
        }
        activeSettingBinding?.let {
            it.mouseDragged(event, button, deltaX, deltaY)
            return true
        }
        editorWindows.lastOrNull()?.let {
            it.mouseDragged(event, button, deltaX, deltaY)
            return true
        }
        browser.drag(event, button, deltaX, deltaY)
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        Dropdown.active?.let { it.wheel(scrollY); return true }
        activePicker?.let {
            it.mouseScrolled(mouseX, mouseY, scrollY)
            return true
        }
        if (activeColorPicker != null) return true
        if (activeSettingBinding != null) return true
        editorWindows.lastOrNull()?.let {
            it.mouseScrolled(mouseX, mouseY, scrollY)
            return true
        }
        browser.wheel(mouseX, mouseY, scrollY)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        val keyCode = event.key()
        val scanCode = event.keycode()
        val modifiers = event.modifiers()
        Dropdown.active?.let {
            it.key(keyCode)
            activeSettingBinding?.commit()
            return true
        }
        activePicker?.let {
            it.keyPressed(event)
            activeSettingBinding?.commit()
            if (it.closed) closePicker()
            return true
        }

        val picker = activeColorPicker
        if (picker != null) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                activeColorPicker = null
                return true
            }
            picker.keyPressed(keyCode, scanCode, modifiers)
            activeSettingBinding?.commit()
            return true
        }
        activeSettingBinding?.let {
            it.keyPressed(event)
            if (it.closed) closeSettingBinding()
            return true
        }
        editorWindows.lastOrNull()?.let {
            it.keyPressed(event)
            pruneEditors()
            return true
        }
        if (isBindingKey() && browser.selected?.key(keyCode, scanCode, modifiers) == true) return true
        val isCtrl = modifiers and (InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER or InputConstants.MOD_CONTROL) != 0
        if (keyCode == InputConstants.KEY_F && isCtrl) {
            browser.search.focus()
            return true
        }
        if (keyCode == InputConstants.KEY_ESCAPE && browser.search.isFocused) {
            browser.clearSearch()
            return true
        }
        if (CustomTextField.keyPressedFocused(keyCode, scanCode, modifiers)) return true
        if (browser.selected?.key(keyCode, scanCode, modifiers) == true) return true
        if (keyCode == InputConstants.KEY_ESCAPE && browser.search.text.isNotEmpty()) {
            browser.clearSearch()
            return true
        }

        if (keyCode == InputConstants.KEY_RSHIFT || (ClickGuiModule.key != InputConstants.UNKNOWN.value && keyCode == ClickGuiModule.key)) {
            onClose()
            return true
        }

        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (ClickGuiAnimation.isClosing) return true
        if (Dropdown.active != null) return true
        activePicker?.let {
            it.charTyped(event)
            activeSettingBinding?.commit()
            return true
        }
        activeColorPicker?.let {
            it.charTyped(event)
            activeSettingBinding?.commit()
            return true
        }
        activeSettingBinding?.let {
            it.charTyped(event)
            return true
        }
        editorWindows.lastOrNull()?.let {
            it.charTyped(event)
            return true
        }
        if (CustomTextField.charTypedFocused(event)) return true
        return browser.selected?.charTyped(event) == true || super.charTyped(event)
    }

    fun replaceParent(screen: Screen?) {
        val previous = parentScreen
        if (previous === screen) return
        parentScreen = screen
        previous?.removed()
        screen?.added()
        screen?.init(width, height)
    }

    override fun canInterruptWithAnotherScreen(): Boolean = false

    override fun isPauseScreen(): Boolean = parentScreen?.isPauseScreen ?: false

    override fun tick() {
        super.tick()
        parentScreen?.tick()
        if (ClickGuiAnimation.isClosing && ClickGuiAnimation.finished) {
            ClickGuiAnimation.finishClose()
            finishClose()
        }
    }

    fun isBindingKey(): Boolean = activeSettingBinding?.isListening == true ||
        browser.selected?.binding == true || browser.selected?.listening != null

    override fun isInputCaptured(): Boolean = overlayOpen || CustomTextField.hasFocus || isBindingKey() || super.isInputCaptured()

    override fun removed() {
        if (ClickGuiModule.isEnabled()) {
            ClickGuiAnimation.finishClose()
            ClickGuiModule.onScreenRemoved()
            replaceParent(null)
        }
        Dropdown.close()
        closeEditors()
        closeSettingBinding()
        closePicker()
        activeColorPicker = null
        clearAllListening()
        browser.release()
        browser.clearSearch()
        ConfigManager.saveCurrentConfig()
    }

    override fun onClose() {
        if (ClickGuiAnimation.isClosing) return
        if (ClickGuiModule.animations) {
            ClickGuiAnimation.close(browser)
            // With a parent screen there is no HUD pass above it to draw the departing panels.
            if (parentScreen != null) return
        }
        finishClose()
    }

    private fun finishClose() {
        val parent = parentScreen
        ClickGuiModule.setEnabled(false)
        if (mc.gui.screen() === this) mc.gui.setScreen(parent)
    }
}
