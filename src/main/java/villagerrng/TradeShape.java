package villagerrng;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerCareer;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerProfession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One trade list entry from the next career level. Stores the allowed price range
 * and the configurable enchantment choice for enchanted books and items.
 */
public final class TradeShape {
    public static final int BUY = 0;
    public static final int SELL = 1;
    public static final int SELL_MANY = 2;
    public static final int MIXED = 3;
    public static final int BOOK = 4;
    public static final int ENCHANTED_ITEM = 5;
    public static final int MAP = 6;
    public static final int UNKNOWN = 7;

    public final int kind;
    /** Bought item for BUY/MIXED, or sold item for the other kinds. */
    public final int itemA, metaA;
    public final int itemB, metaB;
    public final String mapName;

    private int min1, max1, min2, max2;
    public int value1, value2;

    /** Selected enchantment and level for BOOK trades. */
    public int enchantment = -1;
    public int enchantmentLevel = 1;
    /** Selected enchantment requirements {id, level} for ENCHANTED_ITEM trades. */
    public final List<int[]> chosenEnchants = new ArrayList<int[]>();
    /** Available enchantments: all for BOOK, applicable for ENCHANTED_ITEM. */
    public final List<Integer> enchantIds = new ArrayList<Integer>();

    private static List<Integer> allEnchantsCache;

    private TradeShape(int kind, int itemA, int metaA, int itemB, int metaB,
                       int min1, int max1, int min2, int max2, String mapName) {
        this.kind = kind;
        this.itemA = itemA;
        this.metaA = metaA;
        this.itemB = itemB;
        this.metaB = metaB;
        this.min1 = Math.min(min1, max1);
        this.max1 = Math.max(min1, max1);
        this.min2 = Math.min(min2, max2);
        this.max2 = Math.max(min2, max2);
        this.mapName = mapName;
        this.value1 = this.min1;
        this.value2 = this.min2;
    }

    private static TradeShape unknown() {
        return new TradeShape(UNKNOWN, 0, 0, 0, 0, 0, 0, 0, 0, null);
    }

    /** Lists the trade shapes of the level after 'currentLevel' (1-based). */
    public static List<TradeShape> next(VillagerProfession prof, int career, int currentLevel) {
        List<TradeShape> out = new ArrayList<TradeShape>();
        if (prof == null || career < 1) return out;
        List<VillagerCareer> careers = Offers.careers(prof);
        if (career > careers.size()) return out;
        List<EntityVillager.ITradeList> trades = careers.get(career - 1).getTrades(currentLevel);
        if (trades == null) return out;
        for (EntityVillager.ITradeList trade : trades) {
            TradeShape shape = from(trade);
            if (shape != null) out.add(shape);
        }
        return out;
    }

