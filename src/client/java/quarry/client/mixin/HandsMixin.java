package quarry.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import quarry.client.Config;

/** Custom Hands: основная и вторая рука двигаются и меняют размер независимо. Матрица всегда сохраняется и восстанавливается парой push/pop. */
@Mixin(ItemInHandRenderer.class)
public abstract class HandsMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), require = 0)
    private void quarry$armBegin(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing,
                                 ItemStack stack, float equip, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        poseStack.pushPose();
        if (Config.get("hands")) {
            boolean off = hand == InteractionHand.OFF_HAND;
            String p = off ? "o" : "";
            poseStack.translate(Config.setting("hands", p + "x") / 100f, Config.setting("hands", p + "y") / 100f,
                    Config.setting("hands", p + "z") / 100f);
            float s = Config.setting("hands", p + "scale") / 100f;
            poseStack.scale(s, s, s);
        }
    }

    @Inject(method = "renderArmWithItem", at = @At("RETURN"), require = 0)
    private void quarry$armEnd(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing,
                               ItemStack stack, float equip, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        poseStack.popPose();
    }
}
