package meow.ancient.mixin;

import meow.ancient.event.EventManager;
import meow.ancient.event.events.ScreenCloseEvent;
import meow.ancient.module.modules.player.ChestStealerModule;
import meow.ancient.module.modules.player.ItemScrollerModule;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public class MixinAbstractContainerScreen {
    @Shadow protected Slot hoveredSlot;

    @Inject(method = "tick", at = @At("TAIL"))
    private void ancient$lootContainer(CallbackInfo ci) {
        ChestStealerModule.INSTANCE.onContainerTick((AbstractContainerScreen<?>) (Object) this);
    }

    @Inject(method = "extractContents", at = @At("TAIL"))
    private void ancient$scrollItems(CallbackInfo ci) {
        ItemScrollerModule.INSTANCE.onHover((AbstractContainerScreen<?>) (Object) this, hoveredSlot);
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void ancient$resetTransfers(CallbackInfo ci) {
        ChestStealerModule.INSTANCE.resetContainer();
        ItemScrollerModule.INSTANCE.resetGesture();
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void onCloseHook(CallbackInfo ci) {
        ScreenCloseEvent event = new ScreenCloseEvent((Screen) (Object) this);
        EventManager.INSTANCE.post(event);
        if (event.getCancel()) {
            ci.cancel();
        }
    }
}
