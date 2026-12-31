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
     * Simulates: tick X click slot 0 (tone), tick X+1 click slot 2 (trade tone),
     * tick X+2 close GUI, then wait for trade reset and generation.
     * Returns the simulator after generation or null.
     */
    public static Simulador jugada(Simulador sim, int[] out) {
        Simulador s = sim.copia();
        long start = s.ticks;
        if (s.tick() >= 0) return null;
        int t1 = s.clic();
        if (t1 < 0) return null;
        if (s.tick() >= 0) return null;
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
                              Objetivo objetivo, int maxCandidatas, List<Ofertas.Oferta> actuales) {
        ArrayList<Simulador> sims = new ArrayList<Simulador>();
        for (Simulador s : estados) sims.add(s.copia());
        for (int i = desde + 1; i <= desde + horizonte; ++i) {
            if (i - desde >= minGap) {
                Plan plan = probar(sims, i, objetivo, maxCandidatas, actuales);
                if (plan != null) return plan;
            }
            for (Simulador s : sims) s.tick();
        }
        return null;
    }

    static Plan probar(List<Simulador> sims, int tick, Objetivo objetivo, int maxCandidatas,
                       List<Ofertas.Oferta> actuales) {
        List<Ofertas.Oferta> primera = null;
        int t1 = -1, t2 = -1, genera = -1;
        int[] out = new int[3];
        for (Simulador s : sims) {
            Simulador despues = jugada(s, out);
            if (despues == null) return null;
            List<Ofertas.Oferta> cand = despues.generada.candidatas;
            if (primera == null) {
                if (cand.size() > maxCandidatas) return null;
                Ofertas.Oferta elegida = elegida(cand, objetivo, actuales);
                if (elegida == null) return null;
                primera = cand;
                t1 = out[0];
                t2 = out[1];
                genera = tick - 1 + out[2];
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
