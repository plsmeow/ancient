package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import meow.ancient.client.command.CommandManager;
import meow.ancient.client.gui.hud.HudElement;
import meow.ancient.client.gui.hud.HudSettingsPopup;
import meow.ancient.client.listener.listeners.RenderListener;
import meow.ancient.module.modules.other.BetterChatModule;
import meow.ancient.module.modules.other.CompassFinderModule;
import meow.ancient.module.modules.render.HideModule;
import meow.ancient.module.modules.render.HudModule;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public class MixinChatScreen {
    @Shadow protected EditBox input;

    @Unique
    private static boolean ancient$isDotCommand(String text) {
        return text.startsWith(".") && !HideModule.isActive
                && CommandManager.INSTANCE.matchesPrefix(text, CommandManager.INSTANCE.getPrefix());
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;setMaxLength(I)V"))
    private int ancient$allowCommandPaste(int limit) {
        return Integer.MAX_VALUE;
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/EditBox;setValue(Ljava/lang/String;)V"))
    private String ancient$limitInitialText(String text) {
        return ancient$isDotCommand(text) ? text : StringUtil.trimChatMessage(text);
    }

    @Inject(method = "onEdited", at = @At("HEAD"), cancellable = true)
    private void ancient$limitChatInput(String text, CallbackInfo ci) {
        if (text.length() > SharedConstants.MAX_CHAT_LENGTH && !ancient$isDotCommand(text)) {
            input.setValue(StringUtil.trimChatMessage(text));
            ci.cancel();
        }
    }

    @Inject(method = "normalizeChatMessage", at = @At("HEAD"), cancellable = true)
    private void ancient$keepCommandText(String text, CallbackInfoReturnable<String> cir) {
        if (ancient$isDotCommand(text)) cir.setReturnValue(text.trim());
    }

    @WrapOperation(method = "handleChatInput", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;sendChat(Ljava/lang/String;)V"))
    private void ancient$sendChat(ClientPacketListener connection, String text, Operation<Void> original) {
        if (ancient$isDotCommand(text)) {
            CommandManager.INSTANCE.execute(text.substring(CommandManager.INSTANCE.getPrefix().length()));
        } else {
            original.call(connection, text);
        }
    }

    @Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true)
    private void ancient$addCompassWaypoint(Style style, boolean shiftDown, CallbackInfoReturnable<Boolean> cir) {
        if (!shiftDown && CompassFinderModule.INSTANCE.handleClick(style.getClickEvent())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void ancient$mouseClicked(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        int popupButton = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? 0
                : event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1
                : event.button() == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : event.button();
        if (HudSettingsPopup.INSTANCE.mouseClicked(event.x(), event.y(), popupButton, event.modifiers())) {
            cir.setReturnValue(true);
            return;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            HudElement element = HudModule.INSTANCE.getDragController().hitElement(event.x(), event.y());
            if (element != null) {
                HudSettingsPopup.INSTANCE.open(element, event.x(), event.y());
                cir.setReturnValue(true);
            }
        } else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT &&
                HudModule.INSTANCE.getDragController().mouseClicked(event.x(), event.y(), 0)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/input/MouseButtonEvent;isLeftMouse()Z"), cancellable = true)
    private void ancient$messageClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (BetterChatModule.INSTANCE.handleClick((ChatScreen) (Object) this, event)) cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void ancient$popupKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (HudSettingsPopup.INSTANCE.keyPressed(event)) cir.setReturnValue(true);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void ancient$popupMouseScrolled(double x, double y, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        if (HudSettingsPopup.INSTANCE.mouseScrolled(x, y, dx, dy)) cir.setReturnValue(true);
    }

    @Inject(method = {"onClose", "removed"}, at = @At("HEAD"))
    private void ancient$stopDragging(CallbackInfo ci) {
        HudSettingsPopup.INSTANCE.close();
        HudModule.INSTANCE.getDragController().clearInteraction();
    }

    @Inject(method = "resize", at = @At("HEAD"))
    private void ancient$resize(int width, int height, CallbackInfo ci) {
        HudSettingsPopup.INSTANCE.close();
        HudModule.INSTANCE.getDragController().clearInteraction();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void ancient$renderHud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        RenderListener.INSTANCE.renderChatHud(graphics);
    }
}
