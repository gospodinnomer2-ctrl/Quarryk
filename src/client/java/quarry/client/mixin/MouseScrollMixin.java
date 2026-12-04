package quarry.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import quarry.client.Config;

/** Колесо мыши в чате меняет размер Custom Hands, когда функция включена. */
@Mixin(MouseHandler.class)
public abstract class MouseScrollMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true, require = 0)
    private void quarry$resizeHands(long window, double horizontal, double vertical, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ChatScreen && mc.player != null && Config.get("hands")
                && vertical != 0.0) {
            int scale = Config.setting("hands", "scale");
            int next = Math.max(50, Math.min(150, scale + (vertical > 0 ? 5 : -5)));
            if (next != scale) Config.setSetting("hands", "scale", next);
            ci.cancel();
        }
    }
}
