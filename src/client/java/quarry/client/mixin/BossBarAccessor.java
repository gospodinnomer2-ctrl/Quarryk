package quarry.client.mixin;

import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** Доступ к списку активных босс-баров: центральный остров опускается под них. */
@Mixin(BossHealthOverlay.class)
public interface BossBarAccessor {
    @Accessor("events")
    Map<UUID, LerpingBossEvent> quarry$events();
}
