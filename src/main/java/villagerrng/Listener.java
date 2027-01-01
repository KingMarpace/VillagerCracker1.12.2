package villagerrng;

import io.netty.channel.Channel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.entity.IMerchant;
import net.minecraft.network.NetworkManager;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Client-side listener: maps sound arrivals to world tick numbers, records
 * villager sounds (tone and pitch) and reads the offers from the open merchant GUI.
 */
public final class Listener {
    public static final class Sound {
        public final String name;
        public final int tone;
        public final float pitch;
        public final double x, y, z;
        public final long arrival;
        /** Server tick in which the sound packet was produced (-1 if unknown). */
        public final long serverTick;

        Sound(String name, int tone, float pitch, double x, double y, double z, long arrival, long serverTick) {
            this.name = name;
            this.tone = tone;
            this.pitch = pitch;
            this.x = x;
            this.y = y;
            this.z = z;
            this.arrival = arrival;
            this.serverTick = serverTick;
        }
    }

    /** Server tick clock (integrated server): recorded on the server thread. */
    private static final int SRV_COUNT = 8192;
    private static final long[] serverStart = new long[SRV_COUNT];
    /** Last server tick number that started. */
    public static volatile long serverTick;
    /** Last server tick number that ended. */
    public static volatile long serverEnd;

    /** True when the player is on a remote server (not singleplayer and not the LAN host). */
    static volatile boolean remote;
    /** Remote click send offset in ns after the estimated start of tick (tick-1). */
    static volatile long remoteSendNs = 30_000_000L;
    /** Arrival counter and time of the last window confirmation packet. */
    static volatile int confirmations;
    static volatile long lastConfirmation;
    private static final String TAP_NAME = "villagerrng_tap";

    /** Installs the network tap when the connection is not local. */
    @SubscribeEvent
    public void onConnect(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        clear();
        try {
            if (event.isLocal()) return;
            NetworkManager nm = event.getManager();
            if (nm == null) return;
            Channel ch = nm.channel();
            if (ch == null) return;
            if (ch.pipeline().get(TAP_NAME) == null) {
                ch.pipeline().addBefore("packet_handler", TAP_NAME, new NetworkTap());
            }
            remote = true;
        } catch (Throwable t) {
            System.out.println("[VillagerRNG] Could not listen to the network: " + t);
        }
    }

    /** Called on the network thread for each window confirmation packet. */
    static void confirmation(long nano) {
        lastConfirmation = nano;
        ++confirmations;
    }

    public static boolean isRemote() {
        return remote;
    }

    /** True when the remote server clock is locked and ready to use. */
    public static boolean remoteReady() {
        return remote && RemoteClock.ready();
    }

    /** Current server tick number (integrated counter or remote estimate). */
    public static long currentTick() {
        if (remote) return RemoteClock.tickNow(System.nanoTime());
        return serverTick;
    }

    /** nanoTime at which server tick 'tick' starts (integrated) or is estimated to start (remote). */
    public static long startTime(long tick) {
        if (remote) return RemoteClock.startOf(tick);
        return serverStart[(int) (tick & (SRV_COUNT - 1))];
    }

    /** Server tick whose start is the latest one not after 'nano'. */
    public static long serverTickAt(long nano) {
        if (remote) return RemoteClock.tickAt(nano);
        long last = serverTick;
        if (last <= 0L) return -1L;
        long oldest = Math.max(1L, last - SRV_COUNT + 2L);
        for (long s = last; s >= oldest; --s) {
            long t0 = serverStart[(int) (s & (SRV_COUNT - 1))];
            if (t0 == 0L) break;
            if (t0 <= nano) return s;
        }
        return -1L;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (remote) return;
        if (event.phase == TickEvent.Phase.START) {
            long n = serverTick + 1L;
            serverStart[(int) (n & (SRV_COUNT - 1))] = System.nanoTime();
            serverTick = n;
        } else {
            serverEnd = serverTick;
        }
    }

    public static final List<Sound> sounds = Collections.synchronizedList(new ArrayList<Sound>());
    /** pairs {worldTick, nanoTime} at each client tick. */
    static final List<long[]> TIMES = new ArrayList<long[]>();
    public static volatile List<Offers.Offer> offers = Collections.emptyList();
    /** Last client world seen on the client tick thread; used to detect dimension changes. */
    private static Object lastWorld;
    public static volatile int disabledOffers;
    public static volatile int toolUses;
    public static volatile int maxTradeUses = 7;
    public static volatile int listCount;
    private static MerchantRecipeList lastList;
    /** Monotonic client tick counter: world time jumps on time sync packets. */
    private static long clock;

