package villagerrng;

import net.minecraftforge.fml.common.registry.VillagerRegistry;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerProfession;

/**
 * Per-tick model of one 1.12.2 EntityVillager: ambient sound, AI task RNG,
 * randomTickDivider, trade reset countdown and trade generation.
 */
public final class Simulator implements Offers.Rng {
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
    public boolean trading;
    /** LookAtTradePlayer task active and timer (lookTime). */
    public boolean lookActive;
    public int look;
    /** WatchClosest2 (player) task active and lookTime. */
    public boolean watchingPlayer;
    public int lookPlayer;
    /** WatchClosest (EntityLiving) task active and lookTime. */
    public boolean watchingEntity;
    public int lookEntity;
    /** randomTickDivider. */
    public int randomTickDivider;
    /** timeUntilReset. */
    public int resetTimer;
    /** needsInitilization. */
    public boolean needsInit;
    public long calls;
    public boolean lost;
    public int profession = -1;
    /** 1-based career id (0 = unknown). */
    public int career;
    /** 1-based career level (0 = unknown). */
    public int level;
    /** Existing offer count. */
    public int offers;
    /** Disabled offer count. */
    public int disabledOffers;
    /** toolUses of the trade recipe that will be used. */
    public int toolUses;
    /** maxTradeUses of the trade recipe that will be used. */
    public int maxTradeUses = 7;
    public long worldTime = -1L;
    public boolean timeStopped;
    public boolean alwaysIndoors;
    public boolean hasSkyLight = true;
    public boolean raining;
    public boolean biomeCanRain = true;
    /** Player within 3 blocks (WatchClosest2 range). */
    public boolean playerClose3;
    /** Another villager within 3 blocks (VillagerInteract). */
    public boolean otherClose3;
    public Offers.Result generated;
    public long generatedTick = -1L;
    public long ticks;

    public Simulator(long seed, int ls, int tc, boolean lookActive, int look, int randomTickDivider) {
        this.seed = seed & 0xFFFFFFFFFFFFL;
        this.ls = ls;
        this.tc = tc;
        this.trading = true;
        this.lookActive = lookActive;
        this.look = look;
        this.randomTickDivider = randomTickDivider;
    }

    public Simulator copy() {
        Simulator s = new Simulator(seed, ls, tc, lookActive, look, randomTickDivider);
        s.trading = trading;
        s.watchingPlayer = watchingPlayer;
        s.lookPlayer = lookPlayer;
        s.watchingEntity = watchingEntity;
        s.lookEntity = lookEntity;
        s.resetTimer = resetTimer;
        s.needsInit = needsInit;
        s.calls = calls;
        s.lost = lost;
        s.profession = profession;
        s.career = career;
        s.level = level;
        s.offers = offers;
        s.disabledOffers = disabledOffers;
        s.toolUses = toolUses;
        s.maxTradeUses = maxTradeUses;
        s.generated = generated;
        s.generatedTick = generatedTick;
        s.ticks = ticks;
        s.worldTime = worldTime;
        s.timeStopped = timeStopped;
        s.alwaysIndoors = alwaysIndoors;
        s.hasSkyLight = hasSkyLight;
        s.raining = raining;
        s.biomeCanRain = biomeCanRain;
        s.playerClose3 = playerClose3;
        s.otherClose3 = otherClose3;
        return s;
    }

