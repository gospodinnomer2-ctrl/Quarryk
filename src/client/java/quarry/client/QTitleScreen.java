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

/** Своё главное меню: тёмное небо с северным сиянием, большие часы, дата и круглые кнопки. */
public class QTitleScreen extends Screen {
    private static final String[] NAMES = {"Singleplayer", "Multiplayer", "Settings", "Language", "Quit"};
    private static final String[] ICONS = {"person", "people", "gear", "globe", "power"};
    private final Smooth[] hov = new Smooth[5];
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

    private int buttonWidth() {
        return Math.max(88, Math.min(116, (width - 64 - (NAMES.length - 1) * 10) / NAMES.length));
    }

    private int bx(int i) {
        int bw = buttonWidth();
        int total = NAMES.length * bw + (NAMES.length - 1) * 10;
        return width / 2 - total / 2 + i * (bw + 10);
    }

    private int by() {
        return height / 2 + 18;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        Minecraft mc = Minecraft.getInstance();
        int acc = Config.accent(), acc2 = Config.accent2();
        double t = (System.currentTimeMillis() - born) / 1000.0;
        float in = (float) Math.min(1.0, t / 0.6);
        Ui.GA = in;

        g.fillGradient(0, 0, width, height, 0xFF070B16, 0xFF101A2C);
        // Мягкие движущиеся цветовые поля под меню.
        for (int i = 0; i < 4; i++) {
            float cy = height * (0.22f + i * 0.16f) + (float) Math.sin(t * 0.24 + i * 1.7) * 30f;
            int c = (i % 2 == 0 ? acc : acc2) & 0x00FFFFFF;
            int alpha = 18 + (int) (10 * (0.5 + 0.5 * Math.sin(t * 0.45 + i)));
            g.fillGradient(0, (int) cy - 34, width, (int) cy + 34, (alpha << 24) | c, 0x00000000);
        }
        // северное сияние: три мягкие полосы, плавно плывущие вверх и вниз
        for (int i = 0; i < 3; i++) {
            int c = i == 1 ? acc2 : acc;
            float cy = height * (0.28f + 0.16f * i) + (float) Math.sin(t * 0.35 + i * 2.1) * 22f;
            int hh = 64 + i * 10;
            int tint = c & 0x00FFFFFF;
            g.fillGradient(0, (int) cy - hh, width, (int) cy, tint, tint | 0x30000000);
            g.fillGradient(0, (int) cy, width, (int) cy + hh, tint | 0x30000000, tint);
        }
        // звёзды
        for (int i = 0; i < 70; i++) {
            double sx = Math.abs(Math.sin(i * 12.9898) * 43758.5453) % 1.0, sy = Math.abs(Math.sin(i * 78.233) * 12543.123) % 1.0;
            int a = (int) (60 + 90 * (0.5 + 0.5 * Math.sin(t * (0.6 + (i % 5) * 0.3) + i)));
            Ui.fill(g, (int) (sx * width), (int) (sy * height * 0.8), (int) (sx * width) + 1, (int) (sy * height * 0.8) + 1, (a << 24) | 0xFFFFFF);
        }

        // часы и дата
        if (Config.setting("mainmenu", "clock") == 1) {
            String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
            float sc = 4.2f;
            int cw = Math.round(Ui.width(font, clock, true) * sc);
            Ui.text(g, font, clock, width / 2 - cw / 2, height / 2 - 62, 0xFFFFFFFF, sc, true, false);
            String date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()));
            date = date.isEmpty() ? date : Character.toUpperCase(date.charAt(0)) + date.substring(1);
            Ui.draw(g, font, date, width / 2 - Ui.w(font, date) / 2, height / 2 - 78, Ui.DIM, false);
        }

        // Заголовок и широкие округлые кнопки с плавным наведением.
        String title = "QUARRY";
        float titleScale = 2.2f;
        int titleW = Math.round(Ui.width(font, title, true) * titleScale);
        Ui.text(g, font, title, width / 2 - titleW / 2, height / 2 - 118, 0xFFFFFFFF, titleScale, true, false);
        String sub = "VISUAL CLIENT";
        Ui.draw(g, font, sub, width / 2 - Ui.w(font, sub) / 2, height / 2 - 88, Ui.lerp(acc, acc2, 0.5f), false);
        for (int i = 0; i < NAMES.length; i++) {
            int x = bx(i), y = by(), bw = buttonWidth();
            boolean over = mx >= x && mx < x + bw && my >= y && my < y + 42;
            float h = hov[i].to(over ? 1f : 0f, 12f);
            int off = -Math.round(h * 2f);
            int fill = Ui.lerp(0xB0182030, (acc & 0x00FFFFFF) | 0xD0202B3D, h);
            Ui.panel(g, x, y + off, bw, 42, 14, fill, Ui.lerp(0x503C506A, acc, h));
            Ui.glyph(g, ICONS[i], x + 11, y + 13 + off, 16, Ui.lerp(0xFFB9C5D8, 0xFFFFFFFF, h));
            String label = NAMES[i];
            float labelScale = bw < 98 ? 0.82f : 0.9f;
            Ui.text(g, font, label, x + 32, y + 16 + off, Ui.lerp(0xFFD0D8E6, 0xFFFFFFFF, h), labelScale, h > 0.5f, false);
        }

        // ник и метка клиента внизу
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
        for (int i = 0; i < NAMES.length; i++) {
            int x = bx(i), y = by();
            if (mx >= x && mx < x + buttonWidth() && my >= y && my < y + 42) {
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