    public static void clear() {
        sounds.clear();
        synchronized (TIMES) {
            TIMES.clear();
        }
        offers = Collections.emptyList();
        disabledOffers = 0;
        toolUses = 0;
        maxTradeUses = 7;
        listCount = 0;
        lastList = null;
        clock = 0L;
        remote = false;
        RemoteClock.clear();
        confirmations = 0;
        lastConfirmation = 0L;
        remoteSendNs = 30_000_000L;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null || mc.world.provider == null) return;
        // Dimension/world changes invalidate the client tick mapping, the cached offers and
        // any running search. Drop the stale state instead of letting it touch the new world.
        if (mc.world != lastWorld) {
            lastWorld = mc.world;
            boolean wasRemote = remote;
            clear();
            remote = wasRemote;
            VillagerRng.tasks.clear();
            if (VillagerRng.control != null) VillagerRng.control.stop = true;
        }
        // Keep the render view entity valid so the renderer never dereferences null in
        // dimensions such as the Nether.
        if (mc.getRenderViewEntity() == null) {
            mc.setRenderViewEntity(mc.player);
        }
        long tick = ++clock;
        synchronized (TIMES) {
            TIMES.add(new long[]{tick, System.nanoTime()});
            if (TIMES.size() > 20000) TIMES.remove(0);
        }
        if (mc.currentScreen instanceof GuiMerchant) {
            IMerchant merchant = ((GuiMerchant) mc.currentScreen).getMerchant();
            if (merchant == null) return;
            MerchantRecipeList list = merchant.getRecipes(mc.player);
            if (list != null && list != lastList) {
                lastList = list;
                List<Offers.Offer> os = new ArrayList<Offers.Offer>();
                int disabled = 0;
                int uses = 0, maxUses = 7;
                for (MerchantRecipe r : list) {
                    os.add(Offers.fromRecipe(r));
                    if (r.isRecipeDisabled()) disabled++;
                    uses = r.getToolUses();
                    maxUses = r.getMaxTradeUses();
                }
                offers = os;
                disabledOffers = disabled;
                toolUses = uses;
                maxTradeUses = maxUses;
                listCount++;
            }
        }
    }

    /** Offset in ns after the start (estimate) of tick 'tick-1' at which to send a click. */
    public static long sendOffsetNs() {
        if (remote) return remoteSendNs;
        return Control.SEND_MS * 1_000_000L;
    }

    static void setRemoteSend(long ns) {
        remoteSendNs = ns;
    }

    /** True when the remote clock has a recent confirmed anchor. */
    public static boolean clockFresh() {
        return RemoteClock.fresh(System.nanoTime(), 2_000_000_000L);
    }

    /** Called on the network thread when a villager sound packet arrives from a remote server. */
    static void networkSound(String name, float pitch, double x, double y, double z, long arrival) {
        if (name == null || !name.startsWith("entity.villager.")) return;
        if (!(name.endsWith(".ambient") || name.endsWith(".trading")
                || name.endsWith(".yes") || name.endsWith(".no"))) return;
        int tone = (int) (pitch * 63.0f);
        sounds.add(new Sound(name, tone, pitch, x, y, z, arrival, serverTickAt(arrival)));
    }

    @SubscribeEvent
    public void onSound(PlaySoundEvent event) {
        if (remote) return;
        String name = event.getName();
        if (name == null || !name.startsWith("entity.villager.")) return;
        if (!(name.endsWith(".ambient") || name.endsWith(".trading")
                || name.endsWith(".yes") || name.endsWith(".no"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) return;
        ISound sound = event.getSound();
        if (sound == null) return;
        // getPitch() crashes unless the sound is resolved first
        if (sound.createAccessor(mc.getSoundHandler()) == null) return;
        long now = System.nanoTime();
        float pitch = sound.getPitch();
        int tone = (int) (pitch * 63.0f);
        sounds.add(new Sound(name, tone, pitch, sound.getXPosF(), sound.getYPosF(), sound.getZPosF(), now,
                serverTickAt(now)));
    }

    /** Maps a nanoTime to the world tick number, in the same scale as sound arrivals. */
    public static double tickAt(long nano) {
        synchronized (TIMES) {
            int n = TIMES.size();
            if (n == 0) return 0.0;
            double sumT = 0, sumY = 0, sumTT = 0, sumTY = 0;
            int cnt = 0;
            long minT = Long.MAX_VALUE, maxT = Long.MIN_VALUE;
            for (long[] h : TIMES) {
                if (Math.abs(h[1] - nano) > 15000000000L) continue;
                double dt = (double) (h[1] - nano) / 1e6;
                sumT += dt;
                sumY += h[0];
                sumTT += dt * dt;
                sumTY += dt * h[0];
                cnt++;
                minT = Math.min(minT, h[1]);
                maxT = Math.max(maxT, h[1]);
            }
            if (cnt >= 4 && minT < nano && maxT > nano - 3000000000L) {
                double den = cnt * sumTT - sumT * sumT;
                if (den > 0.0) {
                    double slope = (cnt * sumTY - sumT * sumY) / den;
                    if (slope > 0.006666666666666667 && slope < 0.022222222222222223) {
                        return (sumY - slope * sumT) / cnt;
                    }
                }
            }
            for (int i = n - 1; i >= 1; --i) {
                long[] a = TIMES.get(i - 1);
                long[] b = TIMES.get(i);
                if (nano < a[1] || nano >= b[1] || b[0] <= a[0]) continue;
                return a[0] + (double) (nano - a[1]) * (b[0] - a[0]) / (b[1] - a[1]);
            }
            long[] last = TIMES.get(n - 1);
            double step = 5.0E7;
            if (n >= 4 && last[0] > TIMES.get(n - 4)[0]) {
                long[] old = TIMES.get(n - 4);
                step = Math.max(4.5E7, Math.min(1.5E8, (double) (last[1] - old[1]) / (last[0] - old[0])));
            }
            return last[0] + (double) (nano - last[1]) / step;
        }
    }

    /** Linear interpolation only between known tick samples (used for probe sounds). */
    public static double tickInterpolated(long nano) {
        synchronized (TIMES) {
            for (int i = TIMES.size() - 1; i >= 1; --i) {
                long[] a = TIMES.get(i - 1);
                long[] b = TIMES.get(i);
                if (nano < a[1] || nano >= b[1] || b[0] <= a[0]) continue;
                return a[0] + (double) (nano - a[1]) * (b[0] - a[0]) / (b[1] - a[1]);
            }
        }
        return tickAt(nano);
    }

    public static double tickNow() {
        return tickAt(System.nanoTime());
    }
}
