package rndtest;

import java.util.ArrayList;
import java.util.List;

/**
 * The 15 statistical tests of NIST SP 800-22 Rev. 1a.
 * A bit sequence is a byte[] whose elements are 0 or 1.
 * Parameters default to those of the NIST reference suite (sts).
 */
public final class Nist80022 {
    private Nist80022() {}

    /** Significance level used throughout SP 800-22. */
    public static final double ALPHA = 0.01;

    public static final int BLOCK_FREQUENCY_M = 128;
    public static final int TEMPLATE_M = 9;
    public static final int APPROXIMATE_ENTROPY_M = 10;
    public static final int SERIAL_M = 16;
    public static final int LINEAR_COMPLEXITY_M = 500;

    /** One P-value. pValue is NaN when the test is not applicable to the sequence. */
    public record Result(String test, String variant, double pValue, String note) {
        public String key() {
            return variant.isEmpty() ? test : test + " [" + variant + "]";
        }

        public boolean applicable() {
            return !Double.isNaN(pValue);
        }
    }

    private static Result ok(String test, String variant, double p) {
        if (Double.isNaN(p)) {
            return new Result(test, variant, 0.0, "P-value underflow");
        }
        return new Result(test, variant, Math.max(0.0, Math.min(1.0, p)), "");
    }

    private static Result na(String test, String variant, String note) {
        return new Result(test, variant, Double.NaN, note);
    }

    /** Runs every test with the default parameters. The order of the results is stable. */
    public static List<Result> runAll(byte[] eps) {
        List<Result> out = new ArrayList<>();
        out.add(frequency(eps));
        out.add(blockFrequency(eps, BLOCK_FREQUENCY_M));
        out.addAll(cumulativeSums(eps));
        out.add(runs(eps));
        out.add(longestRunOfOnes(eps));
        out.add(rank(eps));
        out.add(discreteFourierTransform(eps));
        out.addAll(nonOverlappingTemplate(eps, TEMPLATE_M));
        out.add(overlappingTemplate(eps, TEMPLATE_M));
        out.add(universal(eps));
        out.add(approximateEntropy(eps, APPROXIMATE_ENTROPY_M));
        out.addAll(randomExcursions(eps));
        out.addAll(randomExcursionsVariant(eps));
        out.addAll(serial(eps, SERIAL_M));
        out.add(linearComplexity(eps, LINEAR_COMPLEXITY_M));
        return out;
    }

    // 2.1 Frequency (Monobit) Test
    public static Result frequency(byte[] eps) {
        int n = eps.length;
        long sum = 0;
        for (byte b : eps) {
            sum += 2 * b - 1;
        }
        double sObs = Math.abs(sum) / Math.sqrt(n);
        return ok("Frequency", "", SpecialFunctions.erfc(sObs / Math.sqrt(2.0)));
    }

    // 2.2 Frequency Test within a Block
    public static Result blockFrequency(byte[] eps, int m) {
        int n = eps.length;
        int blocks = n / m;
        if (blocks == 0) {
            return na("BlockFrequency", "", "n < M");
        }
        double sum = 0;
        for (int i = 0; i < blocks; i++) {
            int ones = 0;
            for (int j = 0; j < m; j++) {
                ones += eps[i * m + j];
            }
            double v = (double) ones / m - 0.5;
            sum += v * v;
        }
        double chi2 = 4.0 * m * sum;
        return ok("BlockFrequency", "", SpecialFunctions.igamc(blocks / 2.0, chi2 / 2.0));
    }

    // 2.3 Runs Test
    public static Result runs(byte[] eps) {
        int n = eps.length;
        long ones = 0;
        for (byte b : eps) {
            ones += b;
        }
        double pi = (double) ones / n;
        if (Math.abs(pi - 0.5) >= 2.0 / Math.sqrt(n)) {
            return new Result("Runs", "", 0.0, "frequency prerequisite failed");
        }
        long v = 1;
        for (int k = 1; k < n; k++) {
            if (eps[k] != eps[k - 1]) {
                v++;
            }
        }
        double num = Math.abs(v - 2.0 * n * pi * (1 - pi));
        double den = 2.0 * Math.sqrt(2.0 * n) * pi * (1 - pi);
        return ok("Runs", "", SpecialFunctions.erfc(num / den));
    }

