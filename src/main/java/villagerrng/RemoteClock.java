package villagerrng;

/**
 * Estimates the tick clock of a remote server from time update packets.
 * The server sends a time update every 20 ticks with the total world time at the
 * start of that tick (before the world ticks). The packet arrives about 25 ms
 * (half a tick) plus the network delay after the tick start.
 */
public final class RemoteClock {
    static final long TICK_NS = 50_000_000L;
    /** Estimated start of a tick is this far before the arrival of its time update. */
    static final long CENTER_NS = 25_000_000L;

    private static final class Anchor {
        final long tick;
        final long start;
        final long arrival;

        Anchor(long tick, long arrival) {
            this.tick = tick;
            this.start = arrival - CENTER_NS;
            this.arrival = arrival;
        }
    }

    private static volatile Anchor anchor;
    private static volatile boolean confirmed;
    private static long pendingTick = Long.MIN_VALUE;

    private RemoteClock() {
    }

    static synchronized void clear() {
        anchor = null;
        confirmed = false;
        pendingTick = Long.MIN_VALUE;
    }

    /** True when the clock is locked to a periodic chain of time updates. */
    static boolean ready() {
        return anchor != null && confirmed;
    }

    /**
     * Records a time update packet. 'tick' is the server tick that started when the
     * packet was produced (total world time after that tick). 'arrival' is nanoTime.
     */
    static synchronized void anchor(long tick, long arrival) {
        Anchor a = anchor;
        if (a == null) {
            // First time update: the login packet is sent at an arbitrary time, so do not trust it yet.
            anchor = new Anchor(tick, arrival);
            confirmed = false;
            pendingTick = Long.MIN_VALUE;
            return;
        }
        long diff = tick - a.tick;
        if (diff == 0L) return;
        if (diff > 0L && diff % 20L == 0L) {
            // Periodic time updates are exactly 20 ticks apart.
            anchor = new Anchor(tick, arrival);
            confirmed = true;
            pendingTick = Long.MIN_VALUE;
            return;
        }
        if (!confirmed) {
            anchor = new Anchor(tick, arrival);
            pendingTick = Long.MIN_VALUE;
            return;
        }
        // Discontinuity (for example a world change): adopt it after two consistent packets.
        if (pendingTick != Long.MIN_VALUE && tick - pendingTick == 20L) {
            anchor = new Anchor(tick, arrival);
            confirmed = true;
            pendingTick = Long.MIN_VALUE;
            return;
        }
        pendingTick = tick;
    }

    /** Estimated server tick number at nanoTime 'nano' (0 if there is no anchor). */
    static long tickNow(long nano) {
        Anchor a = anchor;
        if (a == null) return 0L;
        return a.tick + Math.floorDiv(nano - a.start, TICK_NS);
    }

    /** Estimated nanoTime at which server tick 'tick' starts. */
    static long startOf(long tick) {
        Anchor a = anchor;
        if (a == null) return 0L;
        return a.start + (tick - a.tick) * TICK_NS;
    }

    /** Estimated server tick number at nanoTime 'nano' (sound label). */
    static long tickAt(long nano) {
        return tickNow(nano);
    }

    /** True when a confirmed anchor is not older than 'maxNs'. */
    static boolean fresh(long nano, long maxNs) {
        Anchor a = anchor;
        return a != null && confirmed && nano - a.arrival <= maxNs;
    }
}
