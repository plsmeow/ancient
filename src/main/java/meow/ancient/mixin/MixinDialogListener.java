package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meow.ancient.client.gui.material.ClickGuiScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class MixinDialogListener {
    @WrapOperation(method = {"handleShowDialog", "clearDialog"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;"))
    private Screen ancient$dialogParent(Gui gui, Operation<Screen> original) {
        Screen current = original.call(gui);
        return current instanceof ClickGuiScreen ? ClickGuiScreen.parentScreen : current;
    }

    @WrapOperation(method = {"showDialog", "clearDialog"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void ancient$updateDialog(Gui gui, Screen screen, Operation<Void> original) {
        if (gui.screen() instanceof ClickGuiScreen) ClickGuiScreen.INSTANCE.replaceParent(screen);
        else original.call(gui, screen);
    }
}
