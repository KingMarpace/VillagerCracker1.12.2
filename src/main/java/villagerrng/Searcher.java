package villagerrng;

import java.util.ArrayList;
import java.util.List;

/** Searches future ticks where a trade use generates an offer that matches the objective. */
public final class Searcher {
    private Searcher() {
    }

    public interface Objective {
        boolean matches(Offers.Offer offer);
    }

    /** Objective that requires every contained objective to match a distinct offer. */
    public static final class MultiObjective implements Objective {
        public final List<Objective> objectives = new ArrayList<Objective>();

        public MultiObjective(List<Objective> objs) {
            if (objs != null) objectives.addAll(objs);
        }

        @Override
        public boolean matches(Offers.Offer offer) {
            for (Objective o : objectives) {
                if (o.matches(offer)) return true;
            }
            return false;
        }
    }

    static boolean isNew(Offers.Offer offer, List<Offers.Offer> current) {
        for (Offers.Offer o : current) {
            if (o.equals(offer)) return false;
        }
        return true;
    }

    /**
     * Simulates the clicks of a plan at put-back tick X (real server ticks):
     * tick X-4 pick-up slot 0 (tone only when the offer has a second payment item, d=4),
     * tick X put-back slot 0 (tone only for one payment item, d=0),
     * tick X+1 click slot 2 (trade tone), tick X+2 close GUI,
     * then the 40-tick reset and generation.
     * Simulator tick label L stands for real tick L-1-d, and a simulator click at
     * label L stands for the real click at tick L-d.
     * out[0] = tone of the first click, out[1] = trade tone, out[2] = ticks from entry
     * (label X-1) to the tick that generated the new offers.
     * Returns the simulator after generation or null.
     */
    public static Simulator play(Simulator sim, int[] out, int d) {
        Simulator s = sim.copy();
        long start = s.ticks;
        if (s.tick() >= 0) return null;
        int t1 = s.click();
        if (t1 < 0) return null;
        for (int i = 0; i < 1 + d; ++i) {
            if (s.tick() >= 0) return null;
        }
        int t2 = s.trade(true);
        s.tick();
        s.close();
        for (int i = 0; i < 60 && s.generated == null && !s.lost; ++i) {
            s.tick();
        }
        if (s.lost || s.generated == null) return null;
        out[0] = t1;
        out[1] = t2;
        if (out.length > 2) out[2] = (int) (s.ticks - start);
        return s;
    }

    public static Plan search(List<Simulator> states, int from, int minGap, int horizon,
                              Objective objective, int maxCandidates, List<Offers.Offer> current,
                              int d) {
        ArrayList<Simulator> sims = new ArrayList<Simulator>();
        for (Simulator s : states) sims.add(s.copy());
        for (int i = from + 1; i <= from + horizon; ++i) {
            if (i - from >= minGap) {
                Plan plan = tryTick(sims, i, objective, maxCandidates, current, d);
                if (plan != null) return plan;
            }
            for (Simulator s : sims) s.tick();
        }
        return null;
    }

    static Plan tryTick(List<Simulator> sims, int tick, Objective objective, int maxCandidates,
                        List<Offers.Offer> current, int d) {
        List<Offers.Offer> first = null;
        int t1 = -1, t2 = -1, generates = -1;
        int[] out = new int[3];
        for (Simulator s : sims) {
            Simulator after = play(s, out, d);
            if (after == null) return null;
            List<Offers.Offer> cand = after.generated.candidates;
            if (first == null) {
                if (cand.size() > maxCandidates) return null;
                Offers.Offer chosen = chosen(cand, objective, current);
                if (chosen == null) return null;
                first = cand;
                t1 = out[0];
                t2 = out[1];
                // Simulator label of generation is (tick - 1) + out[2]; real tick is label - 1 - d.
                generates = tick - 2 + out[2] - d;
            } else if (!cand.equals(first) || out[0] != t1 || out[1] != t2) {
                return null;
            }
        }
        if (first == null) return null;
        Plan plan = new Plan(tick, t1, t2, first);
        plan.generates = generates;
        plan.safe = chosen(first, objective, current);
        return plan;
    }

    static Offers.Offer chosen(List<Offers.Offer> list, Objective objective, List<Offers.Offer> current) {
        List<Objective> reqs;
        if (objective instanceof MultiObjective) {
            reqs = ((MultiObjective) objective).objectives;
        } else {
            reqs = new ArrayList<Objective>();
            reqs.add(objective);
        }
        if (reqs.isEmpty()) return null;
        // Every required objective must match a distinct new offer in the list.
        boolean[] used = new boolean[list.size()];
        for (Objective obj : reqs) {
            int found = -1;
            for (int i = 0; i < list.size(); ++i) {
                if (used[i]) continue;
                Offers.Offer o = list.get(i);
                if (obj.matches(o) && isNew(o, current)) {
                    found = i;
                    break;
                }
            }
            if (found < 0) return null;
            used[found] = true;
        }
        for (Offers.Offer o : list) {
            if (objective.matches(o) && isNew(o, current)) return o;
        }
        return null;
    }

    public static final class Plan {
        public final int tick;
        public final int tone;
        public final int tradeTone;
        public final List<Offers.Offer> candidates;
        public Offers.Offer safe;
        public int margin;
        public double probability = 1.0;
        public int generates = -1;

        Plan(int tick, int tone, int tradeTone, List<Offers.Offer> candidates) {
            this.tick = tick;
            this.tone = tone;
            this.tradeTone = tradeTone;
            this.candidates = candidates;
        }
    }
}
