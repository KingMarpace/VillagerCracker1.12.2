package villagerrng;

/** Linear congruential generator helpers (java.util.Random). */
public final class Lcg {
    public static final long A = 25214903917L;
    public static final long C = 11L;
    public static final long MASK = 0xFFFFFFFFFFFFL;

    private Lcg() {
    }

    public static long paso(long l) {
        return l * A + C & MASK;
    }

    public static long[] salto(long l) {
        long a = 1L, b = 0L, ma = A, mb = C;
        while (l > 0L) {
            if ((l & 1L) != 0L) {
                a = a * ma & MASK;
                b = b * ma + mb & MASK;
            }
            mb = mb * ma + mb & MASK;
            ma = ma * ma & MASK;
            l >>= 1;
        }
        return new long[]{a, b};
    }

    public static long avanzar(long seed, long steps) {
        long[] s = salto(steps);
        return s[0] * seed + s[1] & MASK;
    }

    public static long inverso(long a, int bits) {
        long x = a;
        for (int i = 0; i < 6; ++i) {
            x *= 2L - a * x;
        }
        return bits == 64 ? x : x & (1L << bits) - 1L;
    }

    /** Sound pitch to the 0..126 tone index used by the 1.12.2 client sound. */
    public static int tono(float f, float f2) {
        float f3 = (f - f2) * 0.2f + 1.0f;
        return (int) (f3 * 63.0f);
    }

    public static int tonoTras(long seed) {
        long s1 = paso(seed);
        long s2 = paso(s1);
        return tono((float) ((int) (s1 >>> 24)) / 1.6777216E7f,
                (float) ((int) (s2 >>> 24)) / 1.6777216E7f);
    }
}
