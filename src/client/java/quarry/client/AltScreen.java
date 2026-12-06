package quarry.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Менеджер аккаунтов: добавьте ник, нажмите Use, и можно заходить на сервер уже под ним. */
public class AltScreen extends Screen {
    private final Screen parent;
    private String input = "";
    private String msg = "";
    private final long born = System.currentTimeMillis();
    private final List<int[]> rects = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();

    public AltScreen(Screen parent) {
        super(Component.literal("Accounts"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
    }

    private void hit(int x, int y, int w, int h, Runnable r) {
        rects.add(new int[]{x, y, w, h});
        acts.add(r);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        Minecraft mc = Minecraft.getInstance();
        rects.clear();
        acts.clear();
        float t = Math.min(1f, (System.currentTimeMillis() - born) / 220f);
        float e = 1f - (1f - t) * (1f - t) * (1f - t);
        Ui.GA = e;
        int acc = Config.accent();
        g.fill(0, 0, width, height, ((int) (0xB0 * e) << 24));

        List<String> names = Alts.list();
        int rows = Math.min(8, names.size());
        int w = 300, h = 124 + Math.max(1, rows) * 24;
        int x = width / 2 - w / 2, y = height / 2 - h / 2 + Math.round((1f - e) * 12f);
        Ui.shadow(g, x, y, w, h, 14);
        Ui.panel(g, x, y, w, h, 14, 0xF0141018, 0x40FFFFFF);
        Ui.text(g, font, "Accounts", x + 18, y + 14, 0xFFFFFFFF, 1.4f, true, false);
        Ui.draw(g, font, "Playing as  " + mc.getUser().getName(), x + 18, y + 36, acc, false);

        // поле ввода и кнопки
        Ui.rrect(g, x + 18, y + 54, w - 36 - 120, 24, 12, 0xFF1E1822);
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        Ui.draw(g, font, input.isEmpty() ? "Nickname" : input + (caret ? "|" : ""), x + 30, y + 61, input.isEmpty() ? Ui.OFF : 0xFFFFFFFF, false);
        int bx = x + w - 18 - 112;
        Ui.rrect(g, bx, y + 54, 54, 24, 12, (acc & 0x00FFFFFF) | 0xE0000000);
        Ui.draw(g, font, "Add", bx + 27 - Ui.w(font, "Add") / 2, y + 61, 0xFF0B1116, false);
        hit(bx, y + 54, 54, 24, this::addInput);
        Ui.rrect(g, bx + 58, y + 54, 54, 24, 12, 0xFF2A2230);
        Ui.draw(g, font, "Random", bx + 58 + 27 - Ui.w(font, "Random") / 2, y + 61, 0xFFFFFFFF, false);
        hit(bx + 58, y + 54, 54, 24, () -> input = Alts.random());

        // список
        if (names.isEmpty()) Ui.draw(g, font, "No accounts yet", x + 18, y + 94, Ui.DIM, false);
        for (int i = 0; i < rows; i++) {
            String n = names.get(i);
            int ry = y + 88 + i * 24;
            boolean cur = n.equals(mc.getUser().getName());
            Ui.rrect(g, x + 18, ry, w - 36, 20, 10, cur ? (acc & 0x00FFFFFF) | 0x38000000 : 0xFF1E1822);
            Ui.draw(g, font, n, x + 30, ry + 6, 0xFFFFFFFF, false);
            int ux = x + w - 18 - 84;
            Ui.rrect(g, ux, ry + 2, 44, 16, 8, 0xFF2E2536);
            Ui.draw(g, font, "Use", ux + 22 - Ui.w(font, "Use") / 2, ry + 6, acc, false);
            hit(ux, ry + 2, 44, 16, () -> msg = Alts.use(mc, n) ? "Now playing as " + n : "Could not switch the account");
            Ui.rrect(g, ux + 48, ry + 2, 30, 16, 8, 0xFF2E2536);
            Ui.draw(g, font, "\u00D7", ux + 63 - Ui.w(font, "\u00D7") / 2, ry + 6, 0xFFFF8A8A, false);
            hit(ux + 48, ry + 2, 30, 16, () -> Alts.remove(n));
        }
        Ui.draw(g, font, msg.isEmpty() ? "Works on servers without license check. Esc to go back." : msg, x + 18, y + h - 22, msg.isEmpty() ? Ui.OFF : 0xFF7CE08A, false);
        Ui.GA = 1f;
    }

    private void addInput() {
        if (input.length() >= 3) {
            Alts.add(input);
            input = "";
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < rects.size(); i++) {
            int[] r = rects.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                acts.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (input.length() < 16 && (Character.isLetterOrDigit(c) || c == '_') && c < 128) {
            input += c;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            Minecraft.getInstance().setScreen(parent);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER) {
            addInput();
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE && !input.isEmpty()) {
            input = input.substring(0, input.length() - 1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
