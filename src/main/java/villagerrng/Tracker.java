package villagerrng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

/** Tracks the set of simulator states that match the sounds heard in game. */
public final class Tracker {
    public List<Simulator> states;
    public int tick;

    public Tracker(List<Simulator> list, int tick) {
        this.states = new ArrayList<Simulator>(list);
        this.tick = tick;
    }

    static String key(Simulator s) {
        return s.seed + " " + s.ls + " " + s.tc % 3 + " " + s.trading + " " + s.lookActive + " "
                + (s.lookActive ? s.look : 0) + " " + s.watchingPlayer + " " + (s.watchingPlayer ? s.lookPlayer : 0)
                + " " + s.watchingEntity + " " + (s.watchingEntity ? s.lookEntity : 0) + " " + s.randomTickDivider
                + " " + s.resetTimer + " " + s.needsInit;
    }

    public boolean unique() {
        HashSet<String> set = new HashSet<String>();
        for (Simulator s : states) set.add(key(s));
        return set.size() <= 1;
    }

    public void compact() {
        LinkedHashMap<String, Simulator> map = new LinkedHashMap<String, Simulator>();
        for (Simulator s : states) map.putIfAbsent(key(s), s);
        states = new ArrayList<Simulator>(map.values());
    }

    /** Sounds must be in arrival order; only the tones are compared (same order as the simulation). */
    public void advance(int n, boolean click, List<int[]> sounds) {
        ArrayList<Integer> expected = new ArrayList<Integer>();
        for (int[] s : sounds) expected.add(s[1]);
        ArrayList<Simulator> next = new ArrayList<Simulator>();
        for (Simulator s : states) {
            Simulator sim = s.copy();
            ArrayList<Integer> heard = new ArrayList<Integer>();
            for (int i = tick + 1; i <= n; ++i) {
                int tone = sim.tick();
                if (tone >= 0) heard.add(tone);
            }
            if (click) {
                int tone = sim.click();
                if (tone >= 0) heard.add(tone);
            }
            if (!heard.equals(expected) || sim.lost) continue;
            next.add(sim);
        }
        states = next;
        tick = n;
        compact();
    }

    public int bestProbe(int n, int max) {
        ArrayList<Simulator> sims = new ArrayList<Simulator>();
        for (Simulator s : states) sims.add(s.copy());
        int best = -1;
        int bestMax = states.size();
        for (int i = tick + 1; i <= tick + max; ++i) {
            if (i - tick >= n) {
                HashMap<Integer, Integer> count = new HashMap<Integer, Integer>();
                for (Simulator s : sims) {
                    Simulator c = s.copy();
                    int a = c.tick();
                    int b = c.click();
                    count.merge(a * 1000 + b, 1, Integer::sum);
                }
                int mx = Collections.max(count.values());
                if (mx < bestMax) {
                    bestMax = mx;
                    best = i;
                    if (mx == 1) break;
                }
            }
            for (Simulator s : sims) s.tick();
        }
        return best;
    }
}
