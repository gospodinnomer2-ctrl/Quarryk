package quarry.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import quarry.client.Config;
import quarry.client.Fx;

/** Hit Color: после вашего удара сама модель моба или игрока на мгновение окрашивается выбранным цветом. */
@Mixin(LivingEntityRenderer.class)
public abstract class HitTintMixin {
    @Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true, require = 0)
    private void quarry$hitTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
        if (!Config.get("hitcolor")) return;
        int t = Fx.tintFor(state.x, state.y, state.z);
        if (t != 0) cir.setReturnValue(t);
    }
}
