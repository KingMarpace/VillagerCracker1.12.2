/*
 * Decompiled with CFR 0.152.
 */
package villagerrng;

import java.util.ArrayList;
import java.util.List;

public final class Reticulo {
    private Reticulo() {
    }

    public static List<Long> buscar(long[] lArray, long[] lArray2, long[] lArray3, int n, int n2) {
        int n3;
        double d;
        int n4 = lArray.length;
        long l = 1L << n;
        long[][] lArray4 = new long[n4][n4];
        lArray4[0][0] = 1L;
        for (int i = 1; i < n4; ++i) {
            lArray4[0][i] = lArray[i] & l - 1L;
            lArray4[i][i] = l;
        }
        Reticulo.lll(lArray4, 0.99);
        double[][] dArray = new double[n4][n4];
        double[][] dArray2 = new double[n4][n4];
        double[] dArray3 = new double[n4];
        for (int i = 0; i < n4; ++i) {
            int n5;
            for (n5 = 0; n5 < n4; ++n5) {
                dArray[i][n5] = lArray4[i][n5];
            }
            for (n5 = 0; n5 < i; ++n5) {
                int n6;
                double d2 = 0.0;
                for (n6 = 0; n6 < n4; ++n6) {
                    d2 += (double)lArray4[i][n6] * dArray[n5][n6];
                }
                dArray2[i][n5] = d2 / dArray3[n5];
                for (n6 = 0; n6 < n4; ++n6) {
                    double[] dArray4 = dArray[i];
                    int n7 = n6;
                    dArray4[n7] = dArray4[n7] - dArray2[i][n5] * dArray[n5][n6];
                }
            }
            d = 0.0;
            for (n3 = 0; n3 < n4; ++n3) {
                d += dArray[i][n3] * dArray[i][n3];
            }
            dArray3[i] = d;
        }
        double[] dArray5 = new double[n4];
        d = 0.0;
        for (n3 = 0; n3 < n4; ++n3) {
            dArray5[n3] = (double)lArray2[n3] / 2.0 + (double)lArray3[n3] / 2.0;
            double d3 = ((double)lArray3[n3] - (double)lArray2[n3]) / 2.0 + 1.0;
            d += d3 * d3;
        }
        double[] dArray6 = new double[n4];
        for (int i = 0; i < n4; ++i) {
            double d4 = 0.0;
            for (int j = 0; j < n4; ++j) {
                d4 += dArray5[j] * dArray[i][j];
            }
            dArray6[i] = d4 / dArray3[i];
        }
        ArrayList<Long> arrayList = new ArrayList<Long>();
        long[] lArray5 = new long[n4];
        Reticulo.enumerar(n4 - 1, 0.0, d, lArray5, lArray4, dArray2, dArray3, dArray6, lArray2, lArray3, arrayList, n2);
        return arrayList;
    }

    private static void enumerar(int n, double d, double d2, long[] lArray, long[][] lArray2, double[][] dArray, double[] dArray2, double[] dArray3, long[] lArray3, long[] lArray4, List<Long> list, int n2) {
        if (list.size() >= n2) {
            return;
        }
        int n3 = lArray.length;
        double d3 = dArray3[n];
        for (int i = n + 1; i < n3; ++i) {
            d3 -= (double)lArray[i] * dArray[i][n];
        }
        double d4 = d2 - d;
        if (d4 < 0.0) {
            return;
        }
        double d5 = Math.sqrt(d4 / dArray2[n]);
        long l = (long)Math.ceil(d3 - d5);
        long l2 = (long)Math.floor(d3 + d5);
        for (long i = l; i <= l2; ++i) {
            lArray[n] = i;
            double d6 = (double)i - d3;
            double d7 = d + d6 * d6 * dArray2[n];
            if (n == 0) {
                boolean bl = true;
                long l3 = 0L;
                for (int j = 0; j < n3 && bl; ++j) {
                    long l4 = 0L;
                    for (int k = 0; k < n3; ++k) {
                        l4 += lArray[k] * lArray2[k][j];
                    }
                    if (l4 < lArray3[j] || l4 > lArray4[j]) {
                        bl = false;
                    }
                    if (j != 0) continue;
                    l3 = l4;
                }
                if (!bl) continue;
                list.add(l3);
                if (list.size() < n2) continue;
                return;
            }
            Reticulo.enumerar(n - 1, d7, d2, lArray, lArray2, dArray, dArray2, dArray3, lArray3, lArray4, list, n2);
        }
        lArray[n] = 0L;
    }

