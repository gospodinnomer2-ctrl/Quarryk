package quarry.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWScrollCallback;

/**
 * Колесо мыши: в чате меняет размер рук, а в игре при зажатой клавише (Alt, Ctrl или Shift)
 * меняет выбранную функцию. Обычная прокрутка (смена слота) не затрагивается.
 */
public class Wheel {
    private static boolean installed = false;

    public static void tick(Minecraft mc) {
        if (installed || mc.getWindow() == null) return;
        installed = true;
        final GLFWScrollCallback[] prev = new GLFWScrollCallback[1];
        prev[0] = GLFW.glfwSetScrollCallback(mc.getWindow().getWindow(), (w, x, y) -> {
            boolean used = false;
            try {
                used = handle(mc, y);
            } catch (Exception ignored) {
                // любая ошибка: отдаём прокрутку игре как обычно
            }
            if (!used && prev[0] != null) prev[0].invoke(w, x, y);
        });
    }

    private static boolean handle(Minecraft mc, double dy) {
        if (dy == 0 || mc.player == null) return false;
        int dir = dy > 0 ? 1 : -1;
        if (mc.screen instanceof ChatScreen) {
            double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / (double) mc.getWindow().getScreenWidth();
            double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / (double) mc.getWindow().getScreenHeight();
            if (Hud.scaleAt(mx, my, dir)) return true;
            if (Config.get("hands")) {
                long win = mc.getWindow().getWindow();
                boolean shift = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                        || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
                change("hands", shift ? "oscale" : "scale", 50, 150, 5 * dir, shift ? "Off hand size" : "Main hand size");
                return true;
            }
        }
        if (mc.screen == null && Config.get("wheelbind")) {
            long win = mc.getWindow().getWindow();
            int k = Config.setting("wheelbind", "key");
            int key1 = k == 0 ? GLFW.GLFW_KEY_LEFT_ALT : k == 1 ? GLFW.GLFW_KEY_LEFT_CONTROL : GLFW.GLFW_KEY_LEFT_SHIFT;
            if (GLFW.glfwGetKey(win, key1) != GLFW.GLFW_PRESS) return false;
            switch (Config.setting("wheelbind", "action")) {
                case 0 -> change("hands", "scale", 50, 150, 5 * dir, "Hands size");
                case 1 -> change("zoom", "fov", 30, 60, 2 * dir, "Zoom FOV");
                case 2 -> change("crosshair", "size", 2, 20, dir, "Crosshair size");
                default -> change("target_esp", "size", 5, 20, dir, "ESP size");
            }
            return true;
        }
        return false;
    }

    private static void change(String feature, String key, int min, int max, int step, String label) {
        int v = Math.max(min, Math.min(max, Config.setting(feature, key) + step));
        Config.setSettingQuiet(feature, key, v);
        Config.save();
        Hud.notice(label + "  " + v);
    }
}
