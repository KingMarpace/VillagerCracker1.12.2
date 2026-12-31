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
    static final int ESPACIADO = 31;
    /** Send the click this many ms after the start of the previous server tick. */
    static final long ENVIO_MS = 8L;
    /** Remote mode: how late after the planned send time a click is still sent. */
    static final long MARGEN_TARDIO_NS = 10_000_000L;
    final String objetivo;
    final int maxCandidatas;
    volatile boolean parar;
    EntityVillager aldeano;
    double[] sitio;
    volatile int intento;
    volatile int paso;

    public Control(String objetivo, int maxCandidatas) {
        this.objetivo = objetivo;
        this.maxCandidatas = maxCandidatas;
    }

    static void chat(String s) {
        try {
            VillagerRng.chat(s);
        } catch (Throwable t) {
            System.out.println("[VillagerRNG] " + s);
        }
    }

    void dormir(long ms) throws InterruptedException {
        long fin = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < fin) {
            if (parar) throw new InterruptedException("stopped");
            Thread.sleep(Math.min(50L, Math.max(1L, fin - System.currentTimeMillis())));
        }
    }

    void esperarHasta(long tick) throws InterruptedException {
        while (Escucha.tickActual() < tick) {
            if (parar) throw new InterruptedException("stopped");
            Thread.sleep(1L);
        }
    }

    /** Waits until server tick 'tick' has started. False on timeout. */
    boolean esperarInicio(long tick) throws InterruptedException {
        long limite = System.nanoTime() + 2_000_000_000L;
        while (Escucha.tickActual() < tick) {
            if (parar) throw new InterruptedException("stopped");
            if (System.nanoTime() > limite) return false;
            Thread.sleep(1L);
        }
        return true;
    }

    /**
     * Remote mode: waits until the estimated send time for tick 'tickPrev' with 'offsetNs'.
     * Returns that nanoTime, or Long.MIN_VALUE when the clock is not fresh or time is gone.
     */
    long esperarEnvio(long tickPrev, long offsetNs) throws InterruptedException {
        while (true) {
            if (parar) throw new InterruptedException("stopped");
            if (!Escucha.relojFresco()) return Long.MIN_VALUE;
            long ini = Escucha.horaInicio(tickPrev);
            if (ini == 0L) return Long.MIN_VALUE;
            long objetivo = ini + offsetNs;
            long ahora = System.nanoTime();
            long resto = objetivo - ahora;
            if (resto <= 0L) return objetivo;
            if (resto > 25_000_000L) {
                Thread.sleep(Math.max(1L, Math.min(20L, (resto - 20_000_000L) / 1_000_000L)));
            } else {
                Thread.yield();
            }
        }
    }

    /**
     * Sends a click packet during server tick (tick-1), so the server processes it at the
     * start of server tick 'tick' (before the villager ticks).
     */
    boolean enviarEn(Packet<?> pkt, Packet<?> extra, long tick) throws InterruptedException {
        long prev = tick - 1L;
        if (Escucha.esRemoto()) {
            long objetivo = esperarEnvio(prev, Escucha.offsetEnvioNs());
            if (objetivo == Long.MIN_VALUE) return false;
            if (System.nanoTime() - objetivo > MARGEN_TARDIO_NS) return false;
            Juego.enviar(pkt);
            if (extra != null) Juego.enviar(extra);
            return true;
        }
        if (!esperarInicio(prev)) return false;
        long ini = Escucha.horaInicio(prev);
        if (ini == 0L) return false;
        long objetivo = ini + ENVIO_MS * 1_000_000L;
        long ahora = System.nanoTime();
        if (ahora < objetivo) {
            long resto = objetivo - ahora;
            if (resto > 2_000_000L) Thread.sleep(Math.min(30L, (resto - 1_000_000L) / 1_000_000L));
            while (System.nanoTime() < objetivo) {
                if (parar) throw new InterruptedException("stopped");
                Thread.yield();
            }
        }
        if (Escucha.srvTick != prev) return false;
        if (System.nanoTime() > ini + 38_000_000L) return false;
        Juego.enviar(pkt);
        if (extra != null) Juego.enviar(extra);
        return true;
    }

    /** Waits until the client trade container matches the resting state (slots 0 and 2 filled). */
    boolean listo() throws InterruptedException {
        long fin = System.currentTimeMillis() + 2000L;
        while (System.currentTimeMillis() < fin) {
            if (parar) throw new InterruptedException("stopped");
            Boolean b = VillagerRng.enJuego(() -> Juego.cursorVacio()
                    && Juego.enCasilla(0) != null && Juego.enCasilla(2) != null);
            if (b != null && b) return true;
            Thread.sleep(20L);
        }
        return false;
    }

    /** Prepares a click on the client thread and sends it to be processed at server tick 'tick'. */
    boolean clicEn(int slot, long tick) throws InterruptedException {
        CPacketClickWindow pk;
        try {
            pk = VillagerRng.enJuego(() -> Juego.prepararClic(slot));
        } catch (RuntimeException e) {
            return false;
        }
        if (pk == null) return false;
        return enviarEn(pk, null, tick);
    }

    /** Pick up the payment from slot 0 at tick-4 (silent) and put it back at tick (tone). */
    boolean pareja(long tick) throws InterruptedException {
        if (!listo()) return false;
        return clicEn(0, tick - 4L) && clicEn(0, tick);
    }

    boolean cerca(Escucha.Sonido s) {
        double dx = s.x - sitio[0], dy = s.y - sitio[1], dz = s.z - sitio[2];
        return dx * dx + dy * dy + dz * dz < 4.0;
    }

    List<Escucha.Sonido> sonidosDesde(int idx) {
        List<Escucha.Sonido> out = new ArrayList<Escucha.Sonido>();
        List<Escucha.Sonido> copy;
        synchronized (Escucha.sonidos) {
            copy = new ArrayList<Escucha.Sonido>(
                    Escucha.sonidos.subList(Math.min(idx, Escucha.sonidos.size()), Escucha.sonidos.size()));
        }
        for (Escucha.Sonido s : copy) {
            if (cerca(s)) out.add(s);
        }
        return out;
    }

    boolean abrir() throws InterruptedException {
        for (int i = 0; i < 5; ++i) {
            if (Boolean.TRUE.equals(VillagerRng.enJuego(Juego::comercioAbierto))) return true;
            int n = Escucha.listas;
            VillagerRng.enJuego(() -> {
                Juego.interactuar(aldeano);
                return null;
            });
            for (int j = 0; j < 60 && Escucha.listas == n; ++j) dormir(50);
            dormir(300);
            if (Escucha.listas > n && Boolean.TRUE.equals(VillagerRng.enJuego(Juego::comercioAbierto))) {
                return true;
            }
            dormir(1000);
        }
        return false;
    }

    void cerrar() throws InterruptedException {
        VillagerRng.enJuego(() -> {
            Juego.cerrarMenu();
            return null;
        });
        dormir(500);
    }

    /** Closes the trade GUI on the client; the server processes the close on the next tick. */
    void cerrarGui() throws InterruptedException {
        if (!Boolean.TRUE.equals(VillagerRng.enJuego(Juego::comercioAbierto))) return;
        VillagerRng.enJuego(() -> {
            Juego.cerrarMenu();
            return null;
        });
        esperarHasta(Escucha.tickActual() + 2L);
    }

    static boolean poner(int id, int count, int dest) {
        int slot = Juego.buscarEnInventario(id, count);
        if (slot < 0) return false;
        Juego.clic(slot);
        Juego.clic(dest);
        return Juego.cursorVacio();
    }

    boolean prepararCompra(final Ofertas.Oferta o) {
        Boolean r = VillagerRng.enJuego(() -> {
            if (!Juego.cursorVacio()) return false;
            if (!poner(o.id1, o.n1, 0)) return false;
            if (o.id2 >= 0 && !poner(o.id2, o.n2, 1)) return false;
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
    void calibrarRemoto() throws InterruptedException {
        long lo = -120_000_000L;
        long hi = 40_000_000L;
        boolean ok = true;
        for (int it = 0; it < 7 && ok && !parar; ++it) {
            long x = (lo + hi) / 2L;
            CPacketClickWindow pk;
            try {
                pk = VillagerRng.enJuego(() -> Juego.prepararClic(0));
            } catch (RuntimeException e) {
                ok = false;
                break;
            }
            if (pk == null) {
                ok = false;
                break;
            }
            int antes = Escucha.confirmaciones;
            long M = Escucha.tickActual();
            if (M == 0L) {
                ok = false;
                break;
            }
            long objetivo = Escucha.horaInicio(M) + x;
            while (objetivo < System.nanoTime() + 60_000_000L) {
                ++M;
                objetivo = Escucha.horaInicio(M) + x;
            }
            long obj = esperarEnvio(M, x);
            if (obj == Long.MIN_VALUE) {
                ok = false;
                break;
            }
            Juego.enviar(pk);
            long limite = System.nanoTime() + 1_500_000_000L;
            while (Escucha.confirmaciones == antes && System.nanoTime() < limite) {
                if (parar) throw new InterruptedException("stopped");
                Thread.sleep(1L);
            }
            if (Escucha.confirmaciones == antes) {
                ok = false;
                break;
            }
            long F = Escucha.ultimaConfirmacion;
            long label = Escucha.tickServidorEn(F);
            if (label <= M) lo = x;
            else hi = x;
        }
        if (parar) throw new InterruptedException("stopped");
        if (ok) {
            long x = (lo + hi) / 2L;
            long offset = 25_000_000L + x;
            Escucha.fijarEnvioRemoto(offset);
            System.out.println(String.format(
                    "[VillagerRNG] remote calibration: RTT ~ %.1f ms, send offset %.1f ms",
                    (25.0 - x / 1e6), offset / 1e6));
        } else {
            int ping = -1;
            try {
                ping = VillagerRng.enJuego(Juego::ping);
            } catch (RuntimeException ignored) {
            }
            long rtt = ping > 0 ? ping * 1_000_000L : 20_000_000L;
            long offset = 50_000_000L - rtt;
            Escucha.fijarEnvioRemoto(offset);
            System.out.println(String.format(
                    "[VillagerRNG] remote calibration failed (tab ping %d ms); using send offset %.1f ms",
                    ping, offset / 1e6));
        }
    }

    @Override
    public void run() {
        try {
            correr();
        } catch (InterruptedException e) {
            chat("Stopped.");
        } catch (Throwable t) {
            chat("Error: " + t);
            t.printStackTrace();
        } finally {
            VillagerRng.control = null;
        }
    }

    void correr() throws Exception {
        final String nombre = objetivo;
        final Buscador.Objetivo obj = Objetivos.porNombre(nombre);
        long finSrv = System.currentTimeMillis() + 1500L;
        boolean sp = Boolean.TRUE.equals(VillagerRng.enJuego(Juego::esSingleplayer));
        if (sp) {
            while (Escucha.srvTick == 0L && System.currentTimeMillis() < finSrv && !parar) {
                Thread.sleep(20L);
            }
            if (Escucha.srvTick == 0L) {
                chat("The singleplayer server tick clock is not ready; press F7 again in a moment.");
                return;
            }
        } else {
            long finRem = System.currentTimeMillis() + 5000L;
            while (!Escucha.remotoListo() && System.currentTimeMillis() < finRem && !parar) {
                Thread.sleep(20L);
            }
            if (!Escucha.remotoListo()) {
                chat("Remote server clock not ready. Wait a few seconds and press F7 again.");
                return;
            }
        }
        aldeano = VillagerRng.enJuego(Juego::aldeanoCercano);
        if (aldeano == null) {
            chat("No villager within 16 blocks.");
            return;
        }
        sitio = VillagerRng.enJuego(() -> Juego.posicion(aldeano));
        final int prof = VillagerRng.enJuego(() -> Juego.profesion(aldeano));
        double dist = VillagerRng.enJuego(() -> Juego.distancia(Juego.jugador(), aldeano));
        if (dist > 4.0) {
            chat("Move within 4 blocks of the villager (" + String.format("%.1f", dist) + " blocks).");
            return;
        }
        chat("Target: " + Objetivos.descripcion(nombre) + " (profession id " + prof + ")");
        int intento = 0;
        boolean primero = true;
        while (!parar) {
            ++intento;
            this.intento = intento;
            if (!primero) {
                cerrar();
                dormir(2000);
            }
            primero = false;
            if (!abrir()) {
                chat("Could not open the trade GUI.");
                return;
            }
            List<Ofertas.Oferta> actuales = new ArrayList<Ofertas.Oferta>(Escucha.ofertas);
            final int gastadas = Escucha.gastadas;
            final int usos = Escucha.usos;
            final int maxUsos = Escucha.maxUsos;
            if (actuales.isEmpty()) {
                chat("No offers visible; waiting...");
                dormir(1000);
                primero = false;
                continue;
            }
            Ofertas.Oferta ya = Objetivos.actual(nombre, actuales);
            if (ya != null) {
                chat("Offer already available: " + ya);
                return;
            }
            Ofertas.Oferta ultima = actuales.get(actuales.size() - 1);
            if (!Objetivos.comerciable(ultima)) {
                chat("Last offer needs more than 64 items: " + ultima);
                return;
            }
            chat("Attempt " + intento + ": last offer = " + ultima);
            // With a second payment item the pick-up click plays the tone (4 ticks before the
            // put-back click); with one payment item only the put-back click plays it.
            final int d = ultima.id2 >= 0 ? 4 : 0;
            int[] cl = Ofertas.detectar(VillagerRegistry.getById(prof), actuales);
            final int carrera = cl[0], nivel = cl[1];
            final int idx = actuales.size() - 1;
            VillagerRng.enJuego(() -> {
                Juego.elegirOferta(idx);
                return null;
            });
            dormir(300);
            if (Escucha.esRemoto()) calibrarRemoto();
            if (!prepararCompra(ultima)) {
                chat("Missing items in inventory to fill slots 0/1 for: " + ultima);
                return;
            }
            if (!listo()) {
                chat("Result slot is empty; retrying.");
                primero = false;
                dormir(1000);
                continue;
            }
            paso = 1;
            // Give the placement click time to play its sound and reset the sound timer.
            dormir(250);
            long W = Escucha.tickActual() + 28L;
            int s0 = Escucha.sonidos.size();
            boolean fallo = false;
            boolean caliente = false;
            for (int tries = 0; tries < 4 && !caliente && !fallo && !parar; ++tries) {
                long target = W + (long) ESPACIADO * tries;
                if (!pareja(target)) {
                    fallo = true;
                    break;
                }
                esperarHasta(target + 10L);
                if (!sonidosDesde(s0).isEmpty()) {
                    W = target;
                    caliente = true;
                }
            }
            if (fallo) {
                chat("Click timing miss; retrying.");
                primero = false;
                continue;
            }
            if (!caliente) {
                chat("No answer from the villager; retrying.");
                primero = false;
                continue;
            }
            s0 = Escucha.sonidos.size();
            paso = 2;
            long[] esp = new long[21];
            for (int i = 0; i < 21; ++i) esp[i] = W + (long) ESPACIADO * (i + 1L);
            for (int i = 0; i < 21 && !fallo; ++i) {
                if (!pareja(esp[i])) fallo = true;
            }
            if (fallo) {
                chat("Click timing miss; retrying.");
                primero = false;
                continue;
            }
            List<Escucha.Sonido> rec = sonidosDesde(s0);
            long finEspera = esp[20] + 12L;
            while (rec.size() < 21 && Escucha.tickActual() < finEspera && !parar) {
                dormir(20L);
                rec = sonidosDesde(s0);
            }
            if (rec.size() != 21) {
                chat("Heard " + rec.size() + " probe sounds instead of 21; retrying.");
                primero = false;
                continue;
            }
            long[] ticks = new long[21];
            float[] pitches = new float[21];
            int[] tonos = new int[21];
            StringBuilder diag = new StringBuilder();
            for (int i = 0; i < 21; ++i) {
                ticks[i] = esp[i];
                pitches[i] = rec.get(i).pitch;
                tonos[i] = rec.get(i).tono;
                long off = rec.get(i).serverTick - esp[i];
                if (i > 0) diag.append(' ');
                diag.append(off);
            }
            System.out.println("[VillagerRNG] probe sound tick offset from click: " + diag
                    + " (expected " + (-d) + ")");
            long[] tk = new long[8];
            float[] pi = new float[8];
            System.arraycopy(ticks, 0, tk, 0, 8);
            System.arraycopy(pitches, 0, pi, 0, 8);
            paso = 3;
            Set<Long> seeds = new LinkedHashSet<Long>(Cracker.crack(tk, pi, 2, 5));
            if (seeds.isEmpty()) seeds = Cracker.crack(tk, pi, 2, 6);
            if (seeds.isEmpty()) {
                chat("Could not crack the seed; retrying.");
                primero = false;
                continue;
            }
            long origin = ticks[7];
            long hora = VillagerRng.enJuego(Juego::horaMundo);
            boolean cielo = Boolean.TRUE.equals(VillagerRng.enJuego(Juego::conCielo));
            boolean lluvia = Boolean.TRUE.equals(VillagerRng.enJuego(Juego::llueve));
            boolean bioma = Boolean.TRUE.equals(VillagerRng.enJuego(Juego::puedeLlover));
            boolean otros = Boolean.TRUE.equals(VillagerRng.enJuego(() -> Juego.otroVillagerCerca3(aldeano, 3.0)));
            boolean cerca3 = dist <= 3.0;
            boolean ciclo = Boolean.TRUE.equals(VillagerRng.enJuego(Juego::cicloDia));
            List<Simulador> estados = new ArrayList<Simulador>();
            for (long seed : seeds) {
                for (int fase3 = 0; fase3 < 3; ++fase3) {
                    for (int lk = -1; lk <= 79; ++lk) {
                        boolean activo = lk >= 0;
                        for (int bq = 0; bq < 120; ++bq) {
                            Simulador sim = new Simulador(seed, -80, fase3, activo, Math.max(lk, 0), bq);
                            sim.ticks = 0;
                            sim.cliente = true;
                            int next = 8;
                            boolean ok = true;
                            long fin = ticks[20] - origin;
                            for (int step = 1; step <= fin && ok; ++step) {
                                int tono = sim.tick();
                                if (tono >= 0) {
                                    ok = false;
                                    break;
                                }
                                if (next <= 20 && step == ticks[next] - origin) {
                                    int t = sim.clic();
                                    if (t != tonos[next]) ok = false;
                                    next++;
                                }
                            }
                            if (!ok || next != 21 || sim.perdido) continue;
                            estados.add(sim);
                        }
                    }
                }
            }
            if (estados.isEmpty()) {
                chat("No matching RNG state; retrying.");
                primero = false;
                continue;
            }
            System.out.println("[VillagerRNG] " + estados.size() + " state hypotheses after 21 probe clicks");
            paso = 4;
            Seguimiento seg = new Seguimiento(estados, (int) (ticks[20] - origin));
            seg.compactar();
            int probes = 0;
            while (!seg.unico() && probes < 18 && !seg.estados.isEmpty() && !parar) {
                long ahoraRel = Escucha.tickActual() - origin;
                int minGap = (int) Math.max(ESPACIADO, ahoraRel - seg.tick + 9L);
                int sonda = seg.mejorSonda(minGap, 1200);
                if (sonda < 0) sonda = seg.tick + minGap;
                long target = origin + sonda;
                if (target < Escucha.tickActual() + 8L) {
                    chat("Probe tick missed; retrying.");
                    seg.estados.clear();
                    break;
                }
                int antes = Escucha.sonidos.size();
                if (!pareja(target)) {
                    chat("Click timing miss; retrying.");
                    seg.estados.clear();
                    break;
                }
                esperarHasta(target + 8L);
                List<int[]> oidos = new ArrayList<int[]>();
                for (Escucha.Sonido so : sonidosDesde(antes)) oidos.add(new int[]{0, so.tono});
                seg.avanzar(sonda, true, oidos);
                probes++;
            }
            if (seg.estados.isEmpty()) {
                chat("RNG state lost while probing; retrying.");
                primero = false;
                continue;
            }
            paso = 5;
            long srvAhora = Escucha.tickActual();
            long estadoAbs = origin + seg.tick;
            // Simulator label L is real tick L-1-d; the state is just before real tick L-d.
            long horaEstado = hora + ((estadoAbs - d) - srvAhora);
            for (Simulador sim : seg.estados) {
                sim.profesion = prof;
                sim.carrera = carrera;
                sim.nivel = nivel;
                sim.ofertas = actuales.size();
                sim.ofertasGastadas = gastadas;
                sim.usos = usos;
                sim.usosMax = maxUsos;
                sim.conCielo = cielo;
                sim.lluvia = lluvia;
                sim.biomaLluvia = bioma;
                sim.jugadorCerca3 = cerca3;
                sim.otrosCerca3 = otros;
                sim.hora = horaEstado;
                sim.horaParada = !ciclo;
            }
            int desde = seg.tick;
            int minGap = (int) Math.max(24L, (Escucha.tickActual() + 12L) - (origin + desde));
            long tBusca = System.nanoTime();
            Buscador.Plan plan = Buscador.buscar(seg.estados, desde, minGap, VillagerRng.minutos * 1200,
                    obj, maxCandidatas, actuales, d);
            int rej = 0;
            while (plan != null && !parar && (origin + plan.tick) < Escucha.tickActual() + 12L && rej++ < 10) {
                int minGap2 = (int) Math.max(plan.tick - desde + 1,
                        (Escucha.tickActual() + 12L) - (origin + desde));
                plan = Buscador.buscar(seg.estados, desde, minGap2, VillagerRng.minutos * 1200,
                        obj, maxCandidatas, actuales, d);
            }
            System.out.println("[VillagerRNG] plan search " + (System.nanoTime() - tBusca) / 1000000L
                    + " ms, states=" + seg.estados.size() + ", probes=" + probes + ", desde=" + desde);
            if (plan == null) {
                chat("No suitable trade found in " + VillagerRng.minutos + " minutes; retrying.");
                dormir(2000);
                primero = false;
                continue;
            }
            long X = origin + plan.tick;
            double espera = Math.max(0L, X - Escucha.tickActual()) / 20.0;
            chat(String.format("Plan: trade in %.1f s at tick +%d, new trades at +%d; possible offers: %s",
                    espera, plan.tick, plan.genera, plan.candidatas));
            paso = 6;
            if (X < Escucha.tickActual() + 12L) {
                chat("Plan tick already passed; retrying.");
                primero = false;
                continue;
            }
            esperarHasta(X - 8L);
            final int slotDeposito = VillagerRng.enJuego(Juego::slotVacioJugador);
            final CPacketClickWindow[] pks = new CPacketClickWindow[4];
            final Packet<?>[] cierre = new Packet<?>[1];
            if (!listo()) {
                chat("Trade slots not ready; retrying.");
                primero = false;
                continue;
            }
            Boolean prep = VillagerRng.enJuego(() -> {
                if (!Juego.cursorVacio()) return false;
                pks[0] = Juego.prepararClic(0);
                pks[1] = Juego.prepararClic(0);
                pks[2] = Juego.prepararClic(2);
                pks[3] = Juego.prepararClic(slotDeposito);
                cierre[0] = Juego.paqueteCerrar();
                return true;
            });
            if (prep == null || !prep) {
                chat("Could not prepare the trade; retrying.");
                primero = false;
                continue;
            }
            fallo = false;
            if (!enviarEn(pks[0], null, X - 4L)) fallo = true;
            else if (!enviarEn(pks[1], null, X)) fallo = true;
            else if (!enviarEn(pks[2], null, X + 1L)) fallo = true;
            else if (!enviarEn(pks[3], cierre[0], X + 2L)) fallo = true;
            if (!fallo) {
                try {
                    VillagerRng.enJuego(() -> {
                        Juego.cerrarLocal();
                        return null;
                    });
                } catch (RuntimeException e) {
                    fallo = true;
                }
            }
            if (fallo) {
                chat("Plan timing missed; retrying.");
                primero = false;
                continue;
            }
            paso = 7;
            // The villager only counts the 40-tick reset timer down while the trade GUI is
            // closed (isTrading() false), and the server does not tick while the game is paused.
            // Wait in server ticks for the tick that generates the new offers, then reopen.
            esperarHasta(Math.max(origin + plan.genera, X + 41L) + 3L);
            List<Ofertas.Oferta> nuevas = null;
            for (int k = 0; k < 3 && !parar; ++k) {
                if (k > 0) {
                    cerrarGui();
                    esperarHasta(Escucha.tickActual() + 20L);
                }
                if (!abrir()) break;
                List<Ofertas.Oferta> v = new ArrayList<Ofertas.Oferta>(Escucha.ofertas);
                if (v.size() > actuales.size()) {
                    nuevas = v;
                    break;
                }
                // Not generated yet: close the GUI again so the reset timer keeps running.
            }
            if (parar) throw new InterruptedException("stopped");
            if (nuevas == null) {
                chat("No new offer after the trade; retrying.");
                cerrarGui();
                dormir(2000);
                primero = false;
                continue;
            }
            List<Ofertas.Oferta> agregadas = new ArrayList<Ofertas.Oferta>(
                    nuevas.subList(actuales.size(), nuevas.size()));
            for (Ofertas.Oferta o : agregadas) {
                if (obj.vale(o)) {
                    chat("Success on attempt " + intento + ": " + o);
                    return;
                }
            }
            chat("Got " + agregadas + (plan.candidatas.equals(agregadas) ? " (predicted)"
                    : " (not predicted, expected " + plan.candidatas + ")"));
            dormir(2000);
            primero = false;
        }
    }
}
