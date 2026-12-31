package villagerrng;

import java.util.List;

/**
 * Target offer descriptions. Config values use these English names:
 * unbreaking3, efficiency5, silk, fortune3, sharpness5, looting3, protection4,
 * power5, infinity, pick, efficiency5_17, book:ID:LEVEL[:PRICE], offer:ID1:ID2,
 * tool:ITEM:MAXPRICE[:ENC:LVL...].
 */
public final class Targets {
    public static final String[] LIST = {"unbreaking3", "efficiency5", "silk", "fortune3",
            "sharpness5", "looting3", "protection4", "power5", "infinity", "pick", "efficiency5_17"};
    private static final String[] ROMANS = {"0", "I", "II", "III", "IV", "V"};

    private Targets() {
    }

    static boolean has(Offers.Offer offer, int id, int level) {
        if (offer.enchants == null) return false;
        for (int i = 0; i + 1 < offer.enchants.length; i += 2) {
            if (offer.enchants[i] == id && offer.enchants[i + 1] == level) return true;
        }
        return false;
    }

    static boolean hasAtLeast(Offers.Offer offer, int id, int level) {
        if (offer.enchants == null) return false;
        for (int i = 0; i + 1 < offer.enchants.length; i += 2) {
            if (offer.enchants[i] == id && offer.enchants[i + 1] >= level) return true;
        }
        return false;
    }

    static Searcher.Objective book(int id, int level, int maxPrice) {
        return o -> o.idSell == Offers.ENCHANTED_BOOK && has(o, id, level)
                && (maxPrice < 0 || o.n2 <= maxPrice);
    }

    public static boolean tradable(Offers.Offer offer) {
        return offer.n1 <= 64 && (offer.id2 < 0 || offer.n2 <= 64);
    }

    /** Checks if one of the offers the villager has right now already satisfies the target. */
    public static Offers.Offer current(String name, List<Offers.Offer> offers) {
        Searcher.Objective objective = byName(name);
        for (Offers.Offer o : offers) {
            if (objective.matches(o)) return o;
        }
        return null;
    }

    public static Searcher.Objective byName(String name) {
        Searcher.Objective base = base(name);
        return o -> tradable(o) && base.matches(o);
    }

    static Searcher.Objective base(String name) {
        if (name.startsWith("tool:")) {
            String[] p = name.split(":");
            int item = Integer.parseInt(p[1]);
            int maxPrice = Integer.parseInt(p[2]);
            return o -> {
                if (o.id1 != Offers.EMERALD || o.idSell != item || o.n1 > maxPrice) return false;
                int k = 3;
                while (k + 1 < p.length) {
                    if (!hasAtLeast(o, Integer.parseInt(p[k]), Integer.parseInt(p[k + 1]))) return false;
                    k += 2;
                }
                return true;
            };
        }
        if (name.startsWith("offer:")) {
            String[] p = name.split(":");
            int id1 = Integer.parseInt(p[1]);
            int idSell = Integer.parseInt(p[2]);
            return o -> o.id1 == id1 && o.idSell == idSell;
        }
        switch (name) {
            case "unbreaking3": return book(34, 3, -1);
            case "efficiency5": return book(32, 5, -1);
            case "efficiency5_17": return book(32, 5, 17);
            case "silk": return book(33, 1, -1);
            case "fortune3": return book(35, 3, -1);
            case "sharpness5": return book(16, 5, -1);
            case "looting3": return book(21, 3, -1);
            case "protection4": return book(0, 4, -1);
            case "power5": return book(48, 5, -1);
            case "infinity": return book(51, 1, -1);
            case "pick":
                return o -> o.idSell == 278 && has(o, 32, 3) && has(o, 34, 3) && has(o, 33, 1);
            default:
                break;
        }
        if (name.startsWith("book:")) {
            String[] p = name.split(":");
            return book(Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    p.length > 3 ? Integer.parseInt(p[3]) : -1);
        }
        throw new IllegalArgumentException("Unknown target: " + name);
    }

    static String roman(int n) {
        return n < ROMANS.length ? ROMANS[n] : "" + n;
    }

    static String asBook(String name) {
        switch (name) {
            case "unbreaking3": return "book:34:3";
            case "efficiency5": return "book:32:5";
            case "silk": return "book:33:1";
            case "fortune3": return "book:35:3";
            case "sharpness5": return "book:16:5";
            case "looting3": return "book:21:3";
            case "protection4": return "book:0:4";
            case "power5": return "book:48:5";
            case "infinity": return "book:51:1";
            default: return name;
        }
    }

    public static String shortName(String name) {
        if (name.startsWith("tool:")) {
            String[] p = name.split(":");
            StringBuilder sb = new StringBuilder();
            int k = 3;
            while (k + 1 < p.length) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Offers.enchantmentName(Integer.parseInt(p[k]))).append(' ')
                        .append(roman(Integer.parseInt(p[k + 1])));
                k += 2;
            }
            return Offers.itemName(Integer.parseInt(p[1])) + (sb.length() == 0 ? "" : ": " + sb)
                    + " <= " + p[2];
        }
        if (name.startsWith("offer:")) {
            String[] p = name.split(":");
            int id1 = Integer.parseInt(p[1]);
            int idSell = Integer.parseInt(p[2]);
            if (idSell == Offers.EMERALD) return "buys " + Offers.itemName(id1);
            if (id1 == Offers.EMERALD) return "sells " + Offers.itemName(idSell);
            return Offers.itemName(idSell);
        }
        if (name.equals("pick")) return "diamond pickaxe (Efficiency III, Unbreaking III, Silk Touch I)";
        String book = asBook(name);
        if (book.startsWith("book:")) {
            String[] p = book.split(":");
            return Offers.enchantmentName(Integer.parseInt(p[1])) + " " + roman(Integer.parseInt(p[2]))
                    + (p.length > 3 ? " <= " + p[3] : "");
        }
        return description(name);
    }

    public static String description(String name) {
        if (name.startsWith("tool:")) return shortName(name);
        if (name.startsWith("offer:")) return shortName(name);
        if (name.equals("pick")) return "diamond pickaxe (Efficiency III, Unbreaking III, Silk Touch I)";
        String book = asBook(name);
        if (book.startsWith("book:")) {
            String[] p = book.split(":");
            String e = Offers.enchantmentName(Integer.parseInt(p[1]));
            String lvl = roman(Integer.parseInt(p[2]));
            return "enchanted book " + e + " " + lvl + (p.length > 3 ? " <= " + p[3] + " emeralds" : "");
        }
        return name;
    }
}