    static TradeShape from(Object trade) {
        if (trade instanceof EntityVillager.EmeraldForItems) {
            EntityVillager.EmeraldForItems t = (EntityVillager.EmeraldForItems) trade;
            if (t.buyingItem == null) return unknown();
            int[] r = range(t.price);
            return new TradeShape(BUY, Item.getIdFromItem(t.buyingItem), 0, 0, 0, r[0], r[1], 0, 0, null);
        }
        if (trade instanceof EntityVillager.ListItemForEmeralds) {
            EntityVillager.ListItemForEmeralds t = (EntityVillager.ListItemForEmeralds) trade;
            if (t.itemToBuy == null || t.itemToBuy.isEmpty()) return unknown();
            int id = Item.getIdFromItem(t.itemToBuy.getItem());
            int meta = t.itemToBuy.getMetadata();
            int[] r = range(t.priceInfo);
            if (r[1] < 0) {
                // Negative price: the villager sells -price items for 1 emerald.
                return new TradeShape(SELL_MANY, 0, 0, id, meta, -r[1], -r[0], 0, 0, null);
            }
            if (r[0] < 0) r = new int[]{1, r[1]};
            return new TradeShape(SELL, 0, 0, id, meta, r[0], r[1], 0, 0, null);
        }
        if (trade instanceof EntityVillager.ItemAndEmeraldToItem) {
            EntityVillager.ItemAndEmeraldToItem t = (EntityVillager.ItemAndEmeraldToItem) trade;
            if (t.buyingItemStack == null || t.sellingItemstack == null) return unknown();
            int[] ra = range(t.buyingPriceInfo);
            int[] rb = range(t.sellingPriceInfo);
            return new TradeShape(MIXED, Item.getIdFromItem(t.buyingItemStack.getItem()),
                    t.buyingItemStack.getMetadata(), Item.getIdFromItem(t.sellingItemstack.getItem()),
                    t.sellingItemstack.getMetadata(), ra[0], ra[1], rb[0], rb[1], null);
        }
        if (trade instanceof EntityVillager.ListEnchantedBookForEmeralds) {
            TradeShape s = new TradeShape(BOOK, Offers.BOOK, 0, Offers.ENCHANTED_BOOK, 0, 0, 0, 0, 0, null);
            s.enchantIds.addAll(allEnchants());
            if (!s.enchantIds.isEmpty()) {
                s.enchantment = s.enchantIds.get(0);
                int[] levels = s.levelsFor(s.enchantment);
                s.enchantmentLevel = levels.length > 0 ? levels[levels.length - 1] : 1;
            }
            s.updateBookRange();
            return s;
        }
        if (trade instanceof EntityVillager.ListEnchantedItemForEmeralds) {
            EntityVillager.ListEnchantedItemForEmeralds t = (EntityVillager.ListEnchantedItemForEmeralds) trade;
            if (t.enchantedItemStack == null || t.enchantedItemStack.isEmpty()) return unknown();
            int id = Item.getIdFromItem(t.enchantedItemStack.getItem());
            int meta = t.enchantedItemStack.getMetadata();
            int[] r = range(t.priceInfo);
            TradeShape s = new TradeShape(ENCHANTED_ITEM, 0, 0, id, meta, r[0], r[1], 0, 0, null);
            s.enchantIds.addAll(toolEnchants(id));
            return s;
        }
        String className = trade == null ? "" : trade.getClass().getSimpleName();
        if (className.contains("TreasureMap")) {
            EntityVillager.PriceInfo price = (EntityVillager.PriceInfo) Offers.getField(trade, "value");
            if (price == null) return unknown();
            int[] r = range(price);
            Object dest = Offers.getField(trade, "destination");
            String name = dest instanceof String ? (String) dest : null;
            return new TradeShape(MAP, 0, 0, Offers.FILLED_MAP, 0, r[0], r[1], 0, 0, name);
        }
        return unknown();
    }

    static int[] range(EntityVillager.PriceInfo p) {
        if (p == null) return new int[]{1, 1};
        int a = p.getFirst();
        int b = p.getSecond();
        if (a >= b) return new int[]{a, a};
        return new int[]{a, b};
    }

    static List<Integer> allEnchants() {
        if (allEnchantsCache == null) {
            List<Integer> ids = new ArrayList<Integer>();
            for (Enchantment e : Enchantment.REGISTRY) {
                if (e != null) ids.add(Enchantment.getEnchantmentID(e));
            }
            Collections.sort(ids);
            allEnchantsCache = ids;
        }
        return allEnchantsCache;
    }

    static List<Integer> toolEnchants(int itemId) {
        List<Integer> out = new ArrayList<Integer>();
        Item item = Item.getItemById(itemId);
        if (item == null) return out;
        ItemStack stack = new ItemStack(item);
        for (int id : allEnchants()) {
            Enchantment e = Enchantment.getEnchantmentByID(id);
            if (e == null || e.isTreasureEnchantment()) continue;
            if (!e.canApplyAtEnchantingTable(stack)) continue;
            if (toolLevels(itemId, id).length == 0) continue;
            out.add(id);
        }
        return out;
    }

    /**
     * Levels of an enchantment that a villager's ListEnchantedItemForEmeralds trade can
     * produce on this item. The game rolls 5..19 for the enchantment power, adds the
     * item enchantability bonus and applies a small random factor.
     */
    static int[] toolLevels(int itemId, int enchId) {
        Enchantment e = Enchantment.getEnchantmentByID(enchId);
        Item item = Item.getItemById(itemId);
        if (e == null || item == null) return new int[0];
        ItemStack stack = new ItemStack(item);
        if (e.isTreasureEnchantment() || !e.canApplyAtEnchantingTable(stack)) return new int[0];
        int enchantability = item.getItemEnchantability(stack);
        if (enchantability <= 0) return new int[0];
        int maxPower = Math.round((20 + 2 * (enchantability / 4)) * 1.15F);
        List<Integer> levels = new ArrayList<Integer>();
        for (int level = e.getMinLevel(); level <= e.getMaxLevel(); ++level) {
            int lo = Math.max(5, e.getMinEnchantability(level));
            int hi = Math.min(maxPower, e.getMaxEnchantability(level));
            if (level < e.getMaxLevel()) {
                hi = Math.min(hi, e.getMinEnchantability(level + 1) - 1);
            }
            if (lo <= hi) levels.add(level);
        }
        int[] res = new int[levels.size()];
        for (int i = 0; i < res.length; ++i) res[i] = levels.get(i);
        return res;
    }

