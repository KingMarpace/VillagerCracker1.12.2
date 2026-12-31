package villagerrng;

/**
 * Estimates the tick clock of a remote server from time update packets.
 * The server sends a time update every 20 ticks with the total world time at the
 * start of that tick (before the world ticks). The packet arrives about 25 ms
 * (half a tick) plus the network delay after the tick start.
 */
public final class RelojRemoto {
    static final long TICK_NS = 50_000_000L;
    /** Estimated start of a tick is this far before the arrival of its time update. */
    static final long CENTRO_NS = 25_000_000L;

    private static final class Ancla {
        final long tick;
        final long inicio;
        final long llegada;

        Ancla(long tick, long llegada) {
            this.tick = tick;
            this.inicio = llegada - CENTRO_NS;
            this.llegada = llegada;
        }
    }

    private static volatile Ancla ancla;
    private static volatile boolean confirmada;
    private static long pendienteTick = Long.MIN_VALUE;

    private RelojRemoto() {
    }

    static synchronized void limpiar() {
        ancla = null;
        confirmada = false;
        pendienteTick = Long.MIN_VALUE;
    }

    /** True when the clock is locked to a periodic chain of time updates. */
    static boolean listo() {
        return ancla != null && confirmada;
    }

    /**
     * Records a time update packet. 'tick' is the server tick that started when the
     * packet was produced (total world time after that tick). 'llegada' is nanoTime.
     */
    static synchronized void ancla(long tick, long llegada) {
        Ancla a = ancla;
        if (a == null) {
            // First time update: the login packet is sent at an arbitrary time, so do not trust it yet.
            ancla = new Ancla(tick, llegada);
            confirmada = false;
            pendienteTick = Long.MIN_VALUE;
            return;
        }
        long dif = tick - a.tick;
        if (dif == 0L) return;
        if (dif > 0L && dif % 20L == 0L) {
            // Periodic time updates are exactly 20 ticks apart.
            ancla = new Ancla(tick, llegada);
            confirmada = true;
            pendienteTick = Long.MIN_VALUE;
            return;
        }
        if (!confirmada) {
            ancla = new Ancla(tick, llegada);
            pendienteTick = Long.MIN_VALUE;
            return;
        }
        // Discontinuity (for example a world change): adopt it after two consistent packets.
        if (pendienteTick != Long.MIN_VALUE && tick - pendienteTick == 20L) {
            ancla = new Ancla(tick, llegada);
            confirmada = true;
            pendienteTick = Long.MIN_VALUE;
            return;
        }
        pendienteTick = tick;
    }

    /** Estimated server tick number at nanoTime 'nano' (0 if there is no anchor). */
    static long tickAhora(long nano) {
        Ancla a = ancla;
        if (a == null) return 0L;
        return a.tick + Math.floorDiv(nano - a.inicio, TICK_NS);
    }

    /** Estimated nanoTime at which server tick 'tick' starts. */
    static long inicioDe(long tick) {
        Ancla a = ancla;
        if (a == null) return 0L;
        return a.inicio + (tick - a.tick) * TICK_NS;
    }

    /** Estimated server tick number at nanoTime 'nano' (sound label). */
    static long tickEn(long nano) {
        return tickAhora(nano);
    }

    /** True when a confirmed anchor is not older than 'maxNs'. */
    static boolean fresco(long nano, long maxNs) {
        Ancla a = ancla;
        return a != null && confirmada && nano - a.llegada <= maxNs;
    }
}