    public int nextBits(int bits) {
        ++calls;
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

    private int tone() {
        float f = nextFloat();
        float f2 = nextFloat();
        return Lcg.tone(f, f2);
    }

    public int tick() {
        ++ticks;
        if (worldTime >= 0L && !timeStopped) ++worldTime;
        int tone = -1;
        if (nextInt(1000) < ls++) {
            ls = -80;
            tone = tone();
        }
        tasks();
        if (--randomTickDivider <= 0) {
            randomTickDivider = 70 + nextInt(50);
        }
        if (!trading && resetTimer > 0 && --resetTimer <= 0 && needsInit) {
            int disabled = disabledOffers + (toolUses >= maxTradeUses ? 1 : 0);
            for (int i = 0; i < disabled; ++i) {
                nextInt(6);
                nextInt(6);
            }
            disabledOffers = 0;
            if (profession >= 0) {
                if (career != 0 && level != 0) {
                    level++;
                } else {
                    VillagerProfession p = VillagerRegistry.getById(profession);
                    if (p == null) {
                        lost = true;
                    } else {
                        career = p.getRandomCareer(Offers.asRandom(this)) + 1;
                        level = 1;
                    }
                }
                if (!lost) {
                    VillagerProfession p = VillagerRegistry.getById(profession);
                    generated = Offers.generate(this, p, career, level);
                    generatedTick = ticks;
                    offers += generated.candidates.size();
                    if (generated.incomplete) lost = true;
                }
            } else {
                lost = true;
            }
            needsInit = false;
        }
        return tone;
    }

    /** 1.12.2 WorldProvider.isDaytime(): world.getSkylightSubtracted() < 4. */
    private boolean isDay() {
        if (!hasSkyLight) return true;
        if (worldTime < 0L) return true;
        int i = (int) (worldTime % 24000L);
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
        if (raining) b *= 1.0F - 5.0F / 16.0F;
        int sub = (int) ((1.0F - b) * 11.0F);
        return sub < 4;
    }

    private boolean wantsIndoors() {
        if (!hasSkyLight) return false;
        return !isDay() || (raining && !biomeCanRain);
    }

    /** EntityAITasks.canUse(): all tasks are interruptible, higher priority (lower number) preempts. */
    private boolean canUse(int idx) {
        int prio = PRIO[idx];
        int mutex = MUTEX[idx];
        if (trading && idx != 2 && prio >= PRIO[2] && (mutex & MUTEX[2]) != 0) return false;
        if (lookActive && idx != 3 && prio >= PRIO[3] && (mutex & MUTEX[3]) != 0) return false;
        if (watchingPlayer && idx != 10 && prio >= PRIO[10] && (mutex & MUTEX[10]) != 0) return false;
        if (watchingEntity && idx != 13 && prio >= PRIO[13] && (mutex & MUTEX[13]) != 0) return false;
        return true;
    }

    private void tasks() {
        boolean scan = tc % 3 == 0;
        tc++;
        if (scan) {
            // 2 TradePlayer (1,5): using while trading (assumed conditions hold).
            // 3 LookAtTradePlayer (1,2)
            if (lookActive) {
                if (!canUse(3) || look <= 0) lookActive = false;
            } else if (trading && canUse(3)) {
                lookActive = true;
                look = 40 + nextInt(40);
            }
            // 4 MoveIndoors (2,1): 0 would start walking to a village door (unknown geometry).
            if (canUse(4) && wantsIndoors()) {
                if (nextInt(50) == 0) lost = true;
            }
            // 8 VillagerMate (6,3)
            if (canUse(8)) {
                nextInt(500);
                // == 0 needs a village, doors and a mate; ignored.
            }
            // 10 WatchClosest2 player (9,3)
            if (watchingPlayer) {
                if (!canUse(10) || lookPlayer <= 0 || !playerClose3) watchingPlayer = false;
            } else if (!trading && canUse(10)) {
                nextFloat(); // chance 1.0F: always passes
                if (playerClose3) {
                    watchingPlayer = true;
                    lookPlayer = 40 + nextInt(40);
                }
            }
            // 11 VillagerInteract (9,3)
            if (!trading && canUse(11)) {
                float g = nextFloat();
                if (g < 0.02F && otherClose3) lost = true;
            }
            // 12 WanderAvoidWater (9,1)
            if (!trading && canUse(12)) {
                int r = nextInt(120);
                if (r == 0) lost = true;
            }
            // 13 WatchClosest EntityLiving (10,2)
            if (watchingEntity) {
                if (!canUse(13) || lookEntity <= 0) watchingEntity = false;
            } else if (canUse(13)) {
                float f = nextFloat();
                if (f < 0.02F) {
                    watchingEntity = true;
                    lookEntity = 40 + nextInt(40);
                }
            }
        } else {
            // Non-scan tick: only canContinue checks for the executing tasks.
            if (lookActive && look <= 0) lookActive = false;
            if (watchingPlayer && (lookPlayer <= 0 || !playerClose3)) watchingPlayer = false;
            if (watchingEntity && lookEntity <= 0) watchingEntity = false;
        }
        if (lookActive) --look;
        if (watchingPlayer) --lookPlayer;
        if (watchingEntity) --lookEntity;
    }

    /**
     * Click on trade slot 0 that can play a tone: the put-back click (one payment item)
     * or the pick-up click (two payment items). verifySellingItem only rolls when ls > -60.
     */
    public int click() {
        if (ls > -60) {
            ls = -80;
            return tone();
        }
        return -1;
    }

    /** Click on result slot: verifies sound plus useRecipe RNG. */
    public int trade(boolean resets) {
        ls = -80;
        int t = tone();
        nextInt(4); // int i = 3 + rand.nextInt(4) in useRecipe
        ++toolUses; // recipe.incrementToolUses()
        boolean reset;
        if (toolUses == 1) {
            reset = true; // toolUses == 1: nextInt(5) is not called
        } else {
            reset = nextInt(5) == 0;
        }
        if (resets && reset) {
            resetTimer = 40;
            needsInit = true;
        }
        return t;
    }

    public void close() {
        trading = false;
    }

    public void open() {
        trading = true;
    }
}
