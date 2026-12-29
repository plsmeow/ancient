package meow.ancient.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    @Accessor("yRotLast") float ancient$lastYaw();
    @Accessor("xRotLast") float ancient$lastPitch();
    @Accessor("xLast") void ancient$lastX(double x);
    @Accessor("yLast") void ancient$lastY(double y);
    @Accessor("zLast") void ancient$lastZ(double z);
    @Accessor("positionReminder") void ancient$positionReminder(int ticks);
    @Invoker("sendIsSprintingIfNeeded") void ancient$sendSprintState();
}
