package villagerrng;

import net.minecraftforge.fml.common.registry.VillagerRegistry;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerProfession;

/**
 * Per-tick model of one 1.12.2 EntityVillager: ambient sound, AI task RNG,
 * randomTickDivider, trade reset countdown and trade generation.
 */
public final class Simulador implements Ofertas.Rng {
    /** Task table in EntityAITasks order: priority and mutex bits of the RNG-relevant tasks. */
    // 0 Swim(0,4) 1 Avoid(1,1) 2 Trade(1,5) 3 Look(1,2) 4 MoveIndoors(2,1) 5 Restrict(3,0)
    // 6 OpenDoor(4,0) 7 MoveRestr(5,1) 8 Mate(6,3) 9 Golem(7,3) 10 Watch2(9,3)
    // 11 Interact(9,3) 12 Wander(9,1) 13 Watch(10,2)
    private static final int[] PRIO = {0, 1, 1, 1, 2, 3, 4, 5, 6, 7, 9, 9, 9, 10};
    private static final int[] MUTEX = {4, 1, 5, 2, 1, 0, 0, 1, 3, 3, 3, 3, 1, 2};

    public long seed;
    public int ls;
    public int tc;
    /** GUI open: villager.isTrading() is true. */
    public boolean cliente;
    /** LookAtTradePlayer task active and timer (lookTime). */
    public boolean lookActivo;
    public int look;
    /** WatchClosest2 (player) task active and lookTime. */
    public boolean mirando;
    public int lookJugador;
    /** WatchClosest (EntityLiving) task active and lookTime. */
    public boolean mirarEnt;
    public int lookEnt;
    /** randomTickDivider. */
    public int bq;
    /** timeUntilReset. */
    public int bv;
    /** needsInitilization. */
    public boolean pendiente;
    public long llamadas;
    public boolean perdido;
    public int profesion = -1;
    /** 1-based career id (0 = unknown). */
    public int carrera;
    /** 1-based career level (0 = unknown). */
    public int nivel;
    /** Existing offer count. */
    public int ofertas;
    /** Disabled offer count. */
    public int ofertasGastadas;
    /** toolUses of the trade recipe that will be used. */
    public int usos;
    /** maxTradeUses of the trade recipe that will be used. */
    public int usosMax = 7;
    public long hora = -1L;
    public boolean horaParada;
    public boolean siempreDentro;
    public boolean conCielo = true;
    public boolean lluvia;
    public boolean biomaLluvia = true;
    /** Player within 3 blocks (WatchClosest2 range). */
    public boolean jugadorCerca3;
    /** Another villager within 3 blocks (VillagerInteract). */
    public boolean otrosCerca3;
    public Ofertas.Resultado generada;
    public long tickGenerada = -1L;
    public long ticks;

    public Simulador(long seed, int ls, int tc, boolean lookActivo, int look, int bq) {
        this.seed = seed & 0xFFFFFFFFFFFFL;
        this.ls = ls;
        this.tc = tc;
        this.cliente = true;
        this.lookActivo = lookActivo;
        this.look = look;
        this.bq = bq;
    }

    public Simulador copia() {
        Simulador s = new Simulador(seed, ls, tc, lookActivo, look, bq);
        s.cliente = cliente;
        s.mirando = mirando;
        s.lookJugador = lookJugador;
        s.mirarEnt = mirarEnt;
        s.lookEnt = lookEnt;
        s.bv = bv;
        s.pendiente = pendiente;
        s.llamadas = llamadas;
        s.perdido = perdido;
        s.profesion = profesion;
        s.carrera = carrera;
        s.nivel = nivel;
        s.ofertas = ofertas;
        s.ofertasGastadas = ofertasGastadas;
        s.usos = usos;
        s.usosMax = usosMax;
        s.generada = generada;
        s.tickGenerada = tickGenerada;
        s.ticks = ticks;
        s.hora = hora;
        s.horaParada = horaParada;
        s.siempreDentro = siempreDentro;
        s.conCielo = conCielo;
        s.lluvia = lluvia;
        s.biomaLluvia = biomaLluvia;
        s.jugadorCerca3 = jugadorCerca3;
        s.otrosCerca3 = otrosCerca3;
        return s;
    }

    public int nextBits(int bits) {
        ++llamadas;
        seed = seed * 25214903917L + 11L & 0xFFFFFFFFFFFFL;
        return (int) (seed >>> 48 - bits);
    }

    @Override
    public int nextInt(int bound) {
        if ((bound & -bound) == bound) {
            return (int) ((long) bound * (long) nextBits(31) >> 31);
        }
        int bits, val;
        do {
            bits = nextBits(31);
            val = bits % bound;
        } while (bits - val + (bound - 1) < 0);
        return val;
    }

    @Override
    public float nextFloat() {
        return (float) nextBits(24) / 1.6777216E7f;
    }

    private int tono() {
        float f = nextFloat();
        float f2 = nextFloat();
        return Lcg.tono(f, f2);
    }

    public int tick() {
        ++ticks;
        if (hora >= 0L && !horaParada) ++hora;
        int tono = -1;
        if (nextInt(1000) < ls++) {
            ls = -80;
            tono = tono();
        }
        tareas();
        if (--bq <= 0) {
            bq = 70 + nextInt(50);
        }
        if (!cliente && bv > 0 && --bv <= 0 && pendiente) {
            int dis = ofertasGastadas + (usos >= usosMax ? 1 : 0);
            for (int i = 0; i < dis; ++i) {
                nextInt(6);
                nextInt(6);
            }
            ofertasGastadas = 0;
            if (profesion >= 0) {
                if (carrera != 0 && nivel != 0) {
                    nivel++;
                } else {
                    VillagerProfession p = VillagerRegistry.getById(profesion);
                    if (p == null) {
                        perdido = true;
                    } else {
                        carrera = p.getRandomCareer(Ofertas.comoRandom(this)) + 1;
                        nivel = 1;
                    }
                }
                if (!perdido) {
                    VillagerProfession p = VillagerRegistry.getById(profesion);
                    generada = Ofertas.generar(this, p, carrera, nivel);
                    tickGenerada = ticks;
                    ofertas += generada.candidatas.size();
                    if (generada.incompleto) perdido = true;
                }
            } else {
                perdido = true;
            }
            pendiente = false;
        }
        return tono;
    }