    /** Levels the player can pick for an enchantment on this trade. */
    public int[] levelsFor(int enchId) {
        if (kind == BOOK) {
            Enchantment e = Enchantment.getEnchantmentByID(enchId);
            if (e == null) return new int[0];
            int[] out = new int[e.getMaxLevel() - e.getMinLevel() + 1];
            for (int i = 0; i < out.length; ++i) out[i] = e.getMinLevel() + i;
            return out;
        }
        if (kind == ENCHANTED_ITEM) return toolLevels(itemB, enchId);
        return new int[0];
    }

    private void updateBookRange() {
        Enchantment e = Enchantment.getEnchantmentByID(enchantment);
        int lvl = Math.max(1, enchantmentLevel);
        int low = 2 + 3 * lvl;
        int high = 2 + (5 + lvl * 10 - 1) + 3 * lvl;
        if (e != null && e.isTreasureEnchantment()) {
            low *= 2;
            high *= 2;
        }
        low = Math.min(64, low);
        high = Math.min(64, high);
        min1 = low;
        max1 = Math.max(low, high);
        value1 = clamp(value1, min1, max1);
    }

    public void setBookEnchantment(int enchId) {
        if (kind != BOOK) return;
        enchantment = enchId;
        int[] levels = levelsFor(enchId);
        if (levels.length > 0) enchantmentLevel = levels[levels.length - 1];
        updateBookRange();
    }

    public void cycleBookLevel(int dir) {
        if (kind != BOOK) return;
        int[] levels = levelsFor(enchantment);
        if (levels.length == 0) return;
        int idx = 0;
        for (int i = 0; i < levels.length; ++i) {
            if (levels[i] == enchantmentLevel) idx = i;
        }
        idx = (idx + dir + levels.length) % levels.length;
        enchantmentLevel = levels[idx];
        updateBookRange();
    }

    public boolean isChosen(int enchId) {
        for (int[] p : chosenEnchants) {
            if (p[0] == enchId) return true;
        }
        return false;
    }

    public int chosenLevel(int enchId) {
        for (int[] p : chosenEnchants) {
            if (p[0] == enchId) return p[1];
        }
        return 0;
    }

    public void toggleEnchant(int enchId) {
        if (kind != ENCHANTED_ITEM) return;
        for (int i = 0; i < chosenEnchants.size(); ++i) {
            if (chosenEnchants.get(i)[0] == enchId) {
                chosenEnchants.remove(i);
                return;
            }
        }
        int[] levels = levelsFor(enchId);
        if (levels.length == 0) return;
        chosenEnchants.add(new int[]{enchId, levels[levels.length - 1]});
    }

    public void cycleToolLevel(int enchId, int dir) {
        if (kind != ENCHANTED_ITEM) return;
        int[] levels = levelsFor(enchId);
        if (levels.length == 0) return;
        for (int[] p : chosenEnchants) {
            if (p[0] != enchId) continue;
            int idx = 0;
            for (int i = 0; i < levels.length; ++i) {
                if (levels[i] == p[1]) idx = i;
            }
            idx = (idx + dir + levels.length) % levels.length;
            p[1] = levels[idx];
            return;
        }
    }

    public int fieldCount() {
        switch (kind) {
            case BUY:
            case SELL:
            case SELL_MANY:
            case BOOK:
            case ENCHANTED_ITEM:
            case MAP:
                return 1;
            case MIXED:
                return 2;
            default:
                return 0;
        }
    }

    public String fieldLabel(int idx) {
        switch (kind) {
            case BUY:
            case SELL_MANY:
                return "Items";
            case MIXED:
                return idx == 0 ? "Buy items" : "Sell items";
            case SELL:
            case BOOK:
            case ENCHANTED_ITEM:
            case MAP:
                return "Emeralds";
            default:
                return "";
        }
    }

    public int fieldMin(int idx) {
        return idx == 0 ? min1 : min2;
    }

    public int fieldMax(int idx) {
        return idx == 0 ? max1 : max2;
    }

    public int getValue(int idx) {
        return idx == 0 ? value1 : value2;
    }

