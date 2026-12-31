package villagerrng;

import java.util.ArrayList;
import java.util.List;

/** Searches future ticks where a trade use generates an offer that matches the objective. */
public final class Buscador {
    private Buscador() {
    }

    public interface Objetivo {
        boolean vale(Ofertas.Oferta oferta);
    }

    static boolean nueva(Ofertas.Oferta oferta, List<Ofertas.Oferta> actuales) {
        for (Ofertas.Oferta o : actuales) {
            if (o.equals(oferta)) return false;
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
    public static Simulador jugada(Simulador sim, int[] out, int d) {
        Simulador s = sim.copia();
        long start = s.ticks;
        if (s.tick() >= 0) return null;
        int t1 = s.clic();
        if (t1 < 0) return null;
        for (int i = 0; i < 1 + d; ++i) {
            if (s.tick() >= 0) return null;
        }
        int t2 = s.comerciar(true);
        s.tick();
        s.cerrar();
        for (int i = 0; i < 60 && s.generada == null && !s.perdido; ++i) {
            s.tick();
        }
        if (s.perdido || s.generada == null) return null;
        out[0] = t1;
        out[1] = t2;
        if (out.length > 2) out[2] = (int) (s.ticks - start);
        return s;
    }

    public static Plan buscar(List<Simulador> estados, int desde, int minGap, int horizonte,
                              Objetivo objetivo, int maxCandidatas, List<Ofertas.Oferta> actuales,
                              int d) {
        ArrayList<Simulador> sims = new ArrayList<Simulador>();
        for (Simulador s : estados) sims.add(s.copia());
        for (int i = desde + 1; i <= desde + horizonte; ++i) {
            if (i - desde >= minGap) {
                Plan plan = probar(sims, i, objetivo, maxCandidatas, actuales, d);
                if (plan != null) return plan;
            }
            for (Simulador s : sims) s.tick();
        }
        return null;
    }

    static Plan probar(List<Simulador> sims, int tick, Objetivo objetivo, int maxCandidatas,
                       List<Ofertas.Oferta> actuales, int d) {
        List<Ofertas.Oferta> primera = null;
        int t1 = -1, t2 = -1, genera = -1;
        int[] out = new int[3];
        for (Simulador s : sims) {
            Simulador despues = jugada(s, out, d);
            if (despues == null) return null;
            List<Ofertas.Oferta> cand = despues.generada.candidatas;
            if (primera == null) {
                if (cand.size() > maxCandidatas) return null;
                Ofertas.Oferta elegida = elegida(cand, objetivo, actuales);
                if (elegida == null) return null;
                primera = cand;
                t1 = out[0];
                t2 = out[1];
                // Simulator label of generation is (tick - 1) + out[2]; real tick is label - 1 - d.
                genera = tick - 2 + out[2] - d;
            } else if (!cand.equals(primera) || out[0] != t1 || out[1] != t2) {
                return null;
            }
        }
        if (primera == null) return null;
        Plan plan = new Plan(tick, t1, t2, primera);
        plan.genera = genera;
        plan.segura = elegida(primera, objetivo, actuales);
        return plan;
    }

    static Ofertas.Oferta elegida(List<Ofertas.Oferta> list, Objetivo objetivo, List<Ofertas.Oferta> actuales) {
        for (Ofertas.Oferta o : list) {
            if (objetivo.vale(o) && nueva(o, actuales)) return o;
        }
        return null;
    }

    public static final class Plan {
        public final int tick;
        public final int tono;
        public final int tonoComercio;
        public final List<Ofertas.Oferta> candidatas;
        public Ofertas.Oferta segura;
        public int margen;
        public double probabilidad = 1.0;
        public int genera = -1;

        Plan(int tick, int tono, int tonoComercio, List<Ofertas.Oferta> candidatas) {
            this.tick = tick;
            this.tono = tono;
            this.tonoComercio = tonoComercio;
            this.candidatas = candidatas;
        }
    }
}