    // 2.4 Test for the Longest Run of Ones in a Block
    public static Result longestRunOfOnes(byte[] eps) {
        int n = eps.length;
        int m;
        int[] bounds;
        double[] pi;
        if (n < 128) {
            return na("LongestRun", "", "n < 128");
        } else if (n < 6272) {
            m = 8;
            bounds = new int[] {1, 2, 3, 4};
            pi = new double[] {0.21484375, 0.3671875, 0.23046875, 0.1875};
        } else if (n < 750000) {
            m = 128;
            bounds = new int[] {4, 5, 6, 7, 8, 9};
            pi = new double[] {0.1174035788, 0.242955959, 0.249363483, 0.17517706, 0.102701071, 0.112398847};
        } else {
            m = 10000;
            bounds = new int[] {10, 11, 12, 13, 14, 15, 16};
            pi = new double[] {0.0882, 0.2092, 0.2483, 0.1933, 0.1208, 0.0675, 0.0727};
        }
        int k = pi.length - 1;
        int blocks = n / m;
        long[] nu = new long[k + 1];
        for (int i = 0; i < blocks; i++) {
            int longest = 0;
            int run = 0;
            for (int j = 0; j < m; j++) {
                if (eps[i * m + j] == 1) {
                    run++;
                    if (run > longest) {
                        longest = run;
                    }
                } else {
                    run = 0;
                }
            }
            int cls = Math.max(bounds[0], Math.min(bounds[k], longest)) - bounds[0];
            nu[cls]++;
        }
        double chi2 = 0;
        for (int i = 0; i <= k; i++) {
            double e = blocks * pi[i];
            chi2 += (nu[i] - e) * (nu[i] - e) / e;
        }
        return ok("LongestRun", "", SpecialFunctions.igamc(k / 2.0, chi2 / 2.0));
    }

    // 2.5 Binary Matrix Rank Test (32 x 32)
    public static Result rank(byte[] eps) {
        int n = eps.length;
        int matrices = n / (32 * 32);
        if (matrices < 38) {
            return na("Rank", "", "n < 38 * 32 * 32");
        }
        long f32 = 0;
        long f31 = 0;
        int[] rows = new int[32];
        for (int k = 0; k < matrices; k++) {
            int base = k * 1024;
            for (int r = 0; r < 32; r++) {
                int v = 0;
                for (int c = 0; c < 32; c++) {
                    v = (v << 1) | eps[base + r * 32 + c];
                }
                rows[r] = v;
            }
            int rk = rank32(rows);
            if (rk == 32) {
                f32++;
            } else if (rk == 31) {
                f31++;
            }
        }
        long f30 = matrices - f32 - f31;
        // Exact probabilities of rank 32 / 31 / <= 30 (SP 800-22 3.5), not the 4-digit rounding.
        double p32 = 0.2887880951;
        double p31 = 0.5775761902;
        double p30 = 1.0 - p32 - p31;
        double chi2 = sq(f32 - matrices * p32) / (matrices * p32)
                + sq(f31 - matrices * p31) / (matrices * p31)
                + sq(f30 - matrices * p30) / (matrices * p30);
        return ok("Rank", "", Math.exp(-chi2 / 2.0));
    }

    private static int rank32(int[] rows) {
        int rank = 0;
        for (int col = 31; col >= 0 && rank < 32; col--) {
            int bit = 1 << col;
            int pivot = -1;
            for (int r = rank; r < 32; r++) {
                if ((rows[r] & bit) != 0) {
                    pivot = r;
                    break;
                }
            }
            if (pivot < 0) {
                continue;
            }
            int t = rows[pivot];
            rows[pivot] = rows[rank];
            rows[rank] = t;
            for (int r = rank + 1; r < 32; r++) {
                if ((rows[r] & bit) != 0) {
                    rows[r] ^= t;
                }
            }
            rank++;
        }
        return rank;
    }