    public void setValue(int idx, int v) {
        if (idx < 0 || idx >= fieldCount()) return;
        if (idx == 0) value1 = clamp(v, min1, max1);
        else value2 = clamp(v, min2, max2);
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static String enchantLabel(int id) {
        String n = Offers.enchantmentName(id);
        if (n.isEmpty()) return n;
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    public String title() {
        switch (kind) {
            case BUY: return "Items for an emerald";
            case SELL: return "Sell " + Offers.itemName(itemB, metaB);
            case SELL_MANY: return "Sell " + Offers.itemName(itemB, metaB) + " in bulk";
            case MIXED: return "Sell " + Offers.itemName(itemB, metaB) + " for " + Offers.itemName(itemA, metaA);
            case BOOK: return "Enchanted book trade";
            case ENCHANTED_ITEM: return "Enchanted " + Offers.itemName(itemB, metaB);
            case MAP: return "Explorer map";
            default: return "Unsupported trade";
        }
    }

    public String summary() {
        switch (kind) {
            case BUY:
                return value1 + " " + Offers.itemName(itemA, metaA) + " -> 1 Emerald";
            case SELL:
                return value1 + " Emeralds -> 1 " + Offers.itemName(itemB, metaB);
            case SELL_MANY:
                return "1 Emerald -> " + value1 + " " + Offers.itemName(itemB, metaB);
            case MIXED:
                return value1 + " " + Offers.itemName(itemA, metaA) + " + 1 Emerald -> " + value2 + " "
                        + Offers.itemName(itemB, metaB);
            case BOOK:
                return "1 Book + " + value1 + " Emeralds -> " + enchantLabel(enchantment) + " "
                        + Targets.roman(enchantmentLevel) + " Book";
            case ENCHANTED_ITEM: {
                StringBuilder sb = new StringBuilder();
                for (int[] p : chosenEnchants) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(enchantLabel(p[0])).append(' ').append(Targets.roman(p[1]));
                }
                return value1 + " Emeralds -> " + Offers.itemName(itemB, metaB)
                        + (sb.length() == 0 ? " (any enchantment)" : " (" + sb + ")");
            }
            case MAP:
                return value1 + " Emeralds + Compass -> "
                        + (mapName == null ? "Filled Map" : mapName + " Map");
            default:
                return "Unsupported trade";
        }
    }

    public String description() {
        return "next trade: " + summary();
    }

    /** Objective that matches exactly the configured trade. */
    public Searcher.Objective objective() {
        final int v1 = value1;
        final int v2 = value2;
        switch (kind) {
            case BUY:
                return o -> o.id1 == itemA && o.meta1 == metaA && o.n1 == v1 && o.id2 < 0
                        && o.idSell == Offers.EMERALD && o.nSell == 1;
            case SELL:
                return o -> o.id1 == Offers.EMERALD && o.n1 == v1 && o.id2 < 0
                        && o.idSell == itemB && o.metaSell == metaB && o.nSell == 1;
            case SELL_MANY:
                return o -> o.id1 == Offers.EMERALD && o.n1 == 1 && o.id2 < 0
                        && o.idSell == itemB && o.metaSell == metaB && o.nSell == v1;
            case MIXED:
                return o -> o.id1 == itemA && o.meta1 == metaA && o.n1 == v1
                        && o.id2 == Offers.EMERALD && o.n2 == 1
                        && o.idSell == itemB && o.metaSell == metaB && o.nSell == v2;
            case BOOK: {
                final int ench = enchantment;
                final int lvl = enchantmentLevel;
                return o -> o.id1 == Offers.BOOK && o.n1 == 1 && o.id2 == Offers.EMERALD && o.n2 == v1
                        && o.idSell == Offers.ENCHANTED_BOOK && o.nSell == 1
                        && Targets.has(o, ench, lvl);
            }
            case ENCHANTED_ITEM: {
                final List<int[]> req = new ArrayList<int[]>();
                for (int[] p : chosenEnchants) req.add(p.clone());
                return o -> {
                    if (o.id1 != Offers.EMERALD || o.n1 != v1 || o.id2 >= 0
                            || o.idSell != itemB || o.metaSell != metaB || o.nSell != 1) return false;
                    for (int[] p : req) {
                        if (!Targets.has(o, p[0], p[1])) return false;
                    }
                    return true;
                };
            }
            case MAP:
                return o -> o.id1 == Offers.EMERALD && o.n1 == v1 && o.id2 == Offers.COMPASS
                        && o.n2 == 1 && o.idSell == Offers.FILLED_MAP && o.nSell == 1;
            default:
                return o -> false;
        }
    }
}
