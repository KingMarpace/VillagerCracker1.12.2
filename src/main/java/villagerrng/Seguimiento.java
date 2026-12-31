package villagerrng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

/** Tracks the set of simulator states that match the sounds heard in game. */
public final class Seguimiento {
    public List<Simulador> estados;
    public int tick;

    public Seguimiento(List<Simulador> list, int tick) {
        this.estados = new ArrayList<Simulador>(list);
        this.tick = tick;
    }

    static String clave(Simulador s) {
        return s.seed + " " + s.ls + " " + s.tc % 3 + " " + s.cliente + " " + s.lookActivo + " "
                + (s.lookActivo ? s.look : 0) + " " + s.mirando + " " + (s.mirando ? s.lookJugador : 0)
                + " " + s.mirarEnt + " " + (s.mirarEnt ? s.lookEnt : 0) + " " + s.bq + " " + s.bv
                + " " + s.pendiente;
    }

    public boolean unico() {
        HashSet<String> set = new HashSet<String>();
        for (Simulador s : estados) set.add(clave(s));
        return set.size() <= 1;
    }

    public void compactar() {
        LinkedHashMap<String, Simulador> map = new LinkedHashMap<String, Simulador>();
        for (Simulador s : estados) map.putIfAbsent(clave(s), s);
        estados = new ArrayList<Simulador>(map.values());
    }

    /** Sounds must be in arrival order; only the tones are compared (same order as the simulation). */
    public void avanzar(int n, boolean click, List<int[]> sonidos) {
        ArrayList<Integer> esperado = new ArrayList<Integer>();
        for (int[] s : sonidos) esperado.add(s[1]);
        ArrayList<Simulador> nuevo = new ArrayList<Simulador>();
        for (Simulador s : estados) {
            Simulador sim = s.copia();
            ArrayList<Integer> oido = new ArrayList<Integer>();
            for (int i = tick + 1; i <= n; ++i) {
                int tono = sim.tick();
                if (tono >= 0) oido.add(tono);
            }
            if (click) {
                int tono = sim.clic();
                if (tono >= 0) oido.add(tono);
            }
            if (!oido.equals(esperado) || sim.perdido) continue;
            nuevo.add(sim);
        }
        estados = nuevo;
        tick = n;
        compactar();
    }

    public int mejorSonda(int n, int max) {
        ArrayList<Simulador> sims = new ArrayList<Simulador>();
        for (Simulador s : estados) sims.add(s.copia());
        int mejor = -1;
        int mejorMax = estados.size();
        for (int i = tick + 1; i <= tick + max; ++i) {
            if (i - tick >= n) {
                HashMap<Integer, Integer> cuenta = new HashMap<Integer, Integer>();
                for (Simulador s : sims) {
                    Simulador c = s.copia();
                    int a = c.tick();
                    int b = c.clic();
                    cuenta.merge(a * 1000 + b, 1, Integer::sum);
                }
                int mx = Collections.max(cuenta.values());
                if (mx < mejorMax) {
                    mejorMax = mx;
                    mejor = i;
                    if (mx == 1) break;
                }
            }
            for (Simulador s : sims) s.tick();
        }
        return mejor;
    }
}
