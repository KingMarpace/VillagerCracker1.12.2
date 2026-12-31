package villagerrng;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.IMerchant;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerCareer;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerProfession;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * 1.12.2 trade generation. Uses the real server trade lists (Forge VillagerRegistry)
 * with a Random backed by the simulator RNG, so no trade table is hardcoded.
 */
public final class Offers {
    public static final int EMERALD = Item.getIdFromItem(Items.EMERALD);
    public static final int BOOK = Item.getIdFromItem(Items.BOOK);
    public static final int ENCHANTED_BOOK = Item.getIdFromItem(Items.ENCHANTED_BOOK);
    public static final int COMPASS = Item.getIdFromItem(Items.COMPASS);
    public static final int FILLED_MAP = Item.getIdFromItem(Items.FILLED_MAP);

    private Offers() {
    }

    public interface Rng {
        int nextInt(int bound);

        float nextFloat();

        int nextBits(int bits);
    }

    public static Random asRandom(final Rng rng) {
        return new Random() {
            @Override
            protected int next(int bits) {
                return rng.nextBits(bits);
            }
        };
    }

    public static final class Result {
        public final List<Offer> candidates = new ArrayList<Offer>();
        public boolean incomplete;
    }

    public static final class Offer {
        public final int id1, meta1, n1, id2, meta2, n2, idSell, metaSell, nSell;
        public final int[] enchants;
        public final int enchantment, level;

        public Offer(int id1, int meta1, int n1, int id2, int meta2, int n2,
                     int idSell, int metaSell, int nSell, int[] enchants) {
            this.id1 = id1;
            this.meta1 = meta1;
            this.n1 = n1;
            this.id2 = id2;
            this.meta2 = meta2;
            this.n2 = n2;
            this.idSell = idSell;
            this.metaSell = metaSell;
            this.nSell = nSell;
            this.enchants = enchants == null || enchants.length == 0 ? null : enchants;
            this.enchantment = this.enchants == null ? -1 : this.enchants[0];
            this.level = this.enchants == null ? 0 : this.enchants[1];
        }

        public boolean sameItems(Offer o) {
            return id1 == o.id1 && meta1 == o.meta1 && id2 == o.id2 && meta2 == o.meta2
                    && idSell == o.idSell && metaSell == o.metaSell;
        }

