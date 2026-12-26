package meow.ancient.mixin;

import meow.ancient.module.modules.other.AutoReconnectModule;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisconnectedScreen.class)
public abstract class MixinDisconnectedScreen extends Screen {
    @Shadow @Final private Screen parent;
    @Shadow @Final private LinearLayout layout;
    @Unique private AutoReconnectModule.Controls ancient$controls;

    protected MixinDisconnectedScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"))
    private void ancient$addReconnect(CallbackInfo ci) {
        if (ancient$controls != null) return;
        ancient$controls = AutoReconnectModule.INSTANCE.controls(parent);
        if (ancient$controls != null) layout.addChild(ancient$controls.getLayout());
    }

    @Override
    public void tick() {
        super.tick();
        if (ancient$controls != null && minecraft.gui.screen() == this) ancient$controls.update();
    }
}
