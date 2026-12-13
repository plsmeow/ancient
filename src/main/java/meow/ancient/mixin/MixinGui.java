package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import meow.ancient.client.gui.material.ClickGuiScreen;
import meow.ancient.module.modules.render.ClickGuiModule;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class MixinGui {
    @Shadow public abstract Screen screen();

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ancient$openBehindClickGui(Screen next, CallbackInfo ci) {
        if (!(screen() instanceof ClickGuiScreen) || !ClickGuiModule.INSTANCE.isEnabled()) return;
        if (next instanceof MenuAccess<?> || next instanceof BookViewScreen || next instanceof AbstractSignEditScreen) {
            ClickGuiScreen.INSTANCE.replaceParent(next);
            ci.cancel();
        }
    }

    @WrapWithCondition(method = "setScreen", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/Screen;removed()V"))
    private boolean ancient$preserveParent(Screen previous, Screen next) {
        return !(next instanceof ClickGuiScreen) || previous != ClickGuiScreen.parentScreen;
    }
}
