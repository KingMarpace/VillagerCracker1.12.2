package villagerrng;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Keyboard;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * Villager RNG: predicts villager RNG from sound pitches and trades at the
 * right tick. It never changes trade generation.
 */
@Mod(modid = "villagerrng", name = "Villager RNG", version = "0.2.0",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class VillagerRng {
    static final ConcurrentLinkedQueue<Runnable> tareas = new ConcurrentLinkedQueue<Runnable>();
    static volatile Control control;
    static String objetivo = "irromp3";
    static int maxCandidatas = 4;
    static volatile int minutos = 33;
    static File config;
    private boolean f6, f7;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (!event.getSide().isClient()) return;
        config = new File("config", "villagerrng.cfg");
        leerConfig();
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new Escucha());
    }

    static void leerConfig() {
        Properties p = new Properties();
        if (config != null && config.exists()) {
            try (FileInputStream in = new FileInputStream(config)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        if (p.getProperty("objetivo") != null) objetivo = p.getProperty("objetivo").trim();
        try {
            if (p.getProperty("maxCandidatas") != null) maxCandidatas = Integer.parseInt(p.getProperty("maxCandidatas").trim());
        } catch (NumberFormatException ignored) {
        }
        try {
            if (p.getProperty("minutos") != null) minutos = Math.max(1, Math.min(120, Integer.parseInt(p.getProperty("minutos").trim())));
        } catch (NumberFormatException ignored) {
        }
    }

    static void guardarConfig() {
        Properties p = new Properties();
        p.setProperty("objetivo", objetivo);
        p.setProperty("maxCandidatas", "" + maxCandidatas);
        p.setProperty("minutos", "" + minutos);
        try {
            if (config != null) {
                config.getParentFile().mkdirs();
                try (FileOutputStream out = new FileOutputStream(config)) {
                    p.store(out, "Villager RNG. objetivo: irromp3, efi5, seda, fortuna3, filo5, botin3, prot4, poder5, infinidad, pico, efi5a17, libro:ID:NIVEL[:PRECIO], oferta:ID1:ID2, herr:ITEM:PRECIO[:ENC:LVL...]");
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static <T> T enJuego(Callable<T> callable) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.isCallingFromMinecraftThread()) {
            try {
                return callable.call();
            } catch (Exception e) {
                throw new RuntimeException(e.getCause() != null ? e.getCause() : e);
            }
        }
        FutureTask<T> task = new FutureTask<T>(callable);
        tareas.add(task);
        try {
            return task.get(10L, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e.getCause() != null ? e.getCause() : e);
        }
    }

    public static void chat(String msg) {
        enJuego(() -> {
            Juego.chat(msg);
            return null;
        });
    }

    static void empezar() {
        if (control != null) return;
        control = new Control(objetivo, maxCandidatas);
        Thread t = new Thread(control, "villagerrng");
        t.setDaemon(true);
        t.start();
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Escucha.limpiar();
        if (control != null) control.parar = true;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Runnable r;
        while ((r = tareas.poll()) != null) r.run();
        if (FMLCommonHandler.instance().getSide().isServer()) return;
        boolean k6 = Keyboard.isKeyDown(Keyboard.KEY_F6);
        boolean k7 = Keyboard.isKeyDown(Keyboard.KEY_F7);
        try {
            if (k6 && !f6) {
                if (control != null) {
                    chat("Search running; press F7 to stop.");
                } else {
                    int n = 0;
                    for (int i = 0; i < Objetivos.LISTA.length; ++i) {
                        if (Objetivos.LISTA[i].equals(objetivo)) n = i + 1;
                    }
                    objetivo = Objetivos.LISTA[n % Objetivos.LISTA.length];
                    guardarConfig();
                    chat("Target: " + Objetivos.descripcion(objetivo) + " (F7 to trade)");
                }
            }
            if (k7 && !f7) {
                if (control != null) {
                    control.parar = true;
                    chat("Stopping...");
                } else {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
                    if (mc.player == null || mc.world == null) return;
                    if (Juego.aldeanoCercano() == null) {
                        chat("No villager within 16 blocks.");
                    } else {
                        empezar();
                    }
                }
            }
        } catch (Throwable t) {
            System.out.println("[VillagerRNG] " + t);
        }
        f6 = k6;
        f7 = k7;
    }
}