    static void lll(long[][] lArray, double d) {
        int n;
        int n2 = lArray.length;
        int n3 = lArray[0].length;
        double[][] dArray = new double[n2][n2];
        double[] dArray2 = new double[n2];
        double[][] dArray3 = new double[n2][n3];
        for (n = 0; n < n2; ++n) {
            int n4;
            for (n4 = 0; n4 < n3; ++n4) {
                dArray3[n][n4] = lArray[n][n4];
            }
            for (n4 = 0; n4 < n; ++n4) {
                int n5;
                double d2 = 0.0;
                for (n5 = 0; n5 < n3; ++n5) {
                    d2 += (double)lArray[n][n5] * dArray3[n4][n5];
                }
                dArray[n][n4] = d2 / dArray2[n4];
                for (n5 = 0; n5 < n3; ++n5) {
                    double[] dArray4 = dArray3[n];
                    int n6 = n5;
                    dArray4[n6] = dArray4[n6] - dArray[n][n4] * dArray3[n4][n5];
                }
            }
            double d3 = 0.0;
            for (int i = 0; i < n3; ++i) {
                d3 += dArray3[n][i] * dArray3[n][i];
            }
            dArray2[n] = d3;
        }
        n = 1;
        int n7 = 0;
        while (n < n2 && n7++ < 200000) {
            Reticulo.reducir(lArray, dArray, n, n - 1);
            if (dArray2[n] < (d - dArray[n][n - 1] * dArray[n][n - 1]) * dArray2[n - 1]) {
                double d4;
                int n8;
                double d5 = dArray[n][n - 1];
                double d6 = dArray2[n] + d5 * d5 * dArray2[n - 1];
                dArray[n][n - 1] = d5 * dArray2[n - 1] / d6;
                dArray2[n] = dArray2[n - 1] * dArray2[n] / d6;
                dArray2[n - 1] = d6;
                long[] lArray2 = lArray[n];
                lArray[n] = lArray[n - 1];
                lArray[n - 1] = lArray2;
                for (n8 = 0; n8 < n - 1; ++n8) {
                    d4 = dArray[n][n8];
                    dArray[n][n8] = dArray[n - 1][n8];
                    dArray[n - 1][n8] = d4;
                }
                for (n8 = n + 1; n8 < n2; ++n8) {
                    d4 = dArray[n8][n];
                    dArray[n8][n] = dArray[n8][n - 1] - d5 * d4;
                    dArray[n8][n - 1] = d4 + dArray[n][n - 1] * dArray[n8][n];
                }
                n = Math.max(1, n - 1);
                continue;
            }
            for (int i = n - 2; i >= 0; --i) {
                Reticulo.reducir(lArray, dArray, n, i);
            }
            ++n;
        }
    }

    private static void reducir(long[][] lArray, double[][] dArray, int n, int n2) {
        if (Math.abs(dArray[n][n2]) > 0.5) {
            int n3;
            long l = Math.round(dArray[n][n2]);
            for (n3 = 0; n3 < lArray[n].length; ++n3) {
                long[] lArray2 = lArray[n];
                int n4 = n3;
                lArray2[n4] = lArray2[n4] - l * lArray[n2][n3];
            }
            double[] dArray2 = dArray[n];
            int n5 = n2;
            dArray2[n5] = dArray2[n5] - (double)l;
            for (n3 = 0; n3 < n2; ++n3) {
                double[] dArray3 = dArray[n];
                int n6 = n3;
                dArray3[n6] = dArray3[n6] - (double)l * dArray[n2][n3];
            }
        }
    }
}

