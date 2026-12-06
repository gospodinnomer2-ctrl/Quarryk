package quarry.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;
import quarry.client.mixin.UserAccessor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Список ников для быстрой смены аккаунта. Подходит для серверов без проверки лицензии (аккаунт «офлайн»). */
public class Alts {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("quarry_alts.txt");
    private static final List<String> NAMES = new ArrayList<>();
    private static boolean loaded = false;

    public static List<String> list() {
        if (!loaded) {
            loaded = true;
            try {
                if (Files.exists(FILE)) for (String l : Files.readAllLines(FILE)) if (!l.isBlank()) NAMES.add(l.trim());
            } catch (Exception ignored) {
            }
        }
        return NAMES;
    }

    private static void save() {
        try {
            Files.write(FILE, NAMES);
        } catch (Exception ignored) {
        }
    }

    public static void add(String name) {
        if (name.length() < 3 || list().contains(name)) return;
        NAMES.add(name);
        save();
    }

    public static void remove(String name) {
        list().remove(name);
        save();
    }

    public static String random() {
        String[] a = {"Nova", "Frost", "Ember", "Pixel", "Ghost", "Storm", "Lunar", "Vortex", "Blaze", "Shadow"};
        String[] b = {"Fox", "Wolf", "Hawk", "Rider", "Knight", "Spirit", "Hunter", "Raven", "Tiger", "Drift"};
        return a[(int) (Math.random() * a.length)] + b[(int) (Math.random() * b.length)] + (int) (Math.random() * 100);
    }

    /** Меняет текущий аккаунт на офлайн-аккаунт с этим ником. Возвращает false, если не получилось. */
    public static boolean use(Minecraft mc, String name) {
        try {
            User u = new User(name, UUIDUtil.createOfflinePlayerUUID(name), "0", Optional.empty(), Optional.empty(), User.Type.LEGACY);
            ((UserAccessor) mc).quarry$setUser(u);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
