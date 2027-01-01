package villagerrng;

import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerMerchant;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.CPacketClickWindow;
import net.minecraft.network.play.client.CPacketCloseWindow;
import net.minecraft.network.play.client.CPacketCustomPayload;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

/** Client-side game actions. Must be called on the client thread. */
public final class Game {
    private Game() {
    }

    static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    static EntityPlayerSP player() {
        return mc().player;
    }

    static EntityVillager nearestVillager() {
        Minecraft mc = mc();
        if (mc.world == null || mc.player == null) return null;
        EntityVillager best = null;
        double bestDist = 16.0 * 16.0;
        for (Entity e : mc.world.loadedEntityList) {
            if (!(e instanceof EntityVillager)) continue;
            double d = e.getDistanceSq(mc.player);
            if (d < bestDist) {
                bestDist = d;
                best = (EntityVillager) e;
            }
        }
        return best;
    }

    static boolean otherVillagerNear(EntityVillager v, double r) {
        if (mc().world == null) return false;
        for (Entity e : mc().world.loadedEntityList) {
            if (e instanceof EntityVillager && e != v && e.getDistance(v) <= r) return true;
        }
        return false;
    }

    static double[] position(Entity e) {
        return new double[]{e.posX, e.posY, e.posZ};
    }

    static double distance(Entity a, Entity b) {
        return a.getDistance(b);
    }

    static int profession(EntityVillager v) {
        return v.getProfession();
    }

    static long worldTime() {
        return mc().world == null ? -1L : mc().world.getWorldTime();
    }

    static boolean hasSkyLight() {
        return mc().world != null && mc().world.provider != null && mc().world.provider.hasSkyLight();
    }

    static boolean isRaining() {
        return mc().world != null && mc().world.isRaining();
    }

    static boolean tradeOpen() {
        return mc().currentScreen instanceof GuiMerchant;
    }

    static boolean isSingleplayer() {
        return mc().isSingleplayer();
    }

    /** Tab list ping in ms, or -1 if unknown. */
    static int ping() {
        Minecraft mc = mc();
        if (mc.getConnection() == null || mc.player == null) return -1;
        net.minecraft.client.network.NetworkPlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUniqueID());
        return info == null ? -1 : info.getResponseTime();
    }

    static Container container() {
        return player().openContainer;
    }

    static int window() {
        return container().windowId;
    }

    static void click(int slot) {
        PlayerControllerMP pc = mc().playerController;
        pc.windowClick(window(), slot, 0, ClickType.PICKUP, player());
    }

    /**
     * Runs the client side of a click and builds the packet (without sending it).
     * Must be called on the client thread.
     */
    static CPacketClickWindow prepareClick(int slot) {
        Container c = container();
        short id = c.getNextTransactionID(player().inventory);
        ItemStack r = c.slotClick(slot, 0, ClickType.PICKUP, player());
        return new CPacketClickWindow(window(), slot, 0, ClickType.PICKUP, r, id);
    }

    /** Sends a packet to the server. Safe from any thread. */
    static void send(Packet<?> p) {
        if (mc().getConnection() != null) mc().getConnection().sendPacket(p);
    }

    static CPacketCloseWindow closePacket() {
        return new CPacketCloseWindow(window());
    }

    /** Closes the trade GUI on the client without sending a close packet. */
    static void closeLocal() {
        EntityPlayerSP p = player();
        p.inventory.setItemStack(ItemStack.EMPTY);
        p.openContainer.onContainerClosed(p);
        p.openContainer = p.inventoryContainer;
        mc().displayGuiScreen(null);
    }

    static boolean biomeCanRain() {
        if (mc().world == null || mc().player == null || mc().world.provider == null) return true;
        net.minecraft.world.biome.Biome b = mc().world.getBiome(new BlockPos(mc().player));
        return b == null || b.canRain();
    }

    static boolean dayCycle() {
        if (mc().world == null || mc().world.getGameRules() == null) return true;
        return mc().world.getGameRules().getBoolean("doDaylightCycle");
    }

    static void selectOffer(int index) {
        Container c = container();
        if (c instanceof ContainerMerchant) {
            ((ContainerMerchant) c).setCurrentRecipeIndex(index);
        }
        if (mc().getConnection() != null) {
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            buf.writeInt(index);
            mc().getConnection().sendPacket(new CPacketCustomPayload("MC|TrSel", buf));
        }
    }

    static void closeMenu() {
        if (mc().currentScreen != null) {
            mc().player.closeScreen();
        }
    }

    static void interact(Entity e) {
        mc().playerController.interactWithEntity(mc().player, e, EnumHand.MAIN_HAND);
    }

    static int slotCount() {
        return container().inventorySlots.size();
    }

    static int[] slotItem(int slot) {
        Container c = container();
        if (slot < 0 || slot >= c.inventorySlots.size()) return null;
        Slot s = c.getSlot(slot);
        ItemStack st = s.getStack();
        if (st == null || st.isEmpty()) return null;
        return new int[]{Item.getIdFromItem(st.getItem()), st.getCount()};
    }

    static boolean cursorEmpty() {
        ItemStack st = player().inventory.getItemStack();
        return st == null || st.isEmpty();
    }

    static int findInInventory(int itemId, int minCount) {
        int n = slotCount();
        for (int i = 3; i < n && i < 39; ++i) {
            int[] s = slotItem(i);
            if (s != null && s[0] == itemId && s[1] >= minCount) return i;
        }
        return -1;
    }

    static int emptyPlayerSlot() {
        int n = slotCount();
        for (int i = 3; i < n && i < 39; ++i) {
            if (slotItem(i) == null) return i;
        }
        return 3;
    }

    static void chat(String msg) {
        System.out.println("[VillagerRNG] " + msg);
        try {
            GuiNewChat chat = mc().ingameGUI.getChatGUI();
            chat.printChatMessage(new TextComponentString("\u00a76[VillagerRNG]\u00a7r " + msg));
        } catch (Throwable ignored) {
        }
    }
}