    // 2.6 Discrete Fourier Transform (Spectral) Test
    public static Result discreteFourierTransform(byte[] eps) {
        int n = eps.length;
        if (n < 1000) {
            return na("FFT", "", "n < 1000");
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = 2 * eps[i] - 1;
        }
        double[] mag = Fft.halfSpectrumMagnitude(x);
        double threshold = Math.sqrt(Math.log(1 / 0.05) * n);
        double n0 = 0.95 * n / 2.0;
        long n1 = 0;
        for (double v : mag) {
            if (v < threshold) {
                n1++;
            }
        }
        double d = (n1 - n0) / Math.sqrt(n * 0.95 * 0.05 / 4.0);
        return ok("FFT", "", SpecialFunctions.erfc(Math.abs(d) / Math.sqrt(2.0)));
    }

    /** All aperiodic templates of length m (148 of them for m = 9), as m-bit integers, MSB first. */
    public static int[] aperiodicTemplates(int m) {
        List<Integer> list = new ArrayList<>();
        for (int b = 0; b < (1 << m); b++) {
            boolean aperiodic = true;
            for (int shift = 1; shift < m && aperiodic; shift++) {
                int len = m - shift;
                int prefix = b >>> shift;
                int suffix = b & ((1 << len) - 1);
                if (prefix == suffix) {
                    aperiodic = false;
                }
            }
            if (aperiodic) {
                list.add(b);
            }
        }
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    // 2.7 Non-overlapping Template Matching Test (N = 8 blocks, every aperiodic template)
    public static List<Result> nonOverlappingTemplate(byte[] eps, int m) {
        final int blocks = 8;
        int n = eps.length;
        int blockLen = n / blocks;
        int[] templates = aperiodicTemplates(m);
        List<Result> out = new ArrayList<>(templates.length);
        double mu = (blockLen - m + 1) / Math.pow(2, m);
        double sigma2 = blockLen * (1.0 / Math.pow(2, m) - (2.0 * m - 1.0) / Math.pow(2, 2.0 * m));
        if (blockLen < m || mu <= 0 || sigma2 <= 0) {
            for (int t : templates) {
                out.add(na("NonOverlappingTemplate", bits(t, m), "sequence too short"));
            }
            return out;
        }
        // An aperiodic template cannot overlap itself, so the non-overlapping scan of 2.7.2
        // finds exactly the windows equal to the template. One histogram per block therefore
        // yields W_j for every template at once.
        int mask = (1 << m) - 1;
        int[][] hist = new int[blocks][1 << m];
        for (int j = 0; j < blocks; j++) {
            int base = j * blockLen;
            int v = 0;
            for (int i = 0; i < blockLen; i++) {
                v = ((v << 1) | eps[base + i]) & mask;
                if (i >= m - 1) {
                    hist[j][v]++;
                }
            }
        }
        for (int t : templates) {
            double chi2 = 0;
            for (int j = 0; j < blocks; j++) {
                chi2 += sq(hist[j][t] - mu) / sigma2;
            }
            out.add(ok("NonOverlappingTemplate", bits(t, m), SpecialFunctions.igamc(blocks / 2.0, chi2 / 2.0)));
        }
        return out;
    }

    // 2.8 Overlapping Template Matching Test (template = m ones, M = 1032, K = 5)
    public static Result overlappingTemplate(byte[] eps, int m) {
        return overlappingTemplate(eps, m, OVERLAPPING_PI);
    }

    /** Corrected class probabilities for m = 9, M = 1032 (SP 800-22 Rev. 1a section 3.8). */
    static final double[] OVERLAPPING_PI = {0.364091, 0.185659, 0.139381, 0.100571, 0.0704323, 0.139865};
    /** Older approximation; Appendix B of the publication was produced with these. */
    static final double[] OVERLAPPING_PI_LEGACY = legacyOverlappingPi();

    private static double[] legacyOverlappingPi() {
        double eta = 1.0; // lambda / 2 with lambda = (M - m + 1) / 2^m = 2
        double[] pi = new double[6];
        double sum = 0;
        for (int u = 0; u < 5; u++) {
            double p;
            if (u == 0) {
                p = Math.exp(-eta);
            } else {
                p = 0;
                for (int l = 1; l <= u; l++) {
                    p += Math.exp(-eta - u * Math.log(2) + l * Math.log(eta) - SpecialFunctions.lgamma(l + 1)
                            + SpecialFunctions.lgamma(u) - SpecialFunctions.lgamma(l) - SpecialFunctions.lgamma(u - l + 1));
                }
            }
            pi[u] = p;
            sum += p;
        }
        pi[5] = 1 - sum;
        return pi;
    }

    static Result overlappingTemplate(byte[] eps, int m, double[] pi) {
        final int blockLen = 1032;
        final int k = 5;
        int n = eps.length;
        int blocks = n / blockLen;
        if (m != 9) {
            return na("OverlappingTemplate", "", "only m = 9 is supported");
        }
        if (blocks < 100) {
            return na("OverlappingTemplate", "", "n too small (needs about 10^6 bits)");
        }
        long[] nu = new long[k + 1];
        for (int i = 0; i < blocks; i++) {
            int base = i * blockLen;
            int count = 0;
            int run = 0;
            for (int j = 0; j < blockLen; j++) {
                if (eps[base + j] == 1) {
                    run++;
                    if (run >= m) {
                        count++;
                    }
                } else {
                    run = 0;
                }
            }
            nu[Math.min(count, k)]++;
        }
        double chi2 = 0;
        for (int i = 0; i <= k; i++) {
            double e = blocks * pi[i];
            chi2 += sq(nu[i] - e) / e;
        }
        return ok("OverlappingTemplate", "", SpecialFunctions.igamc(k / 2.0, chi2 / 2.0));
    }

    private static final double[] UNIVERSAL_EXPECTED = {
        0, 0.73264948, 1.5374383, 2.40160681, 3.31122472, 4.25342659, 5.2177052, 6.1962507, 7.1836656,
        8.1764248, 9.1723243, 10.170032, 11.168765, 12.168070, 13.167693, 14.167488, 15.167379
    };
    private static final double[] UNIVERSAL_VARIANCE = {
        0, 0.690, 1.338, 1.901, 2.358, 2.705, 2.954, 3.125, 3.238, 3.311, 3.356, 3.384, 3.401, 3.410,
        3.416, 3.419, 3.421
    };
    private static final long[] UNIVERSAL_MIN_N = {
        387840L, 904960L, 2068480L, 4654080L, 10342400L, 22753280L, 49643520L, 107560960L,
        231669760L, 496435200L, 1059061760L
    };

    // 2.9 Maurer's "Universal Statistical" Test
    public static Result universal(byte[] eps) {
        int n = eps.length;
        if (n < UNIVERSAL_MIN_N[0]) {
            return na("Universal", "", "n < 387,840");
        }
        int l = 6;
        for (int i = 0; i < UNIVERSAL_MIN_N.length; i++) {
            if (n >= UNIVERSAL_MIN_N[i]) {
                l = 6 + i;
            }
        }
        int q = 10 * (1 << l);
        int k = n / l - q;
        int[] last = new int[1 << l];
        for (int i = 1; i <= q; i++) {
            last[block(eps, (i - 1) * l, l)] = i;
        }
        double sum = 0;
        for (int i = q + 1; i <= q + k; i++) {
            int v = block(eps, (i - 1) * l, l);
            sum += Math.log(i - last[v]) / Math.log(2);
            last[v] = i;
        }
        double fn = sum / k;
        double c = 0.7 - 0.8 / l + (4 + 32.0 / l) * Math.pow(k, -3.0 / l) / 15.0;
        double sigma = c * Math.sqrt(UNIVERSAL_VARIANCE[l] / k);
        double arg = Math.abs(fn - UNIVERSAL_EXPECTED[l]) / (Math.sqrt(2.0) * sigma);
        return ok("Universal", "", SpecialFunctions.erfc(arg));
    }

    private static int block(byte[] eps, int offset, int len) {
        int v = 0;
        for (int j = 0; j < len; j++) {
            v = (v << 1) | eps[offset + j];
        }
        return v;
    }

    // 2.10 Linear Complexity Test
    public static Result linearComplexity(byte[] eps, int m) {
        return linearComplexity(eps, m, LINEAR_COMPLEXITY_PI);
    }

    /** Class probabilities of SP 800-22 section 2.10.4 (pi_0 = 1/96). */
    static final double[] LINEAR_COMPLEXITY_PI = {0.010417, 0.03125, 0.125, 0.5, 0.25, 0.0625, 0.020833};
    /** As hard-coded in the NIST reference program (pi_0 mistyped as 0.01047); used for Appendix B. */
    static final double[] LINEAR_COMPLEXITY_PI_STS = {0.01047, 0.03125, 0.125, 0.5, 0.25, 0.0625, 0.020833};

    static Result linearComplexity(byte[] eps, int m, double[] pi) {
        int n = eps.length;
        int blocks = n / m;
        if (blocks < 200) {
            return na("LinearComplexity", "", "fewer than 200 blocks (needs about 10^6 bits)");
        }
        double signMean = ((m + 1) % 2 == 0) ? 1.0 : -1.0;
        double mean = m / 2.0 + (9.0 + signMean) / 36.0 - (m / 3.0 + 2.0 / 9.0) / Math.pow(2, m);
        double signT = (m % 2 == 0) ? 1.0 : -1.0;
        long[] nu = new long[7];
        byte[] c = new byte[m];
        byte[] b = new byte[m];
        byte[] t = new byte[m];
        for (int i = 0; i < blocks; i++) {
            int lc = berlekampMassey(eps, i * m, m, c, b, t);
            double tv = signT * (lc - mean) + 2.0 / 9.0;
            int cls;
            if (tv <= -2.5) {
                cls = 0;
            } else if (tv <= -1.5) {
                cls = 1;
            } else if (tv <= -0.5) {
                cls = 2;
            } else if (tv <= 0.5) {
                cls = 3;
            } else if (tv <= 1.5) {
                cls = 4;
            } else if (tv <= 2.5) {
                cls = 5;
            } else {
                cls = 6;
            }
            nu[cls]++;
        }
        double chi2 = 0;
        for (int i = 0; i < 7; i++) {
            double e = blocks * pi[i];
            chi2 += sq(nu[i] - e) / e;
        }
        return ok("LinearComplexity", "", SpecialFunctions.igamc(3.0, chi2 / 2.0));
    }

    /** Linear complexity of s[off .. off+len-1] over GF(2). c, b, t are scratch arrays of size len. */
    static int berlekampMassey(byte[] s, int off, int len, byte[] c, byte[] b, byte[] t) {
        java.util.Arrays.fill(c, (byte) 0);
        java.util.Arrays.fill(b, (byte) 0);
        c[0] = 1;
        b[0] = 1;
        int l = 0;
        int m = -1;
        for (int n = 0; n < len; n++) {
            int d = s[off + n];
            for (int i = 1; i <= l; i++) {
                d ^= c[i] & s[off + n - i];
            }
            if (d == 1) {
                System.arraycopy(c, 0, t, 0, len);
                int shift = n - m;
                for (int j = 0; j + shift < len; j++) {
                    c[j + shift] ^= b[j];
                }
                if (l <= n / 2) {
                    l = n + 1 - l;
                    m = n;
                    System.arraycopy(t, 0, b, 0, len);
                }
            }
        }
        return l;
    }

    // 2.11 Serial Test
    public static List<Result> serial(byte[] eps, int m) {
        int n = eps.length;
        List<Result> out = new ArrayList<>(2);
        if (m < 3 || m >= log2(n) - 2) {
            out.add(na("Serial", "P1", "requires m < log2(n) - 2"));
            out.add(na("Serial", "P2", "requires m < log2(n) - 2"));
            return out;
        }
        double psiM = psi2(eps, m);
        double psiM1 = psi2(eps, m - 1);
        double psiM2 = psi2(eps, m - 2);
        double del1 = psiM - psiM1;
        double del2 = psiM - 2.0 * psiM1 + psiM2;
        out.add(ok("Serial", "P1", SpecialFunctions.igamc(Math.pow(2, m - 2), del1 / 2.0)));
        out.add(ok("Serial", "P2", SpecialFunctions.igamc(Math.pow(2, m - 3), del2 / 2.0)));
        return out;
    }

    private static double psi2(byte[] eps, int m) {
        if (m <= 0) {
            return 0.0;
        }
        int n = eps.length;
        long[] counts = patternCounts(eps, m);
        double sum = 0;
        for (long c : counts) {
            sum += (double) c * c;
        }
        return sum * Math.pow(2, m) / n - n;
    }

    /** Counts of every overlapping m-bit pattern, with the sequence wrapped around. */
    private static long[] patternCounts(byte[] eps, int m) {
        int n = eps.length;
        long[] counts = new long[1 << m];
        int mask = (1 << m) - 1;
        int v = 0;
        for (int i = 0; i < m - 1; i++) {
            v = (v << 1) | eps[i % n];
        }
        for (int i = m - 1; i < n + m - 1; i++) {
            v = ((v << 1) | eps[i % n]) & mask;
            counts[v]++;
        }
        return counts;
    }

    // 2.12 Approximate Entropy Test
    public static Result approximateEntropy(byte[] eps, int m) {
        int n = eps.length;
        if (m >= log2(n) - 5) {
            return na("ApproximateEntropy", "", "requires m < log2(n) - 5");
        }
        double apEn = phiM(eps, m) - phiM(eps, m + 1);
        double chi2 = 2.0 * n * (Math.log(2) - apEn);
        return ok("ApproximateEntropy", "", SpecialFunctions.igamc(Math.pow(2, m - 1), chi2 / 2.0));
    }

    private static double phiM(byte[] eps, int m) {
        int n = eps.length;
        long[] counts = patternCounts(eps, m);
        double sum = 0;
        for (long c : counts) {
            if (c > 0) {
                double p = (double) c / n;
                sum += p * Math.log(p);
            }
        }
        return sum;
    }

    // 2.13 Cumulative Sums (Cusum) Test
    public static List<Result> cumulativeSums(byte[] eps) {
        int n = eps.length;
        int s = 0;
        int sup = 0;
        int inf = 0;
        for (byte b : eps) {
            s += 2 * b - 1;
            if (s > sup) {
                sup = s;
            }
            if (s < inf) {
                inf = s;
            }
        }
        int zForward = Math.max(sup, -inf);
        int zReverse = Math.max(sup - s, s - inf);
        List<Result> out = new ArrayList<>(2);
        out.add(ok("CumulativeSums", "forward", cusumP(zForward, n)));
        out.add(ok("CumulativeSums", "reverse", cusumP(zReverse, n)));
        return out;
    }

    private static double cusumP(int z, int n) {
        if (z == 0) {
            return 0.0;
        }
        double sqrtN = Math.sqrt(n);
        double sum1 = 0;
        for (int k = (-n / z + 1) / 4; k <= (n / z - 1) / 4; k++) {
            sum1 += SpecialFunctions.phi((4 * k + 1) * z / sqrtN) - SpecialFunctions.phi((4 * k - 1) * z / sqrtN);
        }
        double sum2 = 0;
        for (int k = (-n / z - 3) / 4; k <= (n / z - 1) / 4; k++) {
            sum2 += SpecialFunctions.phi((4 * k + 3) * z / sqrtN) - SpecialFunctions.phi((4 * k + 1) * z / sqrtN);
        }
        return 1.0 - sum1 + sum2;
    }

    private static final int[] EXCURSION_STATES = {-4, -3, -2, -1, 1, 2, 3, 4};

    // 2.14 Random Excursions Test
    public static List<Result> randomExcursions(byte[] eps) {
        int n = eps.length;
        long[][] nu = new long[6][8];
        int[] visits = new int[8];
        int cycles = 0;
        int s = 0;
        for (int i = 0; i < n; i++) {
            s += 2 * eps[i] - 1;
            if (s == 0) {
                closeCycle(nu, visits);
                cycles++;
            } else if (s >= -4 && s <= 4) {
                visits[s < 0 ? s + 4 : s + 3]++;
            }
        }
        if (s != 0) {
            closeCycle(nu, visits);
            cycles++;
        }
        List<Result> out = new ArrayList<>(8);
        for (int idx = 0; idx < 8; idx++) {
            int x = EXCURSION_STATES[idx];
            String variant = "x=" + x;
            if (cycles < 500) {
                out.add(na("RandomExcursions", variant, "J = " + cycles + " < 500 cycles"));
                continue;
            }
            double ax = Math.abs(x);
            double chi2 = 0;
            for (int k = 0; k <= 5; k++) {
                double pi;
                if (k == 0) {
                    pi = 1.0 - 1.0 / (2.0 * ax);
                } else if (k < 5) {
                    pi = 1.0 / (4.0 * ax * ax) * Math.pow(1.0 - 1.0 / (2.0 * ax), k - 1);
                } else {
                    pi = 1.0 / (2.0 * ax) * Math.pow(1.0 - 1.0 / (2.0 * ax), 4);
                }
                double e = cycles * pi;
                chi2 += sq(nu[k][idx] - e) / e;
            }
            out.add(ok("RandomExcursions", variant, SpecialFunctions.igamc(2.5, chi2 / 2.0)));
        }
        return out;
    }

    private static void closeCycle(long[][] nu, int[] visits) {
        for (int i = 0; i < 8; i++) {
            nu[Math.min(visits[i], 5)][i]++;
            visits[i] = 0;
        }
    }

    // 2.15 Random Excursions Variant Test
    public static List<Result> randomExcursionsVariant(byte[] eps) {
        int n = eps.length;
        long[] xi = new long[19];
        int cycles = 0;
        int s = 0;
        for (int i = 0; i < n; i++) {
            s += 2 * eps[i] - 1;
            if (s == 0) {
                cycles++;
            } else if (s >= -9 && s <= 9) {
                xi[s + 9]++;
            }
        }
        if (s != 0) {
            cycles++;
        }
        List<Result> out = new ArrayList<>(18);
        for (int x = -9; x <= 9; x++) {
            if (x == 0) {
                continue;
            }
            String variant = "x=" + x;
            if (cycles < 500) {
                out.add(na("RandomExcursionsVariant", variant, "J = " + cycles + " < 500 cycles"));
                continue;
            }
            double arg = Math.abs(xi[x + 9] - cycles) / Math.sqrt(2.0 * cycles * (4.0 * Math.abs(x) - 2.0));
            out.add(ok("RandomExcursionsVariant", variant, SpecialFunctions.erfc(arg)));
        }
        return out;
    }

    private static double sq(double v) {
        return v * v;
    }

    private static double log2(double v) {
        return Math.log(v) / Math.log(2);
    }

    private static String bits(int value, int width) {
        StringBuilder sb = new StringBuilder(width);
        for (int i = width - 1; i >= 0; i--) {
            sb.append((value >>> i) & 1);
        }
        return sb.toString();
    }
}
