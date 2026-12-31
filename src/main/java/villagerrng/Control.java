package villagerrng;

import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.CPacketClickWindow;
import net.minecraftforge.fml.common.registry.VillagerRegistry;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Orchestrates: open GUI, probe clicks, crack seed, track state, search plan, trade, verify. */
public final class Control implements Runnable {
    /** Ticks between probe clicks: at least 21 are needed before the villager can sound again. */
    static final int SPACING = 31;
    /** Send the click this many ms after the start of the previous server tick. */
    static final long SEND_MS = 8L;
    /** Remote mode: how late after the planned send time a click is still sent. */
    static final long LATE_MARGIN_NS = 10_000_000L;
    final Searcher.Objective objective;
    final String description;
    final int maxCandidates;
    volatile boolean stop;
    EntityVillager villager;
    double[] site;
    volatile int attempt;
    volatile int step;

    public Control(Searcher.Objective objective, String description, int maxCandidates) {
        this.objective = objective;
        this.description = description;
        this.maxCandidates = maxCandidates;
    }

    static void chat(String s) {
        try {
            VillagerRng.chat(s);
        } catch (Throwable t) {
            System.out.println("[VillagerRNG] " + s);
        }
    }

    void sleep(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (stop) throw new InterruptedException("stopped");
            Thread.sleep(Math.min(50L, Math.max(1L, end - System.currentTimeMillis())));
        }
    }

    void waitUntil(long tick) throws InterruptedException {
        while (Listener.currentTick() < tick) {
            if (stop) throw new InterruptedException("stopped");
            Thread.sleep(1L);
        }
    }

    /** Waits until server tick 'tick' has started. False on timeout. */
    boolean waitStart(long tick) throws InterruptedException {
        long limit = System.nanoTime() + 2_000_000_000L;
        while (Listener.currentTick() < tick) {
            if (stop) throw new InterruptedException("stopped");
            if (System.nanoTime() > limit) return false;
            Thread.sleep(1L);
        }
        return true;
    }

    /**
     * Remote mode: waits until the estimated send time for tick 'tickPrev' with 'offsetNs'.
     * Returns that nanoTime, or Long.MIN_VALUE when the clock is not fresh or time is gone.
     */
    long waitSend(long tickPrev, long offsetNs) throws InterruptedException {
        while (true) {
            if (stop) throw new InterruptedException("stopped");
            if (!Listener.clockFresh()) return Long.MIN_VALUE;
            long start = Listener.startTime(tickPrev);
            if (start == 0L) return Long.MIN_VALUE;
            long sendAt = start + offsetNs;
            long now = System.nanoTime();
            long rest = sendAt - now;
            if (rest <= 0L) return sendAt;
            if (rest > 25_000_000L) {
                Thread.sleep(Math.max(1L, Math.min(20L, (rest - 20_000_000L) / 1_000_000L)));
            } else {
                Thread.yield();
            }
        }
    }

    /**
     * Sends a click packet during server tick (tick-1), so the server processes it at the
     * start of server tick 'tick' (before the villager ticks).
     */
    boolean sendAt(Packet<?> packet, Packet<?> extra, long tick) throws InterruptedException {
        long prev = tick - 1L;
        if (Listener.isRemote()) {
            long sendAt = waitSend(prev, Listener.sendOffsetNs());
            if (sendAt == Long.MIN_VALUE) return false;
            if (System.nanoTime() - sendAt > LATE_MARGIN_NS) return false;
            Game.send(packet);
            if (extra != null) Game.send(extra);
            return true;
        }
        if (!waitStart(prev)) return false;
        long start = Listener.startTime(prev);
        if (start == 0L) return false;
        long sendAt = start + SEND_MS * 1_000_000L;
        long now = System.nanoTime();
        if (now < sendAt) {
            long rest = sendAt - now;
            if (rest > 2_000_000L) Thread.sleep(Math.min(30L, (rest - 1_000_000L) / 1_000_000L));
            while (System.nanoTime() < sendAt) {
                if (stop) throw new InterruptedException("stopped");
                Thread.yield();
            }
        }
        if (Listener.serverTick != prev) return false;
        if (System.nanoTime() > start + 38_000_000L) return false;
        Game.send(packet);
        if (extra != null) Game.send(extra);
        return true;
    }

    /** Waits until the client trade container matches the resting state (slots 0 and 2 filled). */
    boolean ready() throws InterruptedException {
        long end = System.currentTimeMillis() + 2000L;
        while (System.currentTimeMillis() < end) {
            if (stop) throw new InterruptedException("stopped");
            Boolean b = VillagerRng.inGame(() -> Game.cursorEmpty()
                    && Game.slotItem(0) != null && Game.slotItem(2) != null);
            if (b != null && b) return true;
            Thread.sleep(20L);
        }
        return false;
    }

    /** Prepares a click on the client thread and sends it to be processed at server tick 'tick'. */
    boolean clickAt(int slot, long tick) throws InterruptedException {
        CPacketClickWindow packet;
        try {
            packet = VillagerRng.inGame(() -> Game.prepareClick(slot));
        } catch (RuntimeException e) {
            return false;
        }
        if (packet == null) return false;
        return sendAt(packet, null, tick);
    }

    /** Pick up the payment from slot 0 at tick-4 (silent) and put it back at tick (tone). */
    boolean pair(long tick) throws InterruptedException {
        if (!ready()) return false;
        return clickAt(0, tick - 4L) && clickAt(0, tick);
    }

    boolean near(Listener.Sound s) {
        double dx = s.x - site[0], dy = s.y - site[1], dz = s.z - site[2];
        return dx * dx + dy * dy + dz * dz < 4.0;
    }

    List<Listener.Sound> soundsSince(int index) {
        List<Listener.Sound> out = new ArrayList<Listener.Sound>();
        List<Listener.Sound> copy;
        synchronized (Listener.sounds) {
            copy = new ArrayList<Listener.Sound>(
                    Listener.sounds.subList(Math.min(index, Listener.sounds.size()), Listener.sounds.size()));
        }
        for (Listener.Sound s : copy) {
            if (near(s)) out.add(s);
        }
        return out;
    }

    boolean open() throws InterruptedException {
        for (int i = 0; i < 5; ++i) {
            if (Boolean.TRUE.equals(VillagerRng.inGame(Game::tradeOpen))) return true;
            int n = Listener.listCount;
            VillagerRng.inGame(() -> {
                Game.interact(villager);
                return null;
            });
            for (int j = 0; j < 60 && Listener.listCount == n; ++j) sleep(50);
            sleep(300);
            if (Listener.listCount > n && Boolean.TRUE.equals(VillagerRng.inGame(Game::tradeOpen))) {
                return true;
            }
            sleep(1000);
        }
        return false;
    }

    void close() throws InterruptedException {
        VillagerRng.inGame(() -> {
            Game.closeMenu();
            return null;
        });
        sleep(500);
    }

    /** Closes the trade GUI on the client; the server processes the close on the next tick. */
    void closeGui() throws InterruptedException {
        if (!Boolean.TRUE.equals(VillagerRng.inGame(Game::tradeOpen))) return;
        VillagerRng.inGame(() -> {
            Game.closeMenu();
            return null;
        });
        waitUntil(Listener.currentTick() + 2L);
    }

    static boolean put(int id, int count, int dest) {
        int slot = Game.findInInventory(id, count);
        if (slot < 0) return false;
        Game.click(slot);
        Game.click(dest);
        return Game.cursorEmpty();
    }

    boolean preparePurchase(final Offers.Offer offer) {
        Boolean r = VillagerRng.inGame(() -> {
            if (!Game.cursorEmpty()) return false;
            if (!put(offer.id1, offer.n1, 0)) return false;
            if (offer.id2 >= 0 && !put(offer.id2, offer.n2, 1)) return false;
            return true;
        });
        return r != null && r;
    }

    /**
     * Remote mode: finds the click send offset with harmless clicks on the empty payment
     * slot (no trade, no sound, no RNG use) and the arrival time of the server's window
     * confirmation. A click sent at time E(M)+x is processed at tick M when x is small
     * enough (click reaches the server before tick M starts) and at tick M+1 otherwise.
     */
    void calibrateRemote() throws InterruptedException {
        long lo = -120_000_000L;
        long hi = 40_000_000L;
        boolean ok = true;
        for (int it = 0; it < 7 && ok && !stop; ++it) {
            long x = (lo + hi) / 2L;
            CPacketClickWindow packet;
            try {
                packet = VillagerRng.inGame(() -> Game.prepareClick(0));
            } catch (RuntimeException e) {
                ok = false;
                break;
            }
            if (packet == null) {
                ok = false;
                break;
            }
            int before = Listener.confirmations;
            long m = Listener.currentTick();
            if (m == 0L) {
                ok = false;
                break;
            }
            long sendTime = Listener.startTime(m) + x;
            while (sendTime < System.nanoTime() + 60_000_000L) {
                ++m;
                sendTime = Listener.startTime(m) + x;
            }
            long when = waitSend(m, x);
            if (when == Long.MIN_VALUE) {
                ok = false;
                break;
            }
            Game.send(packet);
            long limit = System.nanoTime() + 1_500_000_000L;
            while (Listener.confirmations == before && System.nanoTime() < limit) {
                if (stop) throw new InterruptedException("stopped");
                Thread.sleep(1L);
            }
            if (Listener.confirmations == before) {
                ok = false;
                break;
            }
            long f = Listener.lastConfirmation;
            long label = Listener.serverTickAt(f);
            if (label <= m) lo = x;
            else hi = x;
        }
        if (stop) throw new InterruptedException("stopped");
        if (ok) {
            long x = (lo + hi) / 2L;
            long offset = 25_000_000L + x;
            Listener.setRemoteSend(offset);
            System.out.println(String.format(
                    "[VillagerRNG] remote calibration: RTT ~ %.1f ms, send offset %.1f ms",
                    (25.0 - x / 1e6), offset / 1e6));
        } else {
            int ping = -1;
            try {
                ping = VillagerRng.inGame(Game::ping);
            } catch (RuntimeException ignored) {
            }
            long rtt = ping > 0 ? ping * 1_000_000L : 20_000_000L;
            long offset = 50_000_000L - rtt;
            Listener.setRemoteSend(offset);
            System.out.println(String.format(
                    "[VillagerRNG] remote calibration failed (tab ping %d ms); using send offset %.1f ms",
                    ping, offset / 1e6));
        }
    }

    @Override
    public void run() {
        try {
            execute();
        } catch (InterruptedException e) {
            chat("Stopped.");
        } catch (Throwable t) {
            chat("Error: " + t);
            t.printStackTrace();
        } finally {
            VillagerRng.control = null;
        }
    }

    void execute() throws Exception {
        final Searcher.Objective objective = this.objective;
        long serverEnd = System.currentTimeMillis() + 1500L;
        boolean singleplayer = Boolean.TRUE.equals(VillagerRng.inGame(Game::isSingleplayer));
        if (singleplayer) {
            while (Listener.serverTick == 0L && System.currentTimeMillis() < serverEnd && !stop) {
                Thread.sleep(20L);
            }
            if (Listener.serverTick == 0L) {
                chat("The singleplayer server tick clock is not ready; press F7 again in a moment.");
                return;
            }
        } else {
            long remoteEnd = System.currentTimeMillis() + 5000L;
            while (!Listener.remoteReady() && System.currentTimeMillis() < remoteEnd && !stop) {
                Thread.sleep(20L);
            }
            if (!Listener.remoteReady()) {
                chat("Remote server clock not ready. Wait a few seconds and press F7 again.");
                return;
            }
        }
        villager = VillagerRng.inGame(Game::nearestVillager);
        if (villager == null) {
            chat("No villager within 16 blocks.");
            return;
        }
        site = VillagerRng.inGame(() -> Game.position(villager));
        final int profession = VillagerRng.inGame(() -> Game.profession(villager));
        double distance = VillagerRng.inGame(() -> Game.distance(Game.player(), villager));
        if (distance > 4.0) {
            chat("Move within 4 blocks of the villager (" + String.format("%.1f", distance) + " blocks).");
            return;
        }
        chat("Target: " + description + " (profession id " + profession + ")");
        int attempt = 0;
        boolean first = true;
        while (!stop) {
            ++attempt;
            this.attempt = attempt;
            if (!first) {
                close();
                sleep(2000);
            }
            first = false;
            if (!open()) {
                chat("Could not open the trade GUI.");
                return;
            }
            List<Offers.Offer> current = new ArrayList<Offers.Offer>(Listener.offers);
            final int disabled = Listener.disabledOffers;
            final int uses = Listener.toolUses;
            final int maxUses = Listener.maxTradeUses;
            if (current.isEmpty()) {
                chat("No offers visible; waiting...");
                sleep(1000);
                first = false;
                continue;
            }
            Offers.Offer already = null;
            for (Offers.Offer o : current) {
                if (objective.matches(o)) {
                    already = o;
                    break;
                }
            }
            if (already != null) {
                chat("Offer already available: " + already);
                return;
            }
            Offers.Offer last = current.get(current.size() - 1);
            if (!Targets.tradable(last)) {
                chat("Last offer needs more than 64 items: " + last);
                return;
            }
            chat("Attempt " + attempt + ": last offer = " + last);
            // With a second payment item the pick-up click plays the tone (4 ticks before the
            // put-back click); with one payment item only the put-back click plays it.
            final int d = last.id2 >= 0 ? 4 : 0;
            int[] careerInfo = Offers.detectCareer(VillagerRegistry.getById(profession), current);
            final int career = careerInfo[0], level = careerInfo[1];
            final int index = current.size() - 1;
            VillagerRng.inGame(() -> {
                Game.selectOffer(index);
                return null;
            });
            sleep(300);
            if (Listener.isRemote()) calibrateRemote();
            if (!preparePurchase(last)) {
                chat("Missing items in inventory to fill slots 0/1 for: " + last);
                return;
            }
            if (!ready()) {
                chat("Result slot is empty; retrying.");
                first = false;
                sleep(1000);
                continue;
            }
            step = 1;
            // Give the placement click time to play its sound and reset the sound timer.
            sleep(250);
            long w = Listener.currentTick() + 28L;
            int soundStart = Listener.sounds.size();
            boolean failed = false;
            boolean warm = false;
            for (int tries = 0; tries < 4 && !warm && !failed && !stop; ++tries) {
                long probeTick = w + (long) SPACING * tries;
                if (!pair(probeTick)) {
                    failed = true;
                    break;
                }
                waitUntil(probeTick + 10L);
                if (!soundsSince(soundStart).isEmpty()) {
                    w = probeTick;
                    warm = true;
                }
            }
            if (failed) {
                chat("Click timing miss; retrying.");
                first = false;
                continue;
            }
            if (!warm) {
                chat("No answer from the villager; retrying.");
                first = false;
                continue;
            }
            soundStart = Listener.sounds.size();
            step = 2;
            long[] probes = new long[21];
            for (int i = 0; i < 21; ++i) probes[i] = w + (long) SPACING * (i + 1L);
            for (int i = 0; i < 21 && !failed; ++i) {
                if (!pair(probes[i])) failed = true;
            }
            if (failed) {
                chat("Click timing miss; retrying.");
                first = false;
                continue;
            }
            List<Listener.Sound> heard = soundsSince(soundStart);
            long waitEnd = probes[20] + 12L;
            while (heard.size() < 21 && Listener.currentTick() < waitEnd && !stop) {
                sleep(20L);
                heard = soundsSince(soundStart);
            }
            if (heard.size() != 21) {
                chat("Heard " + heard.size() + " probe sounds instead of 21; retrying.");
                first = false;
                continue;
            }
            long[] ticks = new long[21];
            float[] pitches = new float[21];
            int[] tones = new int[21];
            StringBuilder diag = new StringBuilder();
            for (int i = 0; i < 21; ++i) {
                ticks[i] = probes[i];
                pitches[i] = heard.get(i).pitch;
                tones[i] = heard.get(i).tone;
                long off = heard.get(i).serverTick - probes[i];
                if (i > 0) diag.append(' ');
                diag.append(off);
            }
            System.out.println("[VillagerRNG] probe sound tick offset from click: " + diag
                    + " (expected " + (-d) + ")");
            long[] crackTicks = new long[8];
            float[] crackPitches = new float[8];
            System.arraycopy(ticks, 0, crackTicks, 0, 8);
            System.arraycopy(pitches, 0, crackPitches, 0, 8);
            step = 3;
            Set<Long> seeds = new LinkedHashSet<Long>(Cracker.crack(crackTicks, crackPitches, 2, 5));
            if (seeds.isEmpty()) seeds = Cracker.crack(crackTicks, crackPitches, 2, 6);
            if (seeds.isEmpty()) {
                chat("Could not crack the seed; retrying.");
                first = false;
                continue;
            }
            long origin = ticks[7];
            long worldTime = VillagerRng.inGame(Game::worldTime);
            boolean skyLight = Boolean.TRUE.equals(VillagerRng.inGame(Game::hasSkyLight));
            boolean raining = Boolean.TRUE.equals(VillagerRng.inGame(Game::isRaining));
            boolean biomeRain = Boolean.TRUE.equals(VillagerRng.inGame(Game::biomeCanRain));
            boolean others = Boolean.TRUE.equals(VillagerRng.inGame(() -> Game.otherVillagerNear(villager, 3.0)));
            boolean near3 = distance <= 3.0;
            boolean dayCycle = Boolean.TRUE.equals(VillagerRng.inGame(Game::dayCycle));
            List<Simulator> states = new ArrayList<Simulator>();
            for (long seed : seeds) {
                for (int phase = 0; phase < 3; ++phase) {
                    for (int lk = -1; lk <= 79; ++lk) {
                        boolean active = lk >= 0;
                        for (int divider = 0; divider < 120; ++divider) {
                            Simulator sim = new Simulator(seed, -80, phase, active, Math.max(lk, 0), divider);
                            sim.ticks = 0;
                            sim.trading = true;
                            int next = 8;
                            boolean ok = true;
                            long end = ticks[20] - origin;
                            for (int s = 1; s <= end && ok; ++s) {
                                int tone = sim.tick();
                                if (tone >= 0) {
                                    ok = false;
                                    break;
                                }
                                if (next <= 20 && s == ticks[next] - origin) {
                                    int t = sim.click();
                                    if (t != tones[next]) ok = false;
                                    next++;
                                }
                            }
                            if (!ok || next != 21 || sim.lost) continue;
                            states.add(sim);
                        }
                    }
                }
            }
            if (states.isEmpty()) {
                chat("No matching RNG state; retrying.");
                first = false;
                continue;
            }
            System.out.println("[VillagerRNG] " + states.size() + " state hypotheses after 21 probe clicks");
            step = 4;
            Tracker tracker = new Tracker(states, (int) (ticks[20] - origin));
            tracker.compact();
            int probeCount = 0;
            while (!tracker.unique() && probeCount < 18 && !tracker.states.isEmpty() && !stop) {
                long nowRel = Listener.currentTick() - origin;
                int minGap = (int) Math.max(SPACING, nowRel - tracker.tick + 9L);
                int probe = tracker.bestProbe(minGap, 1200);
                if (probe < 0) probe = tracker.tick + minGap;
                long targetTick = origin + probe;
                if (targetTick < Listener.currentTick() + 8L) {
                    chat("Probe tick missed; retrying.");
                    tracker.states.clear();
                    break;
                }
                int before = Listener.sounds.size();
                if (!pair(targetTick)) {
                    chat("Click timing miss; retrying.");
                    tracker.states.clear();
                    break;
                }
                waitUntil(targetTick + 8L);
                List<int[]> heardProbe = new ArrayList<int[]>();
                for (Listener.Sound sound : soundsSince(before)) heardProbe.add(new int[]{0, sound.tone});
                tracker.advance(probe, true, heardProbe);
                probeCount++;
            }
            if (tracker.states.isEmpty()) {
                chat("RNG state lost while probing; retrying.");
                first = false;
                continue;
            }
            step = 5;
            long serverNow = Listener.currentTick();
            long stateAbs = origin + tracker.tick;
            // Simulator label L is real tick L-1-d; the state is just before real tick L-d.
            long stateTime = worldTime + ((stateAbs - d) - serverNow);
            for (Simulator sim : tracker.states) {
                sim.profession = profession;
                sim.career = career;
                sim.level = level;
                sim.offers = current.size();
                sim.disabledOffers = disabled;
                sim.toolUses = uses;
                sim.maxTradeUses = maxUses;
                sim.hasSkyLight = skyLight;
                sim.raining = raining;
                sim.biomeCanRain = biomeRain;
                sim.playerClose3 = near3;
                sim.otherClose3 = others;
                sim.worldTime = stateTime;
                sim.timeStopped = !dayCycle;
            }
            int from = tracker.tick;
            int minGap = (int) Math.max(24L, (Listener.currentTick() + 12L) - (origin + from));
            long searchStart = System.nanoTime();
            Searcher.Plan plan = Searcher.search(tracker.states, from, minGap, VillagerRng.minutes * 1200,
                    objective, maxCandidates, current, d);
            int rejected = 0;
            while (plan != null && !stop && (origin + plan.tick) < Listener.currentTick() + 12L && rejected++ < 10) {
                int minGap2 = (int) Math.max(plan.tick - from + 1,
                        (Listener.currentTick() + 12L) - (origin + from));
                plan = Searcher.search(tracker.states, from, minGap2, VillagerRng.minutes * 1200,
                        objective, maxCandidates, current, d);
            }
            System.out.println("[VillagerRNG] plan search " + (System.nanoTime() - searchStart) / 1000000L
                    + " ms, states=" + tracker.states.size() + ", probes=" + probeCount + ", from=" + from);
            if (plan == null) {
                chat("No suitable trade found in " + VillagerRng.minutes + " minutes; retrying.");
                sleep(2000);
                first = false;
                continue;
            }
            long tradeTick = origin + plan.tick;
            double waitSeconds = Math.max(0L, tradeTick - Listener.currentTick()) / 20.0;
            chat(String.format("Plan: trade in %.1f s at tick +%d, new trades at +%d; possible offers: %s",
                    waitSeconds, plan.tick, plan.generates, plan.candidates));
            step = 6;
            if (tradeTick < Listener.currentTick() + 12L) {
                chat("Plan tick already passed; retrying.");
                first = false;
                continue;
            }
            waitUntil(tradeTick - 8L);
            final int depositSlot = VillagerRng.inGame(Game::emptyPlayerSlot);
            final CPacketClickWindow[] packets = new CPacketClickWindow[4];
            final Packet<?>[] closePacket = new Packet<?>[1];
            if (!ready()) {
                chat("Trade slots not ready; retrying.");
                first = false;
                continue;
            }
            Boolean prepared = VillagerRng.inGame(() -> {
                if (!Game.cursorEmpty()) return false;
                packets[0] = Game.prepareClick(0);
                packets[1] = Game.prepareClick(0);
                packets[2] = Game.prepareClick(2);
                packets[3] = Game.prepareClick(depositSlot);
                closePacket[0] = Game.closePacket();
                return true;
            });
            if (prepared == null || !prepared) {
                chat("Could not prepare the trade; retrying.");
                first = false;
                continue;
            }
            failed = false;
            if (!sendAt(packets[0], null, tradeTick - 4L)) failed = true;
            else if (!sendAt(packets[1], null, tradeTick)) failed = true;
            else if (!sendAt(packets[2], null, tradeTick + 1L)) failed = true;
            else if (!sendAt(packets[3], closePacket[0], tradeTick + 2L)) failed = true;
            if (!failed) {
                try {
                    VillagerRng.inGame(() -> {
                        Game.closeLocal();
                        return null;
                    });
                } catch (RuntimeException e) {
                    failed = true;
                }
            }
            if (failed) {
                chat("Plan timing missed; retrying.");
                first = false;
                continue;
            }
            step = 7;
            // The villager only counts the 40-tick reset timer down while the trade GUI is
            // closed (isTrading() false), and the server does not tick while the game is paused.
            // Wait in server ticks for the tick that generates the new offers, then reopen.
            waitUntil(Math.max(origin + plan.generates, tradeTick + 41L) + 3L);
            List<Offers.Offer> newOffers = null;
            for (int k = 0; k < 3 && !stop; ++k) {
                if (k > 0) {
                    closeGui();
                    waitUntil(Listener.currentTick() + 20L);
                }
                if (!open()) break;
                List<Offers.Offer> visible = new ArrayList<Offers.Offer>(Listener.offers);
                if (visible.size() > current.size()) {
                    newOffers = visible;
                    break;
                }
                // Not generated yet: close the GUI again so the reset timer keeps running.
            }
            if (stop) throw new InterruptedException("stopped");
            if (newOffers == null) {
                chat("No new offer after the trade; retrying.");
                closeGui();
                sleep(2000);
                first = false;
                continue;
            }
            List<Offers.Offer> added = new ArrayList<Offers.Offer>(
                    newOffers.subList(current.size(), newOffers.size()));
            for (Offers.Offer o : added) {
                if (objective.matches(o)) {
                    chat("Success on attempt " + attempt + ": " + o);
                    return;
                }
            }
            chat("Got " + added + (plan.candidates.equals(added) ? " (predicted)"
                    : " (not predicted, expected " + plan.candidates + ")"));
            sleep(2000);
            first = false;
        }
    }
}
