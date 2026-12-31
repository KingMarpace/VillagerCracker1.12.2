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
public final class Ofertas {
    public static final int ESMERALDA = Item.getIdFromItem(Items.EMERALD);
    public static final int LIBRO = Item.getIdFromItem(Items.BOOK);
    public static final int LIBRO_ENCANTADO = Item.getIdFromItem(Items.ENCHANTED_BOOK);

    private Ofertas() {
    }

    public interface Rng {
        int nextInt(int bound);

        float nextFloat();

        int nextBits(int bits);
    }

    public static Random comoRandom(final Rng rng) {
        return new Random() {
            @Override
            protected int next(int bits) {
                return rng.nextBits(bits);
            }
        };
    }

    public static final class Resultado {
        public final List<Oferta> candidatas = new ArrayList<Oferta>();
        public boolean incompleto;
    }

    public static final class Oferta {
        public final int id1, n1, id2, n2, idVende, nVende;
        public final int[] encs;
        public final int encantamiento, nivel;

        public Oferta(int id1, int n1, int id2, int n2, int idVende, int nVende, int[] encs) {
            this.id1 = id1;
            this.n1 = n1;
            this.id2 = id2;
            this.n2 = n2;
            this.idVende = idVende;
            this.nVende = nVende;
            this.encs = encs == null || encs.length == 0 ? null : encs;
            this.encantamiento = this.encs == null ? -1 : this.encs[0];
            this.nivel = this.encs == null ? 0 : this.encs[1];
        }

        public boolean mismosObjetos(Oferta o) {
            return id1 == o.id1 && id2 == o.id2 && idVende == o.idVende;
        }

        @Override
        public String toString() {
            String s = n1 + " " + nombre(id1);
            if (id2 >= 0) s += " + " + n2 + " " + nombre(id2);
            s += " -> " + nVende + " " + nombre(idVende);
            if (encs != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i + 1 < encs.length; i += 2) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(nombreEncantamiento(encs[i])).append(' ').append(encs[i + 1]);
                }
                s += " (" + sb + ")";
            }
            return s;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Oferta)) return false;
            Oferta x = (Oferta) o;
            return mismosObjetos(x) && n1 == x.n1 && n2 == x.n2 && nVende == x.nVende
                    && Arrays.equals(encs, x.encs);
        }

        @Override
        public int hashCode() {
            return toString().hashCode();
        }
    }

    public static String nombre(int id) {
        try {
            Item item = Item.getItemById(id);
            if (item != null) {
                return new ItemStack(item).getDisplayName();
            }
        } catch (Throwable ignored) {
        }
        return "item#" + id;
    }

    public static String nombreEncantamiento(int id) {
        try {
            Enchantment e = Enchantment.getEnchantmentByID(id);
            if (e != null) {
                String n = e.getName();
                return n.startsWith("enchantment.") ? n.substring(12) : n;
            }
        } catch (Throwable ignored) {
        }
        return "enchantment#" + id;
    }

    @SuppressWarnings("unchecked")
    static List<VillagerCareer> carreras(VillagerProfession prof) {
        try {
            Field f = VillagerProfession.class.getDeclaredField("careers");
            f.setAccessible(true);
            return (List<VillagerCareer>) f.get(prof);
        } catch (Throwable t) {
            return new ArrayList<VillagerCareer>();
        }
    }

    /** Runs the real trade list entries of one career level and returns the added offers. */
    public static Resultado generar(Rng rng, VillagerProfession prof, int careerId, int careerLevel) {
        Resultado res = new Resultado();
        if (prof == null) {
            res.incompleto = true;
            return res;
        }
        List<VillagerCareer> careers = carreras(prof);
        if (careerId < 1 || careerId > careers.size() || careerLevel < 1) {
            return res;
        }
        List<EntityVillager.ITradeList> trades = careers.get(careerId - 1).getTrades(careerLevel - 1);
        if (trades == null) return res;
        Random random = comoRandom(rng);
        MerchantRecipeList recipes = new MerchantRecipeList();
        IMerchant dummy = new DummyMerchant();
        for (EntityVillager.ITradeList trade : trades) {
            String name = trade.getClass().getSimpleName();
            if (name.equals("TreasureMapForEmeralds")) {
                try {
                    Field f = trade.getClass().getDeclaredField("value");
                    f.setAccessible(true);
                    EntityVillager.PriceInfo price = (EntityVillager.PriceInfo) f.get(trade);
                    int p = price == null ? 1 : price.getPrice(random);
                    recipes.add(new MerchantRecipe(
                            new ItemStack(Items.EMERALD, p),
                            new ItemStack(Items.COMPASS),
                            new ItemStack(Items.FILLED_MAP)));
                } catch (Throwable t) {
                    res.incompleto = true;
                }
                continue;
            }
            try {
                trade.addMerchantRecipe(dummy, recipes, random);
            } catch (Throwable t) {
                res.incompleto = true;
            }
        }
        for (MerchantRecipe recipe : recipes) {
            res.candidatas.add(desde(recipe));
        }
        return res;
    }

    public static Oferta desde(MerchantRecipe r) {
        ItemStack buy1 = r.getItemToBuy();
        ItemStack buy2 = r.getSecondItemToBuy();
        ItemStack sell = r.getItemToSell();
        int id1 = Item.getIdFromItem(buy1.getItem());
        int n1 = buy1.getCount();
        int id2 = r.hasSecondItemToBuy() ? Item.getIdFromItem(buy2.getItem()) : -1;
        int n2 = r.hasSecondItemToBuy() ? buy2.getCount() : 0;
        int idv = Item.getIdFromItem(sell.getItem());
        int nv = sell.getCount();
        return new Oferta(id1, n1, id2, n2, idv, nv, encsDe(sell));
    }

    static int[] encsDe(ItemStack stack) {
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
    public static int[] detectar(VillagerProfession prof, List<Oferta> actuales) {
        List<int[]> obs = new ArrayList<int[]>();
        for (Oferta o : actuales) obs.add(new int[]{o.id1, o.id2, o.idVende});
        Rng cero = new Rng() {
            public int nextInt(int bound) {
                return 0;
            }

            public float nextFloat() {
                return 0.0f;
            }

            public int nextBits(int bits) {
                return 0;
            }
        };
        List<VillagerCareer> careers = carreras(prof);
        for (int c = 0; c < careers.size(); ++c) {
            List<int[]> acum = new ArrayList<int[]>();
            for (int level = 1; level <= 8; ++level) {
                List<EntityVillager.ITradeList> trades = careers.get(c).getTrades(level - 1);
                if (trades == null) break;
                Resultado r = generar(cero, prof, c + 1, level);
                for (Oferta o : r.candidatas) acum.add(new int[]{o.id1, o.id2, o.idVende});
                if (mismoPatron(acum, obs)) return new int[]{c + 1, level};
            }
        }
        return new int[]{1, 1};
    }

    private static boolean mismoPatron(List<int[]> a, List<int[]> b) {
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
