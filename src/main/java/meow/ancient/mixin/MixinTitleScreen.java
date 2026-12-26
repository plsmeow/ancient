package meow.ancient.mixin;

import meow.ancient.client.util.render.MenuBackground;
import meow.ancient.client.gui.ShaderPickerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.Tooltip;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class MixinTitleScreen extends Screen {
    @Unique private Button ancient$backgroundButton;

    protected MixinTitleScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ancient$addBackgroundButton(CallbackInfo ci) {
        MenuBackground background = MenuBackground.INSTANCE;
        ancient$backgroundButton = addRenderableWidget(Button.builder(background.label(), button -> {
            background.cycle();
            button.setMessage(background.label());
        }).bounds(width - 120, 6, 114, 20)
            .tooltip(Tooltip.create(Component.literal("ЛКМ: следующий фон • ПКМ: выбрать фон"))).build());
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void ancient$pickBackground(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (event.isRightMouse() && ancient$backgroundButton.isMouseOver(event.x(), event.y())) {
            minecraft.gui.setScreen(new ShaderPickerScreen(this, ancient$backgroundButton));
            cir.setReturnValue(true);
        }
    }
}
