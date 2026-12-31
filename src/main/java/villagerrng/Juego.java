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
public final class Juego {
    private Juego() {
    }

    static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    static EntityPlayerSP jugador() {
        return mc().player;
    }

    static EntityVillager aldeanoCercano() {
        Minecraft mc = mc();
        if (mc.world == null || mc.player == null) return null;
        EntityVillager best = null;
        double bd = 16.0 * 16.0;
        for (Entity e : mc.world.loadedEntityList) {
            if (!(e instanceof EntityVillager)) continue;
            double d = e.getDistanceSq(mc.player);
            if (d < bd) {
                bd = d;
                best = (EntityVillager) e;
            }
        }
        return best;
    }

    static boolean otroVillagerCerca3(EntityVillager v, double r) {
        if (mc().world == null) return false;
        for (Entity e : mc().world.loadedEntityList) {
            if (e instanceof EntityVillager && e != v && e.getDistance(v) <= r) return true;
        }
        return false;
    }

    static double[] posicion(Entity e) {
        return new double[]{e.posX, e.posY, e.posZ};
    }

    static double distancia(Entity a, Entity b) {
        return a.getDistance(b);
    }

    static int profesion(EntityVillager v) {
        return v.getProfession();
    }

    static long horaMundo() {
        return mc().world == null ? -1L : mc().world.getWorldTime();
    }

    static boolean conCielo() {
        return mc().world != null && mc().world.provider.hasSkyLight();
    }

    static boolean llueve() {
        return mc().world != null && mc().world.isRaining();
    }

    static boolean comercioAbierto() {
        return mc().currentScreen instanceof GuiMerchant;
    }

    static boolean esSingleplayer() {
        return mc().isSingleplayer();
    }

    /** Tab list ping in ms, or -1 if unknown. */
    static int ping() {
        Minecraft mc = mc();
        if (mc.getConnection() == null || mc.player == null) return -1;
        net.minecraft.client.network.NetworkPlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUniqueID());
        return info == null ? -1 : info.getResponseTime();
    }

    static Container contenedor() {
        return jugador().openContainer;
    }

    static int ventana() {
        return contenedor().windowId;
    }

    static void clic(int slot) {
        PlayerControllerMP pc = mc().playerController;
        pc.windowClick(ventana(), slot, 0, ClickType.PICKUP, jugador());
    }

    /**
     * Runs the client side of a click and builds the packet (without sending it).
     * Must be called on the client thread.
     */
    static CPacketClickWindow prepararClic(int slot) {
        Container c = contenedor();
        short id = c.getNextTransactionID(jugador().inventory);
        ItemStack r = c.slotClick(slot, 0, ClickType.PICKUP, jugador());
        return new CPacketClickWindow(ventana(), slot, 0, ClickType.PICKUP, r, id);
    }

    /** Sends a packet to the server. Safe from any thread. */
    static void enviar(Packet<?> p) {
        if (mc().getConnection() != null) mc().getConnection().sendPacket(p);
    }

    static CPacketCloseWindow paqueteCerrar() {
        return new CPacketCloseWindow(ventana());
    }

    /** Closes the trade GUI on the client without sending a close packet. */
    static void cerrarLocal() {
        EntityPlayerSP p = jugador();
        p.inventory.setItemStack(ItemStack.EMPTY);
        p.openContainer.onContainerClosed(p);
        p.openContainer = p.inventoryContainer;
        mc().displayGuiScreen(null);
    }

    static boolean puedeLlover() {
        if (mc().world == null || mc().player == null) return true;
        return mc().world.getBiome(new BlockPos(mc().player)).canRain();
    }

    static boolean cicloDia() {
        return mc().world == null || mc().world.getGameRules().getBoolean("doDaylightCycle");
    }

    static void elegirOferta(int index) {
        Container c = contenedor();
        if (c instanceof ContainerMerchant) {
            ((ContainerMerchant) c).setCurrentRecipeIndex(index);
        }
        if (mc().getConnection() != null) {
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            buf.writeInt(index);
            mc().getConnection().sendPacket(new CPacketCustomPayload("MC|TrSel", buf));
        }
    }

    static void cerrarMenu() {
        if (mc().currentScreen != null) {
            mc().player.closeScreen();
        }
    }

    static void interactuar(Entity e) {
        mc().playerController.interactWithEntity(mc().player, e, EnumHand.MAIN_HAND);
    }

    static int casillas() {
        return contenedor().inventorySlots.size();
    }

    static int[] enCasilla(int slot) {
        Container c = contenedor();
        if (slot < 0 || slot >= c.inventorySlots.size()) return null;
        Slot s = c.getSlot(slot);
        ItemStack st = s.getStack();
        if (st == null || st.isEmpty()) return null;
        return new int[]{Item.getIdFromItem(st.getItem()), st.getCount()};
    }

    static boolean cursorVacio() {
        ItemStack st = jugador().inventory.getItemStack();
        return st == null || st.isEmpty();
    }

    static int buscarEnInventario(int itemId, int minCount) {
        int n = casillas();
        for (int i = 3; i < n && i < 39; ++i) {
            int[] s = enCasilla(i);
            if (s != null && s[0] == itemId && s[1] >= minCount) return i;
        }
        return -1;
    }

    static int slotVacioJugador() {
        int n = casillas();
        for (int i = 3; i < n && i < 39; ++i) {
            if (enCasilla(i) == null) return i;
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
