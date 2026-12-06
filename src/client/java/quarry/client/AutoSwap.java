package quarry.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * Auto Swap: по клавише меняет предмет в левой руке с предметом из выбранного слота хотбара
 * (тотем и сфера и т.д.), а когда тотем лопнул, сам кладёт в левую руку новый.
 * Использует обычный клик «поменять с левой рукой», как если бы вы сделали это вручную.
 */
public class AutoSwap {
    private static final int[] KEYS = {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_C,
            GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_B};
    private static boolean wasDown = false, hadTotem = false;
    private static long last = 0;

    public static void tick(Minecraft mc) {
        if (!Config.get("autoswap") || mc.player == null || mc.gameMode == null || mc.screen != null) {
            wasDown = false;
            hadTotem = false;
            return;
        }
        long now = System.currentTimeMillis();
        int delay = Config.setting("autoswap", "delay");
        boolean down = GLFW.glfwGetKey(mc.getWindow().getWindow(), KEYS[Config.setting("autoswap", "key") % KEYS.length]) == GLFW.GLFW_PRESS;
        if (down && !wasDown && now - last >= delay) {
            swap(mc, 36 + Config.setting("autoswap", "slot") - 1);
            last = now;
        }
        wasDown = down;

        boolean totem = mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (Config.setting("autoswap", "refill") == 1 && hadTotem && !totem && now - last >= delay) {
            int slot = findTotem(mc);
            if (slot >= 0) {
                swap(mc, slot);
                last = now;
            }
        }
        hadTotem = mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
    }

    /** Номер слота в меню инвентаря: хотбар 36-44, основной инвентарь 9-35. */
    private static int findTotem(Minecraft mc) {
        Inventory inv = mc.player.getInventory();
        for (int i = 9; i < 36; i++) if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) return i;
        for (int i = 0; i < 9; i++) if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) return 36 + i;
        return -1;
    }

    private static void swap(Minecraft mc, int menuSlot) {
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, menuSlot, 40, ClickType.SWAP, mc.player);
    }
}
