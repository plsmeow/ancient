package meow.ancient.mixin;

import meow.ancient.module.modules.other.BetterChatModule;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Objects;

@Mixin(ChatComponent.class)
public abstract class MixinChatComponent implements BetterChatModule.MessageLookup {
    @Shadow @Final private static int MESSAGE_INDENT;
    @Shadow @Final private static int BOTTOM_MARGIN;
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow protected abstract double getScale();
    @Shadow protected abstract int getLineHeight();
    @Shadow public abstract int getLinesPerPage();
    @Shadow public abstract void scrollChat(int amount);

    @Unique private int ancient$stackSize = 1;
    @Unique private int ancient$restoreScroll;

    @Override
    public Component ancientMessageAt(double x, double y) {
        float scale = (float) getScale();
        double localX = x / scale - MESSAGE_INDENT;
        if (localX < 0) return null;

        int bottom = Mth.floor((minecraft.getWindow().getGuiScaledHeight() - BOTTOM_MARGIN) / scale);
        int row = (int) Math.ceil((bottom - y / scale) / getLineHeight()) - 1;
        if (row < 0 || row >= getLinesPerPage()) return null;

        int index = chatScrollbarPos + row;
        if (index >= trimmedMessages.size()) return null;
        GuiMessage.Line line = trimmedMessages.get(index);
        return localX < minecraft.font.width(line.content()) ? line.parent().content() : null;
    }

    @Redirect(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<FormattedCharSequence> ancient$stackMessages(GuiMessage message, Font font, int width) {
        GuiMessage previous = BetterChatModule.INSTANCE.stackMessages() && !trimmedMessages.isEmpty()
                ? trimmedMessages.getFirst().parent() : null;
        if (previous == null || previous.source() != message.source()
                || !Objects.equals(previous.tag(), message.tag()) || !previous.content().equals(message.content())) {
            ancient$stackSize = 1;
            return message.splitLines(font, width);
        }

        Component display = Component.empty().append(message.content())
                .append(Component.literal(" (×" + ++ancient$stackSize + ")").withStyle(ChatFormatting.GRAY));
        List<FormattedCharSequence> lines = new GuiMessage(message.addedTime(), display, message.signature(),
                message.source(), message.tag()).splitLines(font, width);

        int oldLines = 1;
        while (oldLines < trimmedMessages.size() && trimmedMessages.get(oldLines).parent() == previous) oldLines++;
        trimmedMessages.subList(0, oldLines).clear();
        if (chatScrollbarPos > 0) {
            ancient$restoreScroll = Math.max(0, chatScrollbarPos + lines.size() - oldLines);
            chatScrollbarPos = 0;
        }
        return lines;
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("RETURN"))
    private void ancient$restoreStackScroll(GuiMessage message, CallbackInfo ci) {
        if (ancient$restoreScroll > 0) {
            scrollChat(ancient$restoreScroll);
            ancient$restoreScroll = 0;
        }
    }

    @Inject(method = "logChatMessage", at = @At("HEAD"), cancellable = true)
    private void skipAncientLog(GuiMessage message, CallbackInfo ci) {
        String raw = message.content().getString();
        String unformatted = raw.replaceAll("(?i)§[0-9a-fk-or]", "");
        if (raw.startsWith("Ancient ->")
                || raw.startsWith("§8[§dAncient§8]")
                || unformatted.startsWith("[Ancient]")
                || unformatted.startsWith("Ancient ->")
                || unformatted.contains("Код dehide:")
                || unformatted.contains("%show")) {
            ci.cancel();
        }
    }
}
