package meow.ancient.mixin;

import meow.ancient.module.modules.other.AutoReconnectModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
public class MixinConnectScreen {
    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void ancient$rememberServer(Screen parent, Minecraft client, ServerAddress address, ServerData server,
                                               boolean quickPlay, TransferState transfer, CallbackInfo ci) {
        if (!(client.gui.screen() instanceof ConnectScreen)) {
            AutoReconnectModule.INSTANCE.remember(parent, address, server);
        }
    }
}
