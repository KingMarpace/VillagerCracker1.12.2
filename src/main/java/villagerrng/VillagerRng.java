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
 * Villager RNG Manipulator: predicts villager RNG from sound pitches and trades at the
 * right tick. It never changes trade generation.
 */
@Mod(modid = "villagerrng", name = "Villager RNG Manipulator", version = "0.5.0",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]")
public class VillagerRng {
    static final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<Runnable>();
    static volatile Control control;
    static String target = "unbreaking3";
    static int maxCandidates = 4;
    static volatile int minutes = 33;
    static File config;
    private boolean f6, f7;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (!event.getSide().isClient()) return;
        config = new File("config", "villagerrng.cfg");
        loadConfig();
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new Listener());
        MinecraftForge.EVENT_BUS.register(new GuiEvents());
    }

    static void loadConfig() {
        Properties p = new Properties();
        if (config != null && config.exists()) {
            try (FileInputStream in = new FileInputStream(config)) {
                p.load(in);
            } catch (Exception ignored) {
            }
        }
        if (p.getProperty("target") != null) target = p.getProperty("target").trim();
        try {
            if (p.getProperty("maxCandidates") != null) {
                maxCandidates = Math.max(1, Integer.parseInt(p.getProperty("maxCandidates").trim()));
            }
        } catch (NumberFormatException ignored) {
        }
        try {
            if (p.getProperty("minutes") != null) {
                minutes = Math.max(1, Math.min(120, Integer.parseInt(p.getProperty("minutes").trim())));
            }
        } catch (NumberFormatException ignored) {
        }
    }

    static void saveConfig() {
        Properties p = new Properties();
        p.setProperty("target", target);
        p.setProperty("maxCandidates", "" + maxCandidates);
        p.setProperty("minutes", "" + minutes);
        try {
            if (config != null) {
                config.getParentFile().mkdirs();
                try (FileOutputStream out = new FileOutputStream(config)) {
                    p.store(out, "Villager RNG Manipulator. target: unbreaking3, efficiency5, silk, fortune3, sharpness5, looting3, protection4, power5, infinity, pick, efficiency5_17, book:ID:LEVEL[:PRICE], offer:ID1:ID2, tool:ITEM:MAXPRICE[:ENC:LVL...]");
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static <T> T inGame(Callable<T> callable) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.isCallingFromMinecraftThread()) {
            try {
                return callable.call();
            } catch (Exception e) {
                throw new RuntimeException(e.getCause() != null ? e.getCause() : e);
            }
        }
        FutureTask<T> task = new FutureTask<T>(callable);
        tasks.add(task);
        try {
            return task.get(10L, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e.getCause() != null ? e.getCause() : e);
        }
    }

    public static void chat(String msg) {
        inGame(() -> {
            Game.chat(msg);
            return null;
        });
    }

    static synchronized void start() {
        start(Targets.byName(target), Targets.description(target), maxCandidates);
    }

    static synchronized void start(Searcher.Objective objective, String description, int candidates) {
        if (control != null) return;
        control = new Control(objective, description, candidates);
        Thread t = new Thread(control, "villagerrng");
        t.setDaemon(true);
        t.start();
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Listener.clear();
        if (control != null) control.stop = true;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Runnable r;
        while ((r = tasks.poll()) != null) r.run();
        if (FMLCommonHandler.instance().getSide().isServer()) return;
        boolean k6 = Keyboard.isKeyDown(Keyboard.KEY_F6);
        boolean k7 = Keyboard.isKeyDown(Keyboard.KEY_F7);
        try {
            if (k6 && !f6) {
                if (control != null) {
                    chat("Search running; press F7 to stop.");
                } else {
                    int n = 0;
                    for (int i = 0; i < Targets.LIST.length; ++i) {
                        if (Targets.LIST[i].equals(target)) n = i + 1;
                    }
                    target = Targets.LIST[n % Targets.LIST.length];
                    saveConfig();
                    chat("Target: " + Targets.description(target) + " (F7 to trade)");
                }
            }
            if (k7 && !f7) {
                if (control != null) {
                    control.stop = true;
                    chat("Stopping...");
                } else {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
                    if (mc.player == null || mc.world == null || mc.world.provider == null) return;
                    if (mc.getRenderViewEntity() == null) mc.setRenderViewEntity(mc.player);
                    if (Game.nearestVillager() == null) {
                        chat("No villager within 16 blocks.");
                    } else {
                        start();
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
