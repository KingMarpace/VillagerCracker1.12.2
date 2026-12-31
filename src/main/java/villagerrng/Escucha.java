package villagerrng;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.entity.IMerchant;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Client-side listener: maps sound arrivals to world tick numbers, records
 * villager sounds (tone and pitch) and reads the offers from the open merchant GUI.
 */
public final class Escucha {
    public static final class Sonido {
        public final String nombre;
        public final int tono;
        public final float pitch;
        public final double x, y, z;
        public final long llegada;
        /** Server tick in which the sound packet was produced (-1 if unknown). */
        public final long serverTick;

        Sonido(String nombre, int tono, float pitch, double x, double y, double z, long llegada, long serverTick) {
            this.nombre = nombre;
            this.tono = tono;
            this.pitch = pitch;
            this.x = x;
            this.y = y;
            this.z = z;
            this.llegada = llegada;
            this.serverTick = serverTick;
        }
    }

    /** Server tick clock (integrated server): recorded on the server thread. */
    private static final int SRV_N = 8192;
    private static final long[] srvIni = new long[SRV_N];
    /** Last server tick number that started. */
    public static volatile long srvTick;
    /** Last server tick number that ended. */
    public static volatile long srvFin;

    /** nanoTime at which server tick 'tick' started (0 if not recorded). */
    public static long horaInicio(long tick) {
        return srvIni[(int) (tick & (SRV_N - 1))];
    }

    /** Server tick whose start is the latest one not after 'nano'. */
    public static long tickServidorEn(long nano) {
        long last = srvTick;
        if (last <= 0L) return -1L;
        long oldest = Math.max(1L, last - SRV_N + 2L);
        for (long s = last; s >= oldest; --s) {
            long t0 = srvIni[(int) (s & (SRV_N - 1))];
            if (t0 == 0L) break;
            if (t0 <= nano) return s;
        }
        return -1L;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            long n = srvTick + 1L;
            srvIni[(int) (n & (SRV_N - 1))] = System.nanoTime();
            srvTick = n;
        } else {
            srvFin = srvTick;
        }
    }

    public static final List<Sonido> sonidos = Collections.synchronizedList(new ArrayList<Sonido>());
    /** pairs {worldTick, nanoTime} at each client tick. */
    static final List<long[]> HORAS = new ArrayList<long[]>();
    public static volatile List<Ofertas.Oferta> ofertas = Collections.emptyList();
    public static volatile int gastadas;
    public static volatile int usos;
    public static volatile int maxUsos = 7;
    public static volatile int listas;
    private static MerchantRecipeList ultimaLista;
    /** Monotonic client tick counter: world time jumps on time sync packets. */
    private static long reloj;

    public static void limpiar() {
        sonidos.clear();
        synchronized (HORAS) {
            HORAS.clear();
        }
        ofertas = Collections.emptyList();
        gastadas = 0;
        usos = 0;
        maxUsos = 7;
        listas = 0;
        ultimaLista = null;
        reloj = 0L;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null) return;
        long tick = ++reloj;
        synchronized (HORAS) {
            HORAS.add(new long[]{tick, System.nanoTime()});
            if (HORAS.size() > 20000) HORAS.remove(0);
        }
        if (mc.currentScreen instanceof GuiMerchant) {
            IMerchant merchant = ((GuiMerchant) mc.currentScreen).getMerchant();
            if (merchant == null) return;
            MerchantRecipeList list = merchant.getRecipes(mc.player);
            if (list != null && list != ultimaLista) {
                ultimaLista = list;
                List<Ofertas.Oferta> os = new ArrayList<Ofertas.Oferta>();
                int dis = 0;
                int us = 0, um = 7;
                for (MerchantRecipe r : list) {
                    os.add(Ofertas.desde(r));
                    if (r.isRecipeDisabled()) dis++;
                    us = r.getToolUses();
                    um = r.getMaxTradeUses();
                }
                ofertas = os;
                gastadas = dis;
                usos = us;
                maxUsos = um;
                listas++;
            }
        }
    }

    @SubscribeEvent
    public void onSound(PlaySoundEvent event) {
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
        int tono = (int) (pitch * 63.0f);
        sonidos.add(new Sonido(name, tono, pitch, sound.getXPosF(), sound.getYPosF(), sound.getZPosF(), now,
                tickServidorEn(now)));
    }

    /** Maps a nanoTime to the world tick number, in the same scale as sound arrivals. */
    public static double tickEn(long nano) {
        synchronized (HORAS) {
            int n = HORAS.size();
            if (n == 0) return 0.0;
            double sT = 0, sY = 0, sTT = 0, sTY = 0;
            int cnt = 0;
            long minT = Long.MAX_VALUE, maxT = Long.MIN_VALUE;
            for (long[] h : HORAS) {
                if (Math.abs(h[1] - nano) > 15000000000L) continue;
                double dt = (double) (h[1] - nano) / 1e6;
                sT += dt;
                sY += h[0];
                sTT += dt * dt;
                sTY += dt * h[0];
                cnt++;
                minT = Math.min(minT, h[1]);
                maxT = Math.max(maxT, h[1]);
            }
            if (cnt >= 4 && minT < nano && maxT > nano - 3000000000L) {
                double den = cnt * sTT - sT * sT;
                if (den > 0.0) {
                    double slope = (cnt * sTY - sT * sY) / den;
                    if (slope > 0.006666666666666667 && slope < 0.022222222222222223) {
                        return (sY - slope * sT) / cnt;
                    }
                }
            }
            for (int i = n - 1; i >= 1; --i) {
                long[] a = HORAS.get(i - 1);
                long[] b = HORAS.get(i);
                if (nano < a[1] || nano >= b[1] || b[0] <= a[0]) continue;
                return a[0] + (double) (nano - a[1]) * (b[0] - a[0]) / (b[1] - a[1]);
            }
            long[] last = HORAS.get(n - 1);
            double step = 5.0E7;
            if (n >= 4 && last[0] > HORAS.get(n - 4)[0]) {
                long[] old = HORAS.get(n - 4);
                step = Math.max(4.5E7, Math.min(1.5E8, (double) (last[1] - old[1]) / (last[0] - old[0])));
            }
            return last[0] + (double) (nano - last[1]) / step;
        }
    }

    /** Linear interpolation only between known tick samples (used for probe sounds). */
    public static double tickInterpolado(long nano) {
        synchronized (HORAS) {
            for (int i = HORAS.size() - 1; i >= 1; --i) {
                long[] a = HORAS.get(i - 1);
                long[] b = HORAS.get(i);
                if (nano < a[1] || nano >= b[1] || b[0] <= a[0]) continue;
                return a[0] + (double) (nano - a[1]) * (b[0] - a[0]) / (b[1] - a[1]);
            }
        }
        return tickEn(nano);
    }

    public static double tickAhora() {
        return tickEn(System.nanoTime());
    }
}
