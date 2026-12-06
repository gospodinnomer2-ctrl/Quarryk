package quarry.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Своё главное меню: ночное небо на фоне, большие часы, дата и круглые кнопки с плавными анимациями. */
public class QTitleScreen extends Screen {
    private static final String[] NAMES = {"Singleplayer", "Multiplayer", "Settings", "Language", "Quit"};
    private static final String[] ICONS = {"person", "people", "gear", "globe", "power"};
    private static final int B = 40, GAP = 14;
    private final Smooth[] hov = new Smooth[5];
    private final Smooth px = new Smooth(), py = new Smooth(), accHov = new Smooth();
    private final long born = System.currentTimeMillis();

    public QTitleScreen() {
        super(Component.literal("Quarry"));
        for (int i = 0; i < hov.length; i++) hov[i] = new Smooth();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
    }

    private int bx(int i) {
        int total = NAMES.length * B + (NAMES.length - 1) * GAP;
        return width / 2 - total / 2 + i * (B + GAP);
    }

    private int by() {
        return height / 2 + 16;
    }

    private static float ease(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return 1f - (1f - x) * (1f - x) * (1f - x);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        Minecraft mc = Minecraft.getInstance();
        int acc = Config.accent(), acc2 = Config.accent2();
        float t = (System.currentTimeMillis() - born) / 1000f;

        // фон: картинка медленно «дышит» и чуть двигается за мышкой
        float zoom = 1.05f + 0.02f * (float) Math.sin(t * 0.25);
        float ox = px.to((mx - width / 2f) * -0.012f, 4f), oy = py.to((my - height / 2f) * -0.012f, 4f);
        g.pose().pushPose();
        g.pose().translate(width / 2f + ox, height / 2f + oy, 0f);
        g.pose().scale(zoom, zoom, 1f);
        g.pose().translate(-width / 2f, -height / 2f, 0f);
        Wallpaper.draw(g, width, height);
        g.pose().popPose();
        // затемнение по краям и сверху, чтобы текст читался
        g.fillGradient(0, 0, width, height / 3, 0x90000000, 0x00000000);
        g.fillGradient(0, height * 2 / 3, width, height, 0x00000000, 0xA0000000);
        // плавный вход: чёрный экран быстро светлеет
        int veil = (int) ((1f - ease(t / 0.7f)) * 255);
        if (veil > 0) g.fill(0, 0, width, height, veil << 24);

        // часы и дата
        float cin = ease((t - 0.15f) / 0.6f);
        if (Config.setting("mainmenu", "clock") == 1 && cin > 0.01f) {
            Ui.GA = cin;
            String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
            float sc = 4.4f;
            int cw = Math.round(Ui.width(font, clock, true) * sc);
            int cy = height / 2 - 64 + Math.round((1f - cin) * 14f);
            Ui.text(g, font, clock, width / 2 - cw / 2, cy, 0xFFFFFFFF, sc, true, false);
            String date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()));
            date = date.isEmpty() ? date : Character.toUpperCase(date.charAt(0)) + date.substring(1);
            Ui.draw(g, font, date, width / 2 - Ui.w(font, date) / 2, cy - 16, Ui.DIM, false);
            Ui.GA = 1f;
        }

        // круглые кнопки: выезжают по очереди, при наведении плавно растут и светятся
        int hover = -1;
        for (int i = 0; i < NAMES.length; i++) {
            float in = ease((t - 0.35f - i * 0.08f) / 0.45f);
            if (in <= 0.01f) continue;
            int x = bx(i), y = by() + Math.round((1f - in) * 18f);
            boolean over = in > 0.9f && mx >= x && mx < x + B && my >= by() && my < by() + B;
            if (over) hover = i;
            float h = hov[i].to(over ? 1f : 0f, 14f);
            Ui.GA = in;
            if (h > 0.02f) Ui.rrectLow(g, x - 4, y - 4, B + 8, B + 8, (B + 8) / 2, (acc & 0x00FFFFFF) | ((int) (h * 70) << 24));
            g.pose().pushPose();
            float s = 1f + 0.1f * h;
            g.pose().translate(x + B / 2f, y + B / 2f, 0f);
            g.pose().scale(s, s, 1f);
            g.pose().translate(-B / 2f, -B / 2f, 0f);
            Ui.rrect(g, 0, 0, B, B, B / 2, Ui.lerp(0x58101420, (acc & 0x00FFFFFF) | 0xC8000000, h));
            Ui.rrect(g, 0, 0, B, 1, 0, 0x00000000);
            Ui.glyph(g, ICONS[i], (B - 20) / 2, (B - 20) / 2, 20, Ui.lerp(0xFFE8EAF2, 0xFFFFFFFF, h));
            g.pose().popPose();
            Ui.GA = 1f;
        }
        if (hover >= 0) {
            String n = NAMES[hover];
            Ui.draw(g, font, n, width / 2 - Ui.w(font, n) / 2, by() + B + 14, 0xFFFFFFFF, false);
        }

        // кнопка Accounts (Alt Manager) в правом нижнем углу
        if (Config.get("alts") && cin > 0.01f) {
            Ui.GA = cin;
            boolean ov = mx >= width - 100 && mx < width - 10 && my >= height - 32 && my < height - 12;
            float ah = accHov.to(ov ? 1f : 0f, 14f);
            Ui.rrect(g, width - 100, height - 32, 90, 20, 10, Ui.lerp(0x58101420, (acc & 0x00FFFFFF) | 0xB0000000, ah));
            Ui.draw(g, font, "Accounts", width - 55 - Ui.w(font, "Accounts") / 2, height - 26, 0xFFFFFFFF, false);
            Ui.GA = 1f;
        }

        // ник и метка клиента внизу
        float fin = ease((t - 0.7f) / 0.5f);
        Ui.GA = fin;
        String user = mc.getUser().getName();
        Ui.draw(g, font, user, width / 2 - Ui.w(font, user) / 2, height - 22, Ui.DIM, false);
        String brand = "Quarry  v" + Config.VERSION;
        for (int i = 0; i < brand.length(); i++) {
            Ui.draw(g, font, brand.substring(i, i + 1), 10 + Ui.w(font, brand.substring(0, i)), height - 18,
                    Ui.lerp(acc, acc2, Math.min(1f, i / 5f)), false);
        }
        Ui.GA = 1f;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Minecraft mc = Minecraft.getInstance();
        if (Config.get("alts") && mx >= width - 100 && mx < width - 10 && my >= height - 32 && my < height - 12) {
            mc.setScreen(new AltScreen(this));
            return true;
        }
        for (int i = 0; i < NAMES.length; i++) {
            int x = bx(i), y = by();
            if (mx >= x && mx < x + B && my >= y && my < y + B) {
                switch (i) {
                    case 0 -> mc.setScreen(new SelectWorldScreen(this));
                    case 1 -> mc.setScreen(new JoinMultiplayerScreen(this));
                    case 2 -> mc.setScreen(new OptionsScreen(this, mc.options));
                    case 3 -> mc.setScreen(new LanguageSelectScreen(this, mc.options, mc.getLanguageManager()));
                    default -> mc.stop();
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