    /** 1.12.2 WorldProvider.isDaytime(): world.getSkylightSubtracted() < 4. */
    private boolean dia() {
        if (!conCielo) return true;
        if (hora < 0L) return true;
        int i = (int) (hora % 24000L);
        if (i < 0) i += 24000;
        float f = ((float) i + 1.0F) / 24000.0F - 0.25F;
        if (f < 0.0F) ++f;
        if (f > 1.0F) --f;
        float f1 = 1.0F - (float) ((Math.cos((double) f * Math.PI) + 1.0D) / 2.0D);
        f = f + (f1 - f) / 3.0F;
        float b = 1.0F - (float) (Math.cos((double) f * (Math.PI * 2.0)) * 2.0D + 0.5D);
        if (b < 0.0F) b = 0.0F;
        if (b > 1.0F) b = 1.0F;
        b = 1.0F - b;
        if (lluvia) b *= 1.0F - 5.0F / 16.0F;
        int sub = (int) ((1.0F - b) * 11.0F);
        return sub < 4;
    }

    private boolean mueveCasa() {
        if (!conCielo) return false;
        return !dia() || (lluvia && !biomaLluvia);
    }

    /** EntityAITasks.canUse(): all tasks are interruptible, higher priority (lower number) preempts. */
    private boolean canUse(int idx) {
        int prio = PRIO[idx];
        int mutex = MUTEX[idx];
        if (cliente && idx != 2 && prio >= PRIO[2] && (mutex & MUTEX[2]) != 0) return false;
        if (lookActivo && idx != 3 && prio >= PRIO[3] && (mutex & MUTEX[3]) != 0) return false;
        if (mirando && idx != 10 && prio >= PRIO[10] && (mutex & MUTEX[10]) != 0) return false;
        if (mirarEnt && idx != 13 && prio >= PRIO[13] && (mutex & MUTEX[13]) != 0) return false;
        return true;
    }

    private void tareas() {
        boolean scan = tc % 3 == 0;
        tc++;
        if (scan) {
            // 2 TradePlayer (1,5): using while trading (assumed conditions hold).
            // 3 LookAtTradePlayer (1,2)
            if (lookActivo) {
                if (!canUse(3) || look <= 0) lookActivo = false;
            } else if (cliente && canUse(3)) {
                lookActivo = true;
                look = 40 + nextInt(40);
            }
            // 4 MoveIndoors (2,1): 0 would start walking to a village door (unknown geometry).
            if (canUse(4) && mueveCasa()) {
                if (nextInt(50) == 0) perdido = true;
            }
            // 8 VillagerMate (6,3)
            if (canUse(8)) {
                nextInt(500);
                // == 0 needs a village, doors and a mate; ignored.
            }
            // 10 WatchClosest2 player (9,3)
            if (mirando) {
                if (!canUse(10) || lookJugador <= 0 || !jugadorCerca3) mirando = false;
            } else if (!cliente && canUse(10)) {
                nextFloat(); // chance 1.0F: always passes
                if (jugadorCerca3) {
                    mirando = true;
                    lookJugador = 40 + nextInt(40);
                }
            }
            // 11 VillagerInteract (9,3)
            if (!cliente && canUse(11)) {
                float g = nextFloat();
                if (g < 0.02F && otrosCerca3) perdido = true;
            }
            // 12 WanderAvoidWater (9,1)
            if (!cliente && canUse(12)) {
                int r = nextInt(120);
                if (r == 0) perdido = true;
            }
            // 13 WatchClosest EntityLiving (10,2)
            if (mirarEnt) {
                if (!canUse(13) || lookEnt <= 0) mirarEnt = false;
            } else if (canUse(13)) {
                float f = nextFloat();
                if (f < 0.02F) {
                    mirarEnt = true;
                    lookEnt = 40 + nextInt(40);
                }
            }
        } else {
            // Non-scan tick: only canContinue checks for the executing tasks.
            if (lookActivo && look <= 0) lookActivo = false;
            if (mirando && (lookJugador <= 0 || !jugadorCerca3)) mirando = false;
            if (mirarEnt && lookEnt <= 0) mirarEnt = false;
        }
        if (lookActivo) --look;
        if (mirando) --lookJugador;
        if (mirarEnt) --lookEnt;
    }

    /**
     * Click on trade slot 0 that can play a tone: the put-back click (one payment item)
     * or the pick-up click (two payment items). verifySellingItem only rolls when ls > -60.
     */
    public int clic() {
        if (ls > -60) {
            ls = -80;
            return tono();
        }
        return -1;
    }

    /** Click on result slot: verifies sound plus useRecipe RNG. */
    public int comerciar(boolean reinicia) {
        ls = -80;
        int t = tono();
        nextInt(4); // int i = 3 + rand.nextInt(4) in useRecipe
        ++usos; // recipe.incrementToolUses()
        boolean reset;
        if (usos == 1) {
            reset = true; // toolUses == 1: nextInt(5) is not called
        } else {
            reset = nextInt(5) == 0;
        }
        if (reinicia && reset) {
            bv = 40;
            pendiente = true;
        }
        return t;
    }

    public void cerrar() {
        cliente = false;
    }

    public void abrir() {
        cliente = true;
    }
}