        @Override
        public String toString() {
            String s = n1 + " " + itemName(id1, meta1);
            if (id2 >= 0) s += " + " + n2 + " " + itemName(id2, meta2);
            s += " -> " + nSell + " " + itemName(idSell, metaSell);
            if (enchants != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i + 1 < enchants.length; i += 2) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(enchantmentName(enchants[i])).append(' ').append(enchants[i + 1]);
                }
                s += " (" + sb + ")";
            }
            return s;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Offer)) return false;
            Offer x = (Offer) o;
            return sameItems(x) && n1 == x.n1 && n2 == x.n2 && nSell == x.nSell
                    && Arrays.equals(enchants, x.enchants);
        }

        @Override
        public int hashCode() {
            return toString().hashCode();
        }
    }

    public static String itemName(int id) {
        return itemName(id, 0);
    }

    public static String itemName(int id, int meta) {
        try {
            Item item = Item.getItemById(id);
            if (item != null) {
                return new ItemStack(item, 1, meta).getDisplayName();
            }
        } catch (Throwable ignored) {
        }
        return "item#" + id;
    }

    public static String enchantmentName(int id) {
        try {
            Enchantment e = Enchantment.getEnchantmentByID(id);
            if (e != null) {
                String n = e.getName();
                try {
                    String localized = net.minecraft.client.resources.I18n.format(n);
                    if (localized != null && !localized.equals(n)) return localized;
                } catch (Throwable ignored) {
                }
                return n.startsWith("enchantment.") ? n.substring(12) : n;
            }
        } catch (Throwable ignored) {
        }
        return "enchantment#" + id;
    }

    @SuppressWarnings("unchecked")
    static List<VillagerCareer> careers(VillagerProfession prof) {
        try {
            Field f = VillagerProfession.class.getDeclaredField("careers");
            f.setAccessible(true);
            return (List<VillagerCareer>) f.get(prof);
        } catch (Throwable t) {
            return new ArrayList<VillagerCareer>();
        }
    }

    /** Runs the real trade list entries of one career level and returns the added offers. */
    public static Result generate(Rng rng, VillagerProfession prof, int careerId, int careerLevel) {
        Result res = new Result();
        if (prof == null) {
            res.incomplete = true;
            return res;
        }
        List<VillagerCareer> careers = careers(prof);
        if (careerId < 1 || careerId > careers.size() || careerLevel < 1) {
            return res;
        }
        List<EntityVillager.ITradeList> trades = careers.get(careerId - 1).getTrades(careerLevel - 1);
        if (trades == null) return res;
        Random random = asRandom(rng);
        MerchantRecipeList recipes = new MerchantRecipeList();
        IMerchant dummy = new DummyMerchant();
        for (EntityVillager.ITradeList trade : trades) {
            String name = trade.getClass().getSimpleName();
            if (name.equals("TreasureMapForEmeralds")) {
                try {
                    EntityVillager.PriceInfo price = (EntityVillager.PriceInfo) getField(trade, "value");
                    if (price == null) {
                        res.incomplete = true;
                    } else {
                        int p = price.getPrice(random);
                        recipes.add(new MerchantRecipe(
                                new ItemStack(Items.EMERALD, p),
                                new ItemStack(Items.COMPASS),
                                new ItemStack(Items.FILLED_MAP)));
                    }
                } catch (Throwable t) {
                    res.incomplete = true;
                }
                continue;
            }
            try {
                trade.addMerchantRecipe(dummy, recipes, random);
            } catch (Throwable t) {
                res.incomplete = true;
            }
        }
        for (MerchantRecipe recipe : recipes) {
            res.candidates.add(fromRecipe(recipe));
        }
        return res;
    }

    /** Reads a vanilla MCP-named field, also inside a production (obfuscated) game. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Object getField(Object owner, String name) {
        try {
            return net.minecraftforge.fml.common.ObfuscationReflectionHelper.getPrivateValue(
                    (Class) owner.getClass(), owner, name);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Offer fromRecipe(MerchantRecipe r) {
        ItemStack buy1 = r.getItemToBuy();
        ItemStack buy2 = r.getSecondItemToBuy();
        ItemStack sell = r.getItemToSell();
        int id1 = Item.getIdFromItem(buy1.getItem());
        int meta1 = buy1.getMetadata();
        int n1 = buy1.getCount();
        int id2 = r.hasSecondItemToBuy() ? Item.getIdFromItem(buy2.getItem()) : -1;
        int meta2 = r.hasSecondItemToBuy() ? buy2.getMetadata() : 0;
        int n2 = r.hasSecondItemToBuy() ? buy2.getCount() : 0;
        int idSell = Item.getIdFromItem(sell.getItem());
        int metaSell = sell.getMetadata();
        int nSell = sell.getCount();
        return new Offer(id1, meta1, n1, id2, meta2, n2, idSell, metaSell, nSell, enchantsOf(sell));
    }

    static int[] enchantsOf(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) return null;
        NBTTagCompound tag = stack.getTagCompound();
        List<int[]> out = new ArrayList<int[]>();
        for (String key : new String[]{"StoredEnchantments", "ench"}) {
            NBTTagList list = tag.getTagList(key, 10);
            for (int i = 0; i < list.tagCount(); ++i) {
                NBTTagCompound c = list.getCompoundTagAt(i);
                out.add(new int[]{c.getShort("id") & 0xFFFF, c.getShort("lvl")});
            }
        }
        if (out.isEmpty()) return null;
        out.sort((a, b) -> Integer.compare(a[0], b[0]));
        int[] res = new int[out.size() * 2];
        for (int i = 0; i < out.size(); ++i) {
            res[2 * i] = out.get(i)[0];
            res[2 * i + 1] = out.get(i)[1];
        }
        return res;
    }

    /**
     * Finds career (1-based) and level whose cumulative item pattern matches the
     * offers that the villager shows now. Returns {careerId, careerLevel}.
     */
    public static int[] detectCareer(VillagerProfession prof, List<Offer> current) {
        List<int[]> observed = new ArrayList<int[]>();
        for (Offer o : current) observed.add(patternOf(o));
        // Deterministic RNG used only for the item pattern. The value 49 avoids the
        // enchantment loop (nextInt(50) must be larger than the enchantment power).
        Rng fixed = new Rng() {
            public int nextInt(int bound) {
                return bound <= 0 ? 0 : 49 % bound;
            }

            public float nextFloat() {
                return 49.0f / 16777216.0f;
            }

            public int nextBits(int bits) {
                return bits <= 0 ? 0 : 49 & ((1 << bits) - 1);
            }
        };
        List<VillagerCareer> careers = careers(prof);
        for (int c = 0; c < careers.size(); ++c) {
            List<int[]> cumulative = new ArrayList<int[]>();
            for (int level = 1; level <= 8; ++level) {
                List<EntityVillager.ITradeList> trades = careers.get(c).getTrades(level - 1);
                if (trades == null) break;
                Result r = generate(fixed, prof, c + 1, level);
                for (Offer o : r.candidates) cumulative.add(patternOf(o));
                if (samePattern(cumulative, observed)) return new int[]{c + 1, level};
            }
        }
        return new int[]{1, 1};
    }

    private static int[] patternOf(Offer o) {
        // Filled map metadata is a per-world map id, so ignore it for the pattern.
        return new int[]{o.id1, o.id1 == FILLED_MAP ? 0 : o.meta1,
                o.id2, o.id2 == FILLED_MAP ? 0 : o.meta2,
                o.idSell, o.idSell == FILLED_MAP ? 0 : o.metaSell};
    }

    private static boolean samePattern(List<int[]> a, List<int[]> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); ++i) {
            if (!Arrays.equals(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    /** Minimal IMerchant passed to the trade list entries; only getWorld/getPos are used by maps. */
    private static final class DummyMerchant implements IMerchant {
        public void setCustomer(net.minecraft.entity.player.EntityPlayer player) {
        }

        public net.minecraft.entity.player.EntityPlayer getCustomer() {
            return null;
        }

        public MerchantRecipeList getRecipes(net.minecraft.entity.player.EntityPlayer player) {
            return null;
        }

        public void setRecipes(MerchantRecipeList recipeList) {
        }

        public void useRecipe(MerchantRecipe recipe) {
        }

        public void verifySellingItem(ItemStack stack) {
        }

        public ITextComponent getDisplayName() {
            return new TextComponentString("");
        }

        public World getWorld() {
            return null;
        }

        public BlockPos getPos() {
            return BlockPos.ORIGIN;
        }
    }
}
