package quarry.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Нужен Alt Manager: подмена текущего аккаунта без перезапуска игры. */
@Mixin(Minecraft.class)
public interface UserAccessor {
    @Mutable
    @Accessor("user")
    void quarry$setUser(User user);
}
