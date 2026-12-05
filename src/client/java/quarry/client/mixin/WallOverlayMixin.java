package quarry.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import quarry.client.Config;

/** See In Blocks: убирает чёрное затемнение экрана, когда вы внутри блока (например, после перла в стену). */
@Mixin(ScreenEffectRenderer.class)
public abstract class WallOverlayMixin {
    @Inject(method = "renderTex", at = @At("HEAD"), cancellable = true, require = 0)
    private static void quarry$noWallOverlay(TextureAtlasSprite sprite, PoseStack poseStack, MultiBufferSource buffers, CallbackInfo ci) {
        if (Config.get("seeinblocks")) ci.cancel();
    }
}
