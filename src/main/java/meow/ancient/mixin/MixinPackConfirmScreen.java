package meow.ancient.mixin;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.PackConfirmScreen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.PackConfirmScreen.PendingRequest;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket.Action;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

@Mixin(PackConfirmScreen.class)
public abstract class MixinPackConfirmScreen extends ConfirmScreen {
    @Shadow @Final private ClientCommonPacketListenerImpl this$0;
    @Shadow @Final private Screen parentScreen;
    @Shadow @Final private List<PendingRequest> requests;

    protected MixinPackConfirmScreen(BooleanConsumer callback, Component title, Component message) {
        super(callback, title, message);
    }

    @Override
    protected void addButtons(LinearLayout buttons) {
        super.addButtons(buttons);
        layout.addChild(Button.builder(Component.literal("Bypass"), button -> ancient$bypassPacks()).build());
    }

    @Unique
    private void ancient$bypassPacks() {
        minecraft.gui.setScreen(parentScreen);
        for (PendingRequest request : requests) {
            this$0.send(new ServerboundResourcePackPacket(request.id(), Action.ACCEPTED));
            this$0.send(new ServerboundResourcePackPacket(request.id(), Action.DOWNLOADED));
            this$0.send(new ServerboundResourcePackPacket(request.id(), Action.SUCCESSFULLY_LOADED));
        }
    }
}
