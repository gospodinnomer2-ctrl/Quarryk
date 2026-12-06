package quarry.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import quarry.client.mixin.BossBarAccessor;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Hud {
    private static final int BG = Ui.HUD_BG;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    // состояния анимаций: у каждого элемента худа своё плавное значение 0..1
    private static final Map<String, Smooth> SM = new HashMap<>();
    // последние показанные тексты, чтобы элемент мог красиво исчезнуть
    private static final Map<String, String[]> LAST = new HashMap<>();
    private static final Map<String, Boolean> PREV = new HashMap<>();
    private static final List<Toast> TOASTS = new ArrayList<>();

    private record Toast(String name, boolean on, long at) {
    }

    /** Прямоугольник элемента худа на экране: нужен, чтобы его можно было схватить мышью в чате. */
    private record Box(String id, int x, int y, int w, int h) {
    }

    private static List<Box> hits = new ArrayList<>();
    private static List<Box> prevHits = new ArrayList<>();
    private static boolean edit = false, wasDown = false, wasRight = false;
    private static String dragId = null;
    private static double lastMx, lastMy;
    private static int SH;
    private static float shift = 0f;

    /** На сколько остров опущен босс-барами: остальные верхние элементы сдвигаются так же. */
    public static float shift() {
        return shift;
    }
    // 0 — ничего, 1 — двигаем руки (ЛКМ), 2 — меняем размер рук (ПКМ)
    private static int handsMode = 0;
    private static float hx, hy, hs;
    private static String handsPre = "";

    /** Общий размер элемента: настройка HUD Scale и своя «ручка» элемента. */
    public static float scaleOf(String id) {
        if (!Config.get("hudscale")) return 1f;
        Float e = Config.HUD_SCALE.get(id);
        return Math.max(0.5f, Math.min(2.2f, Config.setting("hudscale", "global") / 100f * (e == null ? 1f : e)));
    }

    private static void begin(int x, int y, float sc) {
        G.pose().pushPose();
        G.pose().translate((float) x, (float) y, 0f);
        G.pose().scale(sc, sc, 1f);
        G.pose().translate((float) -x, (float) -y, 0f);
    }

    private static void end() {
        G.pose().popPose();
    }

    /** Стеклянная плашка: мягкая тень и тонкая светлая рамка. */
    static void card(int x, int y, int w, int h, int r) {
        Ui.rrectLow(G, x - 1, y + 2, w + 2, h, r + 1, 0x30000000);
        Ui.panel(G, x, y, w, h, r, BG, 0x2EFFFFFF);
    }

    /** Колесо мыши над элементом в чате меняет его размер. Возвращает true, если элемент был под курсором. */
    public static boolean scaleAt(double mx, double my, int dir) {
        for (int i = prevHits.size() - 1; i >= 0; i--) {
            Box b = prevHits.get(i);
            if (mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + b.h()) {
                Float e = Config.HUD_SCALE.get(b.id());
                float v = Math.max(0.5f, Math.min(2.2f, (e == null ? 1f : e) + dir * 0.08f));
                Config.HUD_SCALE.put(b.id(), v);
                Config.save();
                notice("Size  " + Math.round(v * 100) + "%");
                return true;
            }
        }
        return false;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(Math.max(lo, hi), v));
    }

    private static Box boxOf(String id) {
        for (Box b : prevHits) if (b.id().equals(id)) return b;
        return null;
    }

    /** В открытом чате элементы худа можно таскать левой кнопкой мыши, правая кнопка возвращает на место. */
    private static void editMouse(Minecraft mc, GuiGraphics ctx) {
        edit = mc.screen instanceof ChatScreen;
        if (!edit) {
            if (dragId != null) {
                dragId = null;
                Config.save();
            }
            if (handsMode != 0) {
                handsMode = 0;
                Config.save();
            }
            wasDown = false;
            wasRight = false;
            return;
        }
        double mx = mc.mouseHandler.xpos() * ctx.guiWidth() / (double) mc.getWindow().getScreenWidth();
        double my = mc.mouseHandler.ypos() * ctx.guiHeight() / (double) mc.getWindow().getScreenHeight();
        long win = mc.getWindow().getWindow();
        boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean rdown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        Box over = null;
        for (int i = prevHits.size() - 1; i >= 0; i--) {
            Box b = prevHits.get(i);
            if (mx >= b.x() && mx < b.x() + b.w() && my >= b.y() && my < b.y() + b.h()) {
                over = b;
                break;
            }
        }
        if (down && !wasDown && over != null) {
            dragId = over.id();
            if (!Config.HUD_POS.containsKey(dragId)) {
                // список справа привязан к правому краю, остальные элементы к левому верхнему углу
                Config.HUD_POS.put(dragId, new double[]{dragId.equals("al") ? over.x() + over.w() : over.x(), over.y()});
            }
        }
        if (down && dragId != null) {
            double[] f = Config.HUD_POS.get(dragId);
            Box b = boxOf(dragId);
            if (f != null) {
                f[0] += mx - lastMx;
                f[1] += my - lastMy;
                if (b != null) {
                    boolean al = dragId.equals("al");
                    f[0] = Math.max(al ? b.w() : 0, Math.min(al ? ctx.guiWidth() : ctx.guiWidth() - b.w(), f[0]));
                    f[1] = Math.max(0, Math.min(ctx.guiHeight() - b.h(), f[1]));
                }
            }
        }
        if (!down && wasDown && dragId != null) {
            dragId = null;
            Config.save();
        }

        // руки от первого лица: зажмите ЛКМ на свободном месте и тащите, ПКМ вверх-вниз меняет размер
        if (Config.get("hands") && over == null && dragId == null && handsMode == 0) {
            boolean offH = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                    || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
            if (down && !wasDown) {
                handsMode = 1;
                handsPre = offH ? "o" : "";
                hx = Config.setting("hands", handsPre + "x");
                hy = Config.setting("hands", handsPre + "y");
            } else if (rdown && !wasRight) {
                handsMode = 2;
                handsPre = offH ? "o" : "";
                hs = Config.setting("hands", handsPre + "scale");
            }
        }
        if (handsMode == 1 && down) {
            hx += (float) (mx - lastMx) * 0.35f;
            hy -= (float) (my - lastMy) * 0.35f;
            Config.setSettingQuiet("hands", handsPre + "x", clamp(Math.round(hx), -50, 50));
            Config.setSettingQuiet("hands", handsPre + "y", clamp(Math.round(hy), -50, 50));
        } else if (handsMode == 2 && rdown) {
            hs -= (float) (my - lastMy) * 0.5f;
            Config.setSettingQuiet("hands", handsPre + "scale", clamp(Math.round(hs), 50, 150));
        }
        if ((handsMode == 1 && !down) || (handsMode == 2 && !rdown)) {
            handsMode = 0;
            Config.save();
        }
        if (rdown && !wasRight && over != null) {
            boolean r1 = Config.HUD_POS.remove(over.id()) != null, r2 = Config.HUD_SCALE.remove(over.id()) != null;
            if (r1 || r2) Config.save();
        }
        lastMx = mx;
        lastMy = my;
        wasDown = down;
        wasRight = rdown;
    }

    /** Рамки вокруг всех элементов, пока открыт чат. */
    private static void editOverlay() {
        if (!edit) return;
        for (Box b : hits) {
            boolean d = b.id().equals(dragId);
            int c = d ? ACC : (ACC & 0x00FFFFFF) | 0x99000000;
            if (d) Ui.fill(G, b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), (ACC & 0x00FFFFFF) | 0x30000000);
            Ui.fill(G, b.x() - 1, b.y() - 1, b.x() + b.w() + 1, b.y(), c);
            Ui.fill(G, b.x() - 1, b.y() + b.h(), b.x() + b.w() + 1, b.y() + b.h() + 1, c);
            Ui.fill(G, b.x() - 1, b.y(), b.x(), b.y() + b.h(), c);
            Ui.fill(G, b.x() + b.w(), b.y(), b.x() + b.w() + 1, b.y() + b.h(), c);
        }
        String hint = "Drag to move   ·   Right click to reset";
        int w = Ui.w(TR, hint) + 22;
        Ui.rrect(G, SW / 2 - w / 2, 28 + Math.round(shift), w, 19, 9, BG);
        Ui.draw(G, TR, hint, SW / 2 - w / 2 + 11, 34 + Math.round(shift), 0xFFFFFFFF, false);
        String sh2 = "Wheel over an element = its size";
        int sw2 = Ui.w(TR, sh2) + 22;
        card(SW / 2 - sw2 / 2, SH - 74, sw2, 19, 9);
        Ui.draw(G, TR, sh2, SW / 2 - sw2 / 2 + 11, SH - 68, 0xFFFFFFFF, false);
        if (Config.get("hands")) {
            String hh = "Hands: LMB drag = main hand, Shift + LMB = off hand   ·   RMB drag or wheel = size";
            int hw = Ui.w(TR, hh) + 22;
            Ui.rrect(G, SW / 2 - hw / 2, SH - 48, hw, 19, 9, BG);
            Ui.draw(G, TR, hh, SW / 2 - hw / 2 + 11, SH - 42, handsMode != 0 ? ACC : 0xFFFFFFFF, false);
        }
    }

    // данные кадра
    private static GuiGraphics G;
    private static Font TR;
    private static int ACC, ACC2, SW;

    // последняя цель (для плавного исчезновения карточки)
    private static int tgtId = -1;
    private static String tgtName = "";
    private static double tgtDist = 0;
    private static float tgtHp = 0, tgtMax = 1;
    private static String lastAlert = "";
    private static String noticeText = "";
    private static long noticeAt = 0;

    /** Короткая подпись у прицела, например при смене размера колесом. */
    public static void notice(String text) {
        noticeText = text;
        noticeAt = System.currentTimeMillis();
    }
    private static double tgtX, tgtY, tgtZ, tgtH = 1.8;

    private static Smooth sm(String k) {
        return SM.computeIfAbsent(k, x -> new Smooth());
    }

    /** Колонка плашек: каждая плавно выезжает с края и гаснет, остальные плавно сдвигаются. */
    private static final class Stack {
        float y;
        final boolean right;

        Stack(float y, boolean right) {
            this.y = y;
            this.right = right;
        }

        void pill(String id, boolean show, String label, String value) {
            float p = sm("p_" + id).to(show ? 1f : 0f, 13f);
            if (show) LAST.put(id, new String[]{label, value});
            if (p <= 0.01f) return;
            String[] t = LAST.get(id);
            if (t == null) return;
            float sc = scaleOf(id);
            int w = Ui.w(TR, t[0]) + (t[1].isEmpty() ? 0 : Ui.w(TR, t[1]) + 7) + 20;
            int ws = Math.round(w * sc), hs = Math.round(17 * sc);
            double[] f = Config.HUD_POS.get(id);
            int px, py;
            if (f != null) {
                px = (int) Math.round(f[0]);
                py = (int) Math.round(f[1]);
            } else {
                int slide = Math.round((1f - p) * 16f);
                px = right ? SW - ws - 6 + slide : 6 - slide;
                py = Math.round(y);
            }
            px = clamp(px, 0, SW - ws);
            py = clamp(py, 0, SH - hs);
            hits.add(new Box(id, px, py, ws, hs));
            begin(px, py, sc);
            Ui.GA = p;
            card(px, py, w, 17, 8);
            Ui.rrect(G, px + 5, py + 5, 2, 4, 1, ACC);
            Ui.rrect(G, px + 5, py + 8, 2, 4, 1, ACC2);
            Ui.draw(G, TR, t[0], px + 11, py + 5, ACC, false);
            if (!t[1].isEmpty()) Ui.draw(G, TR, t[1], px + 11 + Ui.w(TR, t[0]) + 7, py + 5, 0xFFFFFFFF, false);
            Ui.GA = 1f;
            end();
            if (f == null) y += 20f * p * sc;
        }

        void watermark(Minecraft mc) {
            float p = sm("p_wm").to(Config.get("hud_watermark") ? 1f : 0f, 13f);
            if (p <= 0.01f) return;
            String name = "Quarry";
            String user = mc.player.getName().getString();
            boolean showName = Config.setting("hud_watermark", "name") == 1;
            int nw = Ui.w(TR, name);
            int w = nw + (showName ? Ui.w(TR, user) + 14 : 0) + 22;
            double[] f = Config.HUD_POS.get("wm");
            int px = f != null ? (int) Math.round(f[0]) : 6 - Math.round((1f - p) * 16f);
            int py = f != null ? (int) Math.round(f[1]) : Math.round(y);
            px = clamp(px, 0, SW - w);
            py = clamp(py, 0, SH - 19);
            hits.add(new Box("wm", px, py, w, 19));
            Ui.GA = p;
            card(px, py, w, 19, 9);
            for (int i = 0; i < name.length(); i++) {
                float u = i / (float) Math.max(1, name.length() - 1);
                Ui.draw(G, TR, name.substring(i, i + 1), px + 11 + Ui.w(TR, name.substring(0, i)), py + 6, Ui.lerp(ACC, ACC2, u), false);
            }
            if (showName) {
                Ui.rrect(G, px + 11 + nw + 6, py + 5, 1, 9, 0, 0x50FFFFFF);
                Ui.draw(G, TR, user, px + 11 + nw + 13, py + 6, 0xFFFFFFFF, false);
            }
            Ui.GA = 1f;
            if (f == null) y += 23f * p;
        }
    }

    public static void render(GuiGraphics ctx, DeltaTracker tick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        Font tr = mc.font;
        G = ctx;
        TR = tr;
        int acc = Config.accent();
        ACC = acc;
        ACC2 = Config.accent2();
        int accDim = (acc & 0x00FFFFFF);
        int sw = ctx.guiWidth();
        int sh = ctx.guiHeight();
        SW = sw;
        SH = sh;
        List<Box> tmp = prevHits;
        prevHits = hits;
        hits = tmp;
        hits.clear();
        editMouse(mc, ctx);

        pollToggles();
        // пока открыто меню, худ скрыт, но уведомления остаются; при закрытии меню худ проявляется под ним
        if (mc.screen instanceof MenuScreen menu && !menu.isClosing()) {
            toasts();
            return;
        }

        if (Config.get("edge_glow")) {
            int al = Math.min(255, Config.setting("edge_glow", "power") * 2) << 24;
            ctx.fillGradient(0, 0, sw, 30, accDim | al, accDim);
            ctx.fillGradient(0, sh - 30, sw, sh, accDim, accDim | al);
        }
        if (Config.get("lowhp") && mc.player.getHealth() <= 6f) {
            int pulse = 40 + (int) (30 * Math.sin(System.currentTimeMillis() / 220.0));
            ctx.fillGradient(0, 0, sw, 50, (pulse << 24) | 0xFF2020, 0x00FF2020);
            ctx.fillGradient(0, sh - 50, sw, sh, 0x00FF2020, (pulse << 24) | 0xFF2020);
        }
        if (Config.get("ring")) {
            int rad = Config.setting("ring", "radius");
            for (int a = 0; a < 360; a += 5) {
                double r = Math.toRadians(a);
                int px = sw / 2 + (int) Math.round(Math.cos(r) * rad);
                int py = sh / 2 + (int) Math.round(Math.sin(r) * rad);
                ctx.fill(px, py, px + 1, py + 1, acc);
            }
        }

        Nametags.render(ctx, mc);
        Waypoints.render(ctx, mc, tr);
        Crosshair.render(ctx, mc);
        Crosshair.attack(ctx, mc);
        Crosshair.targetHealth(ctx, mc);

        // центральный остров: название клиента, ник и FPS. Не двигается и сам опускается под босс-бар
        int bars = 0;
        try {
            bars = ((BossBarAccessor) mc.gui.getBossOverlay()).quarry$events().size();
        } catch (Throwable ignored) {
            // миксин недоступен: считаем, что босс-баров нет
        }
        float islandY = sm("island_y").to(4f + bars * 19f, 12f);
        shift = islandY - 4f;
        boolean showFps = Config.get("hud_fps"), showName = Config.get("hud_watermark");
        float pf = sm("fps").to(showFps || showName ? 1f : 0f, 13f);
        if (pf > 0.01f) {
            String brand = "Quarry", user = mc.player.getName().getString(), fps = mc.getFps() + " FPS";
            int bw = Ui.width(tr, brand, true), uw = Ui.w(tr, user), fw = Ui.w(tr, fps);
            int w = 20 + (showName ? bw + uw + 21 : 0) + (showFps ? fw + (showName ? 11 : 0) : 0);
            int ox = sw / 2 - w / 2, oy = Math.round(islandY) - Math.round((1f - pf) * 10f);
            Ui.GA = pf;
            card(ox, oy, w, 19, 9);
            int cx = ox + 10;
            if (showName) {
                for (int i = 0; i < brand.length(); i++) {
                    float u = i / (float) Math.max(1, brand.length() - 1);
                    String ch = brand.substring(i, i + 1);
                    Ui.text(ctx, tr, ch, cx + Ui.width(tr, brand.substring(0, i), true), oy + 6, Ui.lerp(acc, ACC2, u), 1f, true, false);
                }
                cx += bw + 7;
                Ui.rrect(ctx, cx, oy + 5, 1, 9, 0, 0x50FFFFFF);
                cx += 7;
                Ui.draw(ctx, tr, user, cx, oy + 6, 0xFFFFFFFF, false);
                cx += uw + 7;
            }
            if (showFps) {
                if (showName) {
                    Ui.rrect(ctx, cx, oy + 5, 1, 9, 0, 0x50FFFFFF);
                    cx += 7;
                }
                Ui.draw(ctx, tr, fps, cx, oy + 6, acc, false);
            }
            Ui.GA = 1f;
        }

        // слева сверху
        Stack left = new Stack(6f, false);
        boolean on = Config.get("hud_coords");
        left.pill("coords", on, "XYZ", !on ? "" : (int) Math.floor(mc.player.getX()) + "  " + (int) Math.floor(mc.player.getY())
                + "  " + (int) Math.floor(mc.player.getZ()) + "  " + mc.player.getDirection().getName());
        on = Config.get("hud_speed");
        String spv = "";
        if (on) {
            Vec3 v = mc.player.getDeltaMovement();
            double sp = Math.sqrt(v.x * v.x + v.z * v.z) * 20;
            spv = Config.setting("hud_speed", "unit") == 1 ? String.format("%.0f km/h", sp * 3.6) : String.format("%.1f b/s", sp);
        }
        left.pill("speed", on, "Speed", spv);
        on = Config.get("hud_ping");
        String ping = "—";
        if (on) {
            ClientPacketListener conn = mc.getConnection();
            if (conn != null) {
                PlayerInfo info = conn.getPlayerInfo(mc.player.getUUID());
                if (info != null) ping = info.getLatency() + " ms";
            }
        }
        left.pill("ping", on, "Ping", ping);
        on = Config.get("hud_clock");
        left.pill("clock", on, "Time", !on ? "" : LocalTime.now().format(DateTimeFormatter.ofPattern(Config.setting("hud_clock", "fmt") == 1 ? "hh:mm a" : "HH:mm")));
        on = Config.get("hud_world") && mc.level != null;
        String wt = "";
        if (on) {
            long dt = mc.level.getDayTime() % 24000L;
            wt = String.format("%02d:%02d", (dt / 1000 + 6) % 24, (dt % 1000) * 60 / 1000);
        }
        left.pill("world", on, "World", wt);
        on = Config.get("hud_memory");
        String mem = "";
        if (on) {
            Runtime rt = Runtime.getRuntime();
            long used = (rt.totalMemory() - rt.freeMemory()) >> 20;
            mem = used + " / " + (rt.maxMemory() >> 20) + " MB";
        }
        left.pill("memory", on, "RAM", mem);
        on = Config.get("hud_session");
        left.pill("session", on, "Session", on ? Info.session() : "");
        on = Config.get("hud_direction");
        left.pill("dir", on, "Dir", on ? Info.direction(mc) : "");
        on = Config.get("hud_worldinfo");
        left.pill("biome", on, "Biome", on ? Info.biome(mc) : "");
        left.pill("light", on, "Light", on ? Info.light(mc) : "");
        on = Config.get("hud_server");
        left.pill("server", on, "Server", on ? Info.server(mc) : "");
        boolean dt = Config.get("dmgtracker") && Nametags.damageActive();
        left.pill("dmg", dt, "Damage", String.format("%.1f", Nametags.dmgTotal));
        left.pill("dps", dt, "DPS", String.format("%.1f", Nametags.dps()));
        left.pill("crits", Config.get("crit") && Combat.hits > 0, "Crits", Combat.crits + " / " + Combat.hits);
        left.pill("combat", Config.get("combattimer") && Pvp.combatLeft() > 0, "Combat", String.format("%.0fs", Pvp.combatLeft()));
        left.pill("acc", Config.get("accuracy") && Pvp.swings > 0, "Accuracy", Math.min(100, Combat.hits * 100 / Math.max(1, Pvp.swings)) + "%");
        left.pill("streak", Config.get("streak"), "Streak", String.valueOf(Fx.streak));

        // справа сверху
        Stack right = new Stack(6f, true);
        on = Config.get("hud_cps");
        right.pill("cps", on, "CPS", String.valueOf(QuarryClient.cps()));
        on = Config.get("hud_combo");
        right.pill("combo", on, "Combo", "x" + Combat.combo);
        on = Config.get("hud_reach");
        right.pill("reach", on, "Reach", Combat.reach > 0 ? String.format("%.2f", Combat.reach) : "—");
        boolean cdOn = Config.get("hud_cooldowns");
        Item[] its = {Items.ENDER_PEARL, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.CHORUS_FRUIT, Items.SHIELD, Items.WIND_CHARGE};
        String[] nms = {"Pearls", "Apple", "G-Apple", "Chorus", "Shield", "Wind"};
        for (int i = 0; i < its.length; i++) {
            float cd = cdOn ? mc.player.getCooldowns().getCooldownPercent(new ItemStack(its[i]), 0f) : 0f;
            right.pill("cd_" + nms[i], cdOn && cd > 0f, nms[i], Math.round(cd * 100) + "%");
        }
        boolean itOn = Config.get("hud_items");
        int[] counts = new int[4];
        String[] names = {"Totems", "Apples", "Pearls", "Arrows"};
        if (itOn) {
            Inventory inv = mc.player.getInventory();
            int apples = inv.countItem(Items.GOLDEN_APPLE) + inv.countItem(Items.ENCHANTED_GOLDEN_APPLE);
            counts = new int[]{inv.countItem(Items.TOTEM_OF_UNDYING), apples, inv.countItem(Items.ENDER_PEARL), inv.countItem(Items.ARROW)};
        }
        for (int i = 0; i < counts.length; i++) {
            right.pill("it_" + names[i], itOn && counts[i] > 0, names[i], "x" + counts[i]);
        }
        arrayList(right.y + 4f);

        // цель под прицелом: карточка плавно выезжает, полоска здоровья плавно меняется
        LivingEntity t = Combat.target;
        boolean showT = Config.get("hud_target") && t != null && t.isAlive();
        float pt = sm("tgt").to(showT ? 1f : 0f, 12f);
        if (showT) {
            if (t.getId() != tgtId) {
                tgtId = t.getId();
                sm("hp").snap(Math.min(1f, t.getHealth() / Math.max(1f, t.getMaxHealth())));
            }
            tgtName = t.getName().getString();
            tgtDist = Math.sqrt(mc.player.distanceToSqr(t));
            tgtHp = t.getHealth();
            tgtMax = Math.max(1f, t.getMaxHealth());
            double[] tp = Nametags.pos(t);
            tgtX = tp[0];
            tgtY = tp[1];
            tgtZ = tp[2];
            tgtH = t.getBbHeight();
        }
        if (pt > 0.01f) {
            String hs = String.format("%.1f / %.0f", tgtHp, tgtMax);
            String ds = String.format("%.1f m", tgtDist);
            int w = Math.max(130, Math.max(Ui.w(tr, tgtName), Ui.w(tr, hs)) + Ui.w(tr, ds) + 34);
            double[] tf = Config.HUD_POS.get("tgt");
            int tx = tf != null ? (int) Math.round(tf[0]) : sw / 2 + 28 + Math.round((1f - pt) * 14f);
            int ty = tf != null ? (int) Math.round(tf[1]) : sh / 2 + 20;
            // режим «Follow»: карточка плавно едет рядом с целью на экране
            if (tf == null && Config.setting("hud_target", "mode") == 1) {
                float[] sp = Nametags.project(tgtX, tgtY + tgtH * 0.55, tgtZ, sw, sh);
                if (sp != null) {
                    Smooth fx = sm("tgt_x"), fy = sm("tgt_y");
                    if (pt < 0.2f) {
                        fx.snap(sp[0] + 38f);
                        fy.snap(sp[1] - 19f);
                    }
                    tx = Math.round(fx.to(sp[0] + 38f, 24f));
                    ty = Math.round(fy.to(sp[1] - 19f, 24f));
                }
            }
            float tsc = scaleOf("tgt");
            tx = clamp(tx, 0, sw - Math.round(w * tsc));
            ty = clamp(ty, 0, sh - Math.round(52 * tsc));
            hits.add(new Box("tgt", tx, ty, Math.round(w * tsc), Math.round(52 * tsc)));
            begin(tx, ty, tsc);
            float frac = sm("hp").to(Math.min(1f, tgtHp / tgtMax), 9f);
            int hc = frac > 0.5f ? 0xFF7CE08A : frac > 0.25f ? 0xFFFFC857 : 0xFFFF6B6B;
            Ui.GA = pt;
            card(tx, ty, w, 38, 10);
            Ui.rrect(ctx, tx + 6, ty + 8, 2, 8, 1, acc);
            Ui.draw(ctx, tr, tgtName, tx + 13, ty + 8, 0xFFFFFFFF, false);
            Ui.draw(ctx, tr, ds, tx + w - 10 - Ui.w(tr, ds), ty + 8, acc, false);
            Ui.rrect(ctx, tx + 10, ty + 22, w - 20, 8, 4, 0xFF262B3A);
            Ui.rrect(ctx, tx + 10, ty + 22, Math.max(4, Math.round((w - 20) * frac)), 8, 4, hc);
            Ui.draw(ctx, tr, hs, tx + 13, ty + 40, 0xFF9AA8B8, false);
            Ui.GA = 1f;
            end();
        }

        potions(ctx, mc, sh);

        // броня справа снизу
        int minPct = 100;
        double[] af = Config.HUD_POS.get("armor");
        int agx = af != null ? (int) Math.round(af[0]) : sw - 72;
        int agy = af != null ? (int) Math.round(af[1]) : sh - 114;
        float asc = scaleOf("armor");
        agx = clamp(agx, 0, sw - Math.round(66 * asc));
        agy = clamp(agy, 0, sh - Math.round(20 * asc));
        begin(agx, agy, asc);
        int slots = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack st = mc.player.getItemBySlot(slot);
            if (st.isEmpty() || !st.isDamageableItem()) continue;
            int pct = (st.getMaxDamage() - st.getDamageValue()) * 100 / Math.max(1, st.getMaxDamage());
            minPct = Math.min(minPct, pct);
            if (!Config.get("hud_armor")) continue;
            int sy = agy + 22 * slots;
            card(agx, sy, 66, 20, 8);
            ctx.renderItem(st, agx + 3, sy + 2);
            int col = pct > 50 ? 0xFF7CE08A : pct > 20 ? 0xFFFFC857 : 0xFFFF6B6B;
            Ui.draw(ctx, tr, pct + "%", agx + 25, sy + 3, col, false);
            if (Config.setting("hud_armor", "bars") == 1) {
                Ui.rrect(ctx, agx + 25, sy + 13, 34, 3, 1, 0x40FFFFFF);
                Ui.rrect(ctx, agx + 25, sy + 13, Math.max(2, 34 * pct / 100), 3, 1, col);
            }
            slots++;
        }
        end();
        if (slots > 0) hits.add(new Box("armor", agx, agy, Math.round(66 * asc), Math.round((22 * slots - 2) * asc)));
        float pw = sm("warn").to(Config.get("hud_warn") && minPct < 10 ? 1f : 0f, 12f);
        if (pw > 0.01f) {
            String s = "Armor is breaking!";
            int w = Ui.w(tr, s) + 18;
            int wy = 26 + Math.round(shift) - Math.round((1f - pw) * 8f);
            Ui.GA = pw;
            Ui.rrect(ctx, sw / 2 - w / 2, wy, w, 17, 8, 0xD0501418);
            Ui.draw(ctx, tr, s, sw / 2 - w / 2 + 9, wy + 5, 0xFFFF8A8A, false);
            Ui.GA = 1f;
        }

        int[] mb = Media.render(ctx, tr, sw, sh, acc, ACC2, sm("media"));
        if (mb != null) hits.add(new Box("media", mb[0], mb[1], mb[2], mb[3]));
        alerts(mc, ctx, sh);
        notice(ctx, sh);
        keystrokes(mc, sh);
        editOverlay();
        toasts();
    }

    private static List<String[]> potRows = new ArrayList<>();
    private static List<Integer> potCols = new ArrayList<>();

    /** Все эффекты зелий одной плашкой «Potions»: двигается целиком, цвет точки как у эффекта. */
    private static void potions(GuiGraphics ctx, Minecraft mc, int sh) {
        List<String[]> rows = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        if (Config.get("hud_effects")) {
            for (MobEffectInstance e : mc.player.getActiveEffects()) {
                if (Config.get("fullbright") && e.getEffect().equals(MobEffects.NIGHT_VISION)) continue;
                int secs = e.getDuration() / 20;
                String time = e.isInfiniteDuration() ? "\u221E" : String.format("%d:%02d", secs / 60, secs % 60);
                rows.add(new String[]{e.getEffect().value().getDisplayName().getString() + (e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : ""), time,
                        e.isInfiniteDuration() || secs >= 10 ? "0" : "1"});
                cols.add(0xFF000000 | e.getEffect().value().getColor());
            }
        }
        float p = sm("potions").to(!rows.isEmpty() ? 1f : 0f, 12f);
        if (!rows.isEmpty()) {
            potRows = rows;
            potCols = cols;
        }
        if (p <= 0.01f || potRows.isEmpty()) return;
        int w = 70;
        for (String[] r : potRows) w = Math.max(w, Ui.w(TR, r[0]) + Ui.w(TR, r[1]) + 44);
        int h = 24 + potRows.size() * 15;
        double[] f = Config.HUD_POS.get("potions");
        int x = f != null ? (int) Math.round(f[0]) : 6 - Math.round((1f - p) * 16f);
        int y = f != null ? (int) Math.round(f[1]) : sh / 2 - 30;
        float psc = scaleOf("potions");
        int pw = Math.round(w * psc), ph = Math.round(h * psc);
        x = clamp(x, 0, SW - pw);
        y = clamp(y, 0, SH - ph);
        hits.add(new Box("potions", x, y, pw, ph));
        begin(x, y, psc);
        Ui.GA = p;
        card(x, y, w, h, 10);
        Ui.rrect(G, x + 8, y + 7, 2, 8, 1, ACC);
        Ui.text(G, TR, "Potions", x + 15, y + 6, ACC, 1f, true, false);
        for (int i = 0; i < potRows.size(); i++) {
            String[] r = potRows.get(i);
            int ry = y + 22 + i * 15;
            Ui.rrect(G, x + 9, ry + 3, 6, 6, 3, potCols.get(i));
            Ui.draw(G, TR, r[0], x + 20, ry + 1, 0xFFFFFFFF, false);
            Ui.draw(G, TR, r[1], x + w - 9 - Ui.w(TR, r[1]), ry + 1, r[2].equals("1") ? 0xFFFF8A8A : Ui.DIM, false);
        }
        Ui.GA = 1f;
        end();
    }

    private static void notice(GuiGraphics ctx, int sh) {
        long age = System.currentTimeMillis() - noticeAt;
        float p = age < 1300 ? Math.min(1f, age / 120f) * (age > 1000 ? 1f - (age - 1000) / 300f : 1f) : 0f;
        if (p <= 0.01f || noticeText.isEmpty()) return;
        int w = Ui.w(TR, noticeText) + 22;
        Ui.GA = p;
        card(SW / 2 - w / 2, sh / 2 + 26, w, 19, 9);
        Ui.draw(ctx, TR, noticeText, SW / 2 - w / 2 + 11, sh / 2 + 32, 0xFFFFFFFF, false);
        Ui.GA = 1f;
    }

    /** Полезные предупреждения: инструмент ломается, нет тотема при низком здоровье, голод. */
    private static void alerts(Minecraft mc, GuiGraphics ctx, int sh) {
        String a = null;
        if (Config.get("alerts")) {
            ItemStack hand = mc.player.getMainHandItem();
            if (Config.setting("alerts", "tool") == 1 && !hand.isEmpty() && hand.isDamageableItem()
                    && (hand.getMaxDamage() - hand.getDamageValue()) * 100 / Math.max(1, hand.getMaxDamage()) < 8) {
                a = "Tool is about to break";
            } else if (Config.setting("alerts", "totem") == 1 && mc.player.getHealth() <= 8f
                    && mc.player.getInventory().countItem(Items.TOTEM_OF_UNDYING) == 0) {
                a = "No totem!";
            } else if (Config.setting("alerts", "food") == 1 && mc.player.getFoodData().getFoodLevel() <= 6) {
                a = "Low food";
            } else if (Config.setting("alerts", "ping") == 1 && Info.ping(mc) > 250) {
                a = "High ping  " + Info.ping(mc) + " ms";
            }
        }
        if (a != null) lastAlert = a;
        float p = sm("alert").to(a != null ? 1f : 0f, 10f);
        if (p <= 0.01f || lastAlert.isEmpty()) return;
        float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 180.0);
        int w = Ui.w(TR, lastAlert) + 26;
        int x = SW / 2 - w / 2, y = 52 + Math.round(shift) - Math.round((1f - p) * 10f);
        Ui.GA = p;
        Ui.rrect(ctx, x, y, w, 19, 9, 0xD0501418);
        Ui.rrect(ctx, x + 8, y + 7, 5, 5, 2, Ui.lerp(0xFFFF6B6B, 0xFFFFB0B0, pulse));
        Ui.draw(ctx, TR, lastAlert, x + 18, y + 6, 0xFFFF9A9A, false);
        Ui.GA = 1f;
    }

    /** Клавиши WASD, мышь и пробел: при нажатии плавно заливаются цветом темы. */
    private static void keystrokes(Minecraft mc, int sh) {
        float p = sm("keys").to(Config.get("hud_keys") ? 1f : 0f, 12f);
        if (p <= 0.01f) return;
        boolean extra = Config.setting("hud_keys", "extra") == 1;
        int kh = extra ? 86 : 46;
        double[] kf = Config.HUD_POS.get("keys");
        int bx = kf != null ? (int) Math.round(kf[0]) : 8 - Math.round((1f - p) * 24f);
        int by = kf != null ? (int) Math.round(kf[1]) : sh - 24 - kh;
        float ksc = scaleOf("keys");
        bx = clamp(bx, 0, SW - Math.round(70 * ksc));
        by = clamp(by, 0, sh - Math.round(kh * ksc));
        hits.add(new Box("keys", bx, by, Math.round(70 * ksc), Math.round(kh * ksc)));
        begin(bx, by, ksc);
        Ui.GA = p;
        key("W", "W", bx + 24, by, 22, 22, mc.options.keyUp.isDown());
        key("A", "A", bx, by + 24, 22, 22, mc.options.keyLeft.isDown());
        key("S", "S", bx + 24, by + 24, 22, 22, mc.options.keyDown.isDown());
        key("D", "D", bx + 48, by + 24, 22, 22, mc.options.keyRight.isDown());
        if (extra) {
            key("LMB", "LMB", bx, by + 48, 34, 22, mc.options.keyAttack.isDown());
            key("RMB", "RMB", bx + 36, by + 48, 34, 22, mc.options.keyUse.isDown());
            key("SPC", "", bx, by + 72, 70, 14, mc.options.keyJump.isDown());
        }
        Ui.GA = 1f;
        end();
    }

    private static void key(String id, String s, int x, int y, int w, int h, boolean down) {
        float p = sm("k_" + id).to(down ? 1f : 0f, 26f);
        Ui.rrect(G, x, y, w, h, 7, Ui.lerp(BG, ACC, p));
        int tc = Ui.lerp(0xFFFFFFFF, 0xFF04232B, p);
        if (s.isEmpty()) {
            Ui.rrect(G, x + w / 2 - 12, y + h / 2 - 1, 24, 2, 1, tc);
        } else {
            Ui.draw(G, TR, s, x + w / 2 - Ui.w(TR, s) / 2, y + h / 2 - 4, tc, false);
        }
    }

    /** Список включённых функций справа: появляются и исчезают плавно, цвет переливается между цветами темы. */
    private static void arrayList(float startY) {
        boolean master = Config.get("hud_arraylist");
        boolean grad = Config.setting("hud_arraylist", "gradient") == 1;
        boolean bg = Config.setting("hud_arraylist", "bg") == 1;
        List<String[]> mods = new ArrayList<>();
        for (String[] f : Config.FEATURES) {
            if (!f[0].equals("Interface")) mods.add(f);
        }
        mods.sort((a, b) -> Ui.w(TR, b[2]) - Ui.w(TR, a[2]));
        double[] lf = Config.HUD_POS.get("al");
        int rightEdge = lf != null ? clamp((int) Math.round(lf[0]), 40, SW) : SW - 4;
        float y = lf != null ? clamp((int) Math.round(lf[1]), 0, SH - 16) : startY;
        float topY = y;
        int minX = rightEdge;
        int i = 0;
        double time = System.currentTimeMillis() / 1000.0;
        for (String[] f : mods) {
            float p = sm("al_" + f[1]).to(master && Config.get(f[1]) ? 1f : 0f, 12f);
            if (p <= 0.01f) continue;
            int tw = Ui.w(TR, f[2]);
            int w = tw + 16;
            int px = rightEdge - w + Math.round((1f - p) * (w + 6));
            int py = Math.round(y);
            minX = Math.min(minX, rightEdge - w);
            float u = grad ? (float) (0.5 + 0.5 * Math.sin(time * 1.3 + i * 0.55)) : 0f;
            int col = Ui.lerp(ACC, ACC2, u);
            Ui.GA = p;
            if (bg) Ui.rrect(G, px, py, w, 14, 6, BG);
            Ui.draw(G, TR, f[2], px + 7, py + 3, col, false);
            Ui.rrect(G, px + w - 4, py + 3, 2, 8, 1, col);
            Ui.GA = 1f;
            y += 16f * p;
            i++;
        }
        if (i > 0) hits.add(new Box("al", minX, Math.round(topY), rightEdge - minX, Math.max(14, Math.round(y - topY) - 2)));
    }

    /** Следим за переключателями функций и показываем уведомления. */
    private static void pollToggles() {
        boolean first = PREV.isEmpty();
        boolean notify = Config.get("hud_notify");
        for (String[] f : Config.FEATURES) {
            boolean now = Config.get(f[1]);
            Boolean was = PREV.put(f[1], now);
            if (!first && was != null && was != now && notify && !f[1].equals("hud_notify")) {
                TOASTS.add(new Toast(f[2], now, System.currentTimeMillis()));
            }
        }
        while (TOASTS.size() > 4) TOASTS.remove(0);
    }

    private static void toasts() {
        long now = System.currentTimeMillis();
        TOASTS.removeIf(t -> now - t.at() > 2300);
        float y = 28f + shift;
        for (Toast t : TOASTS) {
            long age = now - t.at();
            float in = Math.min(1f, age / 220f);
            float out = age > 1900 ? Math.max(0f, 1f - (age - 1900) / 400f) : 1f;
            float p = (1f - (1f - in) * (1f - in)) * out;
            String val = t.on() ? "Enabled" : "Disabled";
            int vcol = t.on() ? 0xFF7CE08A : 0xFFFF8A8A;
            int w = Ui.w(TR, t.name()) + Ui.w(TR, val) + 38;
            int px = SW / 2 - w / 2;
            int py = Math.round(y) - Math.round((1f - in) * 8f);
            Ui.GA = p;
            card(px, py, w, 19, 9);
            Ui.rrect(G, px + 7, py + 7, 5, 5, 2, vcol);
            Ui.draw(G, TR, t.name(), px + 18, py + 6, 0xFFFFFFFF, false);
            Ui.draw(G, TR, val, px + 18 + Ui.w(TR, t.name()) + 8, py + 6, vcol, false);
            Ui.GA = 1f;
            y += 23f * p;
        }
    }
}
