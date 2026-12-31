package villagerrng;

import java.util.List;

/** Target offer descriptions, same names as AldeanoRNG 1.7.10. */
public final class Objetivos {
    public static final String[] LISTA = {"irromp3", "efi5", "seda", "fortuna3", "filo5",
            "botin3", "prot4", "poder5", "infinidad", "pico", "efi5a17"};
    private static final String[] ROMANOS = {"0", "I", "II", "III", "IV", "V"};

    private Objetivos() {
    }

    static boolean tiene(Ofertas.Oferta oferta, int id, int level) {
        if (oferta.encs == null) return false;
        for (int i = 0; i + 1 < oferta.encs.length; i += 2) {
            if (oferta.encs[i] == id && oferta.encs[i + 1] == level) return true;
        }
        return false;
    }

    static boolean almenos(Ofertas.Oferta oferta, int id, int level) {
        if (oferta.encs == null) return false;
        for (int i = 0; i + 1 < oferta.encs.length; i += 2) {
            if (oferta.encs[i] == id && oferta.encs[i + 1] >= level) return true;
        }
        return false;
    }

    static Buscador.Objetivo libro(int id, int level, int maxPrice) {
        return o -> o.idVende == Ofertas.LIBRO_ENCANTADO && tiene(o, id, level)
                && (maxPrice < 0 || o.n2 <= maxPrice);
    }

    public static boolean comerciable(Ofertas.Oferta oferta) {
        return oferta.n1 <= 64 && (oferta.id2 < 0 || oferta.n2 <= 64);
    }

    /** Checks if one of the offers the villager has right now already satisfies the target. */
    public static Ofertas.Oferta actual(String name, List<Ofertas.Oferta> ofertas) {
        Buscador.Objetivo obj = porNombre(name);
        for (Ofertas.Oferta o : ofertas) {
            if (obj.vale(o)) return o;
        }
        return null;
    }

    /** 1.12.2 has several trade levels per career, so the old "already has one" rule does not apply. */
    public static boolean imposible(String name, List<Ofertas.Oferta> ofertas) {
        return false;
    }

    public static boolean posibleEn(String name, int profession) {
        return true;
    }

    public static Buscador.Objetivo porNombre(String name) {
        Buscador.Objetivo base = base(name);
        return o -> comerciable(o) && base.vale(o);
    }

    static Buscador.Objetivo base(String name) {
        if (name.startsWith("herr:")) {
            String[] p = name.split(":");
            int item = Integer.parseInt(p[1]);
            int maxPrice = Integer.parseInt(p[2]);
            return o -> {
                if (o.id1 != item || o.idVende != item || o.n2 > maxPrice) return false;
                int k = 3;
                while (k + 1 < p.length) {
                    if (!almenos(o, Integer.parseInt(p[k]), Integer.parseInt(p[k + 1]))) return false;
                    k += 2;
                }
                return true;
            };
        }
        if (name.startsWith("oferta:")) {
            String[] p = name.split(":");
            int id1 = Integer.parseInt(p[1]);
            int idV = Integer.parseInt(p[2]);
            return o -> o.id1 == id1 && o.idVende == idV;
        }
        switch (name) {
            case "irromp3": return libro(34, 3, -1);
            case "efi5": return libro(32, 5, -1);
            case "efi5a17": return libro(32, 5, 17);
            case "seda": return libro(33, 1, -1);
            case "fortuna3": return libro(35, 3, -1);
            case "filo5": return libro(16, 5, -1);
            case "botin3": return libro(21, 3, -1);
            case "prot4": return libro(0, 4, -1);
            case "poder5": return libro(48, 5, -1);
            case "infinidad": return libro(51, 1, -1);
            case "pico":
                return o -> o.idVende == 278 && tiene(o, 32, 3) && tiene(o, 34, 3) && tiene(o, 33, 1);
            default:
                break;
        }
        if (name.startsWith("libro:")) {
            String[] p = name.split(":");
            return libro(Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    p.length > 3 ? Integer.parseInt(p[3]) : -1);
        }
        throw new IllegalArgumentException("unknown objective: " + name);
    }

    static String romano(int n) {
        return n < ROMANOS.length ? ROMANOS[n] : "" + n;
    }

    static String comoLibro(String name) {
        switch (name) {
            case "irromp3": return "libro:34:3";
            case "efi5": return "libro:32:5";
            case "seda": return "libro:33:1";
            case "fortuna3": return "libro:35:3";
            case "filo5": return "libro:16:5";
            case "botin3": return "libro:21:3";
            case "prot4": return "libro:0:4";
            case "poder5": return "libro:48:5";
            case "infinidad": return "libro:51:1";
            default: return name;
        }
    }

    public static String corta(String name) {
        if (name.startsWith("herr:")) {
            String[] p = name.split(":");
            StringBuilder sb = new StringBuilder();
            int k = 3;
            while (k + 1 < p.length) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Ofertas.nombreEncantamiento(Integer.parseInt(p[k]))).append(' ')
                        .append(romano(Integer.parseInt(p[k + 1])));
                k += 2;
            }
            return Ofertas.nombre(Integer.parseInt(p[1])) + (sb.length() == 0 ? "" : ": " + sb)
                    + " <= " + p[2];
        }
        if (name.startsWith("oferta:")) {
            String[] p = name.split(":");
            int id1 = Integer.parseInt(p[1]);
            int idV = Integer.parseInt(p[2]);
            if (idV == Ofertas.ESMERALDA) return "buys " + Ofertas.nombre(id1);
            if (id1 == Ofertas.ESMERALDA) return "sells " + Ofertas.nombre(idV);
            return Ofertas.nombre(idV);
        }
        if (name.equals("pico")) return "diamond pickaxe (Efficiency III, Unbreaking III, Silk Touch I)";
        String libro = comoLibro(name);
        if (libro.startsWith("libro:")) {
            String[] p = libro.split(":");
            return Ofertas.nombreEncantamiento(Integer.parseInt(p[1])) + " " + romano(Integer.parseInt(p[2]))
                    + (p.length > 3 ? " <= " + p[3] : "");
        }
        return descripcion(name);
    }

    public static String descripcion(String name) {
        if (name.startsWith("herr:")) return corta(name);
        if (name.startsWith("oferta:")) return corta(name);
        if (name.equals("pico")) return "diamond pickaxe (Efficiency III, Unbreaking III, Silk Touch I)";
        String libro = comoLibro(name);
        if (libro.startsWith("libro:")) {
            String[] p = libro.split(":");
            String e = Ofertas.nombreEncantamiento(Integer.parseInt(p[1]));
            String lvl = romano(Integer.parseInt(p[2]));
            return "enchanted book " + e + " " + lvl + (p.length > 3 ? " <= " + p[3] + " emeralds" : "");
        }
        return name;
    }
}
