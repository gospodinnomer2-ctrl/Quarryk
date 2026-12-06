package quarry.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;

/** Мелкие PvP-помощники: взмахи (для точности), таймер боя, серия киллов и лопнувшие тотемы у других. */
public class Pvp {
    public static int swings = 0;
    private static final Map<Integer, Boolean> HAD = new HashMap<>();
    private static final Map<String, Integer> POPS = new HashMap<>();
    private static boolean prevAttack = false;
    private static int prevHurt = 0;
    private static long lastTaken = 0;

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            HAD.clear();
            return;
        }
        boolean atk = mc.options.keyAttack.isDown();
        if (atk && !prevAttack && mc.screen == null) swings++;
        prevAttack = atk;

        if (mc.player.hurtTime > 0 && prevHurt == 0) lastTaken = System.currentTimeMillis();
        prevHurt = mc.player.hurtTime;
        if (mc.player.isDeadOrDying()) Fx.streak = 0;

        if (!Config.get("totempops")) {
            HAD.clear();
            return;
        }
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.distanceToSqr(mc.player) > 1600) continue;
            boolean has = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || p.getMainHandItem().is(Items.TOTEM_OF_UNDYING);
            Boolean was = HAD.put(p.getId(), has);
            // тотем исчез из руки, а у игрока появилось поглощение: значит, он лопнул
            if (was != null && was && !has && p.isAlive() && p.getAbsorptionAmount() > 0f) {
                String n = p.getName().getString();
                int c = POPS.merge(n, 1, Integer::sum);
                Hud.notice(n + " popped a totem  (" + c + ")");
            }
        }
        if (HAD.size() > 200) HAD.clear();
    }

    /** Сколько секунд осталось «в бою» (0, если вы вне боя). */
    public static float combatLeft() {
        long last = Math.max(lastTaken, Combat.hitMs());
        if (last == 0) return 0f;
        return Math.max(0f, 15f - (System.currentTimeMillis() - last) / 1000f);
    }
}
