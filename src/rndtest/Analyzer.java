package rndtest;

import java.io.PrintStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Structural analysis of the values returned by genRandom().
 *
 * The generator is called many times; a bit of the returned number that changes can only come from
 * the random source, a bit that never changes is a fixed part of the format. The analyzer locates the
 * random bits and checks that they are unbiased, mutually independent, have complete byte ranges and
 * never collide.
 */
public final class Analyzer {
    private Analyzer() {}

    /** Longest value analysed, in bits. */
    static final int MAX_BITS = 1024;
    static final double BIAS_Z = 4.5;
    static final double PAIR_Z = 5.5;
    static final double BYTE_P = 1e-5;
    static final int RANK_SAMPLES = 20000;
    /**
     * TLS BR 7.1.2 (and S/MIME BR 7.1): serialNumber MUST be greater than zero and less than 2^159. False
     * (--no-range-check) for random values that are not serial numbers.
     */
    static boolean serialRange = true;
    static final int SERIAL_MAX_BITS = 159;

    public static final class Report {
        int requested;
        int samples;
        int exceptions;
        String firstException;
        int formatErrors;
        String formatExample;
        int negatives;
        String negativeExample;
        /** Values equal to zero, and values of 2^159 or more (serial number range of the BR). */
        int zeros;
        int tooLarge;
        String tooLargeExample;
        int minLength = Integer.MAX_VALUE;
        int maxLength;
        int maxBitLength;
        BigInteger varyingMask = BigInteger.ZERO;
        BigInteger constantOnes = BigInteger.ZERO;
        List<String> biased = new ArrayList<>();
        int correlatedPairs;
        String worstPair = "";
        int affineDimension;
        List<String> byteFailures = new ArrayList<>();
        long collisions;

        int effectiveBits;
        boolean structuralPass;
        boolean shortfall;
        List<String> failures = new ArrayList<>();
        /** The bits that are claimed to be random: what SP 800-22 is run on. */
        BigInteger claimedField = BigInteger.ZERO;

        int varyingBits() {
            return varyingMask.bitCount();
        }
    }

    /** Calls the generator n times, analyses the values and prints part 1 of the report. */
    public static Report analyze(RndGenerator gen, OutputFormat format, int n, int requiredBits, PrintStream out) {
        Report r = collect(gen, format, n);
        finish(r, requiredBits);
        print(r, out);
        return r;
    }

    static Report collect(RndGenerator gen, OutputFormat format, int n) {
        Report r = new Report();
        r.requested = n;
        int words = (n + 63) / 64;
        long[][] col = new long[MAX_BITS][words];
        Set<String> seen = new HashSet<>(n * 2);
        BigInteger[] basis = new BigInteger[MAX_BITS];
        BigInteger first = null;
        BigInteger andAll = null;
        int k = 0;

        for (int i = 0; i < n; i++) {
            String s;
            try {
                s = gen.genRandom();
            } catch (Exception e) {
                r.exceptions++;
                if (r.firstException == null) {
                    r.firstException = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                if (k == 0 && r.exceptions >= 50) {
                    break;
                }
                continue;
            }
            BigInteger v;
            try {
                v = format.parse(s);
            } catch (RuntimeException e) {
                r.formatErrors++;
                if (r.formatExample == null) {
                    r.formatExample = String.valueOf(s);
                }
                continue;
            }
            if (v.signum() < 0) {
                r.negatives++;
                if (r.negativeExample == null) {
                    r.negativeExample = s;
                }
                continue;
            }
            if (v.bitLength() > MAX_BITS) {
                r.formatErrors++;
                if (r.formatExample == null) {
                    r.formatExample = s.length() > 60 ? s.substring(0, 60) + "..." : s;
                }
                continue;
            }
            if (serialRange && v.signum() == 0) {
                r.zeros++;
            }
            if (serialRange && v.bitLength() > SERIAL_MAX_BITS) {
                r.tooLarge++;
                if (r.tooLargeExample == null) {
                    r.tooLargeExample = s.length() > 60 ? s.substring(0, 60) + "..." : s;
                }
            }
            r.minLength = Math.min(r.minLength, s.length());
            r.maxLength = Math.max(r.maxLength, s.length());
            r.maxBitLength = Math.max(r.maxBitLength, v.bitLength());
            if (!seen.add(s)) {
                r.collisions++;
            }
            byte[] be = v.toByteArray();
            for (int j = 0; j < be.length; j++) {
                int b = be[be.length - 1 - j] & 0xff;
                while (b != 0) {
                    int low = Integer.numberOfTrailingZeros(b);
                    b &= b - 1;
                    int pos = 8 * j + low;
                    if (pos < MAX_BITS) {
                        col[pos][k >> 6] |= 1L << (k & 63);
                    }
                }
            }
            if (first == null) {
                first = v;
                andAll = v;
            } else {
                andAll = andAll.and(v);
                if (k < RANK_SAMPLES) {
                    BigInteger x = v.xor(first);
                    while (x.signum() != 0) {
                        int h = x.bitLength() - 1;
                        if (basis[h] == null) {
                            basis[h] = x;
                            r.affineDimension++;
                            break;
                        }
                        x = x.xor(basis[h]);
                    }
                }
            }
            k++;
        }
        r.samples = k;
        if (k == 0) {
            return r;
        }
        r.constantOnes = andAll;

        List<Integer> varying = new ArrayList<>();
        for (int p = 0; p < MAX_BITS; p++) {
            int c = 0;
            for (long w : col[p]) {
                c += Long.bitCount(w);
            }
            if (c > 0 && c < k) {
                varying.add(p);
                r.varyingMask = r.varyingMask.setBit(p);
                double z = (2.0 * c - k) / Math.sqrt(k);
                if (Math.abs(z) > BIAS_Z) {
                    r.biased.add(String.format(Locale.ROOT, "bit %d: P(1)=%.5f (z=%.1f)", p, (double) c / k, z));
                }
            }
        }

        double worst = 0;
        for (int i = 0; i < varying.size(); i++) {
            long[] a = col[varying.get(i)];
            for (int j = i + 1; j < varying.size(); j++) {
                long[] b = col[varying.get(j)];
                int diff = 0;
                for (int w = 0; w < words; w++) {
                    diff += Long.bitCount(a[w] ^ b[w]);
                }
                double z = (k - 2.0 * diff) / Math.sqrt(k);
                if (Math.abs(z) > PAIR_Z) {
                    r.correlatedPairs++;
                    if (Math.abs(z) > worst) {
                        worst = Math.abs(z);
                        r.worstPair = String.format(Locale.ROOT, I18n.t("bit %d equals bit %d in %.2f%% of the samples (z=%.1f)", "bit %d 與 bit %d 在 %.2f%% 的樣本中相同 (z=%.1f)"),
                                varying.get(j), varying.get(i), 100.0 * (k - diff) / k, z);
                    }
                }
            }
        }

        if (k >= 256 * 20) {
            for (int byteIdx = 0; byteIdx < MAX_BITS / 8; byteIdx++) {
                boolean all = true;
                for (int b = 0; b < 8; b++) {
                    all &= r.varyingMask.testBit(8 * byteIdx + b);
                }
                if (!all) {
                    continue;
                }
                int[] hist = new int[256];
                for (int i = 0; i < k; i++) {
                    int v = 0;
                    for (int b = 0; b < 8; b++) {
                        v |= (int) ((col[8 * byteIdx + b][i >> 6] >>> (i & 63)) & 1L) << b;
                    }
                    hist[v]++;
                }
                double expected = k / 256.0;
                double chi2 = 0;
                for (int h : hist) {
                    chi2 += (h - expected) * (h - expected) / expected;
                }
                double p = SpecialFunctions.igamc(255 / 2.0, chi2 / 2.0);
                if (p < BYTE_P) {
                    r.byteFailures.add(String.format(Locale.ROOT,
                            I18n.t("byte bit %d..%d is not uniform over 0..255 (chi2=%.0f, p=%.1e)", "bit %d..%d 這個 byte 在 0..255 上分布不均勻 (chi2=%.0f, p=%.1e)"),
                            8 * byteIdx + 7, 8 * byteIdx, chi2, p));
                }
            }
        }
        return r;
    }

    /** Derives the verdict of part 1 and the field that part 2 tests. */
    static void finish(Report r, int requiredBits) {
        if (r.samples == 0) {
            r.failures.add(I18n.t("no usable value: ", "無法取得可用的值：") + describeRejection(r));
            r.effectiveBits = 0;
        } else {
            r.effectiveBits = Math.min(r.varyingBits(), r.affineDimension);
            List<String> d = defects(r);
            if (!d.isEmpty()) {
                r.failures.add(String.join(I18n.t(", ", "、"), d));
            }
        }
        // A shortfall in the number of random bits is not judged here: part 2 runs SP 800-22 on the
        // claimed field of requiredBits bits, and that is what decides.
        r.shortfall = r.effectiveBits < requiredBits;
        r.claimedField = claimedField(r.varyingMask, requiredBits);
        r.structuralPass = r.failures.isEmpty();
    }

    /**
     * The field of at least requiredBits bits that is claimed to be random. It is the set of bits
     * observed to vary; when those are fewer than required it is extended with the neighbouring
     * bits: first gaps inside the field, then the bits above it.
     */
    static BigInteger claimedField(BigInteger randomMask, int requiredBits) {
        BigInteger field = randomMask;
        if (field.signum() == 0) {
            return BigInteger.ONE.shiftLeft(requiredBits).subtract(BigInteger.ONE);
        }
        int low = field.getLowestSetBit();
        for (int p = low; p < field.bitLength() && field.bitCount() < requiredBits; p++) {
            field = field.setBit(p);
        }
        for (int p = field.bitLength(); field.bitCount() < requiredBits; p++) {
            field = field.setBit(p);
        }
        return field;
    }

    private static void print(Report r, PrintStream out) {
        if (r.samples == 0) {
            out.println(I18n.t("    no usable value: ", "    無法取得可用的值：") + describeRejection(r));
            out.println();
            return;
        }
        int width = Math.max(8, (r.maxBitLength + 7) / 8 * 8);
        out.printf(Locale.ROOT, I18n.t("    samples %,d   string length %d..%d   max bit length %d%n", "    樣本數 %,d   字串長度 %d..%d   最大 bit 長度 %d%n"),
                r.samples, r.minLength, r.maxLength, r.maxBitLength);
        out.println("    " + layout(r, width));
        out.printf(Locale.ROOT, I18n.t("    varying bits %d   linearly independent %d   biased %d   correlated bit pairs %d", "    變動 bit 數 %d   線性獨立 %d   有偏差 %d   相關的 bit 對 %d")
                        + I18n.t("   non-uniform bytes %d   collisions %d%n", "   不均勻的 byte %d   碰撞 %d%n"),
                r.varyingBits(), r.affineDimension, r.biased.size(), r.correlatedPairs,
                r.byteFailures.size(), r.collisions);
        for (int i = 0; i < Math.min(4, r.biased.size()); i++) {
            out.println(I18n.t("      biased: ", "      有偏差：") + r.biased.get(i));
        }
        if (r.biased.size() > 4) {
            out.println(I18n.t("      ... and ", "      ... 另有 ") + (r.biased.size() - 4) + I18n.t(" more biased bits", " 個有偏差的 bit"));
        }
        if (r.correlatedPairs > 0) {
            out.println(I18n.t("      correlated: ", "      相關：") + r.worstPair);
        }
        for (String s : r.byteFailures) {
            out.println("      " + s);
        }
        if (r.exceptions > 0) {
            out.printf(Locale.ROOT, I18n.t("      %1$,d of %2$,d calls threw an exception: %3$s%n", "      %2$,d 次呼叫中有 %1$,d 次丟出例外：%3$s%n"), r.exceptions, r.requested, r.firstException);
        }
        if (r.formatErrors > 0) {
            out.printf(Locale.ROOT, I18n.t("      %,d returned values are malformed or longer than %d bits, e.g. \"%s\"%n", "      %,d 個回傳值格式不正確或超過 %d bits，例如 \"%s\"%n"),
                    r.formatErrors, MAX_BITS, r.formatExample);
        }
        if (r.negatives > 0) {
            out.printf(Locale.ROOT, I18n.t("      %,d returned values are negative, e.g. \"%s\" (a signed conversion loses the top bit)%n", "      %,d 個回傳值是負數，例如 \"%s\"（有號轉換會讓最高位失去亂度）%n"),
                    r.negatives, r.negativeExample);
        }
        if (r.zeros > 0) {
            out.printf(Locale.ROOT, I18n.t("      %,d returned values are 0; a serial number MUST be greater than zero (TLS BR 7.1.2)%n",
                    "      %,d 個回傳值是 0；序號必須大於 0（TLS BR 7.1.2）%n"), r.zeros);
        }
        if (r.tooLarge > 0) {
            out.printf(Locale.ROOT, I18n.t("      %,d returned values are 2^159 or more, e.g. \"%s\"; a serial number MUST be less than 2^159 (TLS BR 7.1.2)%n",
                    "      %,d 個回傳值大於等於 2^159，例如 \"%s\"；序號必須小於 2^159（TLS BR 7.1.2）%n"), r.tooLarge, r.tooLargeExample);
        }
        out.println();
    }

    /** One character per bit, MSB first: 0/1 = constant, R = random, b = varying but biased. */
    static String layout(Report r, int width) {
        Set<Integer> biasedBits = new HashSet<>();
        for (String s : r.biased) {
            biasedBits.add(Integer.parseInt(s.substring(4, s.indexOf(':'))));
        }
        StringBuilder sb = new StringBuilder();
        for (int p = width - 1; p >= 0; p--) {
            if (r.varyingMask.testBit(p)) {
                sb.append(biasedBits.contains(p) ? 'b' : 'R');
            } else {
                sb.append(r.constantOnes.testBit(p) ? '1' : '0');
            }
            if (p % 8 == 0 && p != 0) {
                sb.append(' ');
            }
            if (p % 64 == 0 && p != 0) {
                sb.append("\n    ");
            }
        }
        return sb.toString();
    }

    private static String describeRejection(Report r) {
        if (r.firstException != null) {
            return r.firstException;
        }
        if (r.negatives > 0) {
            return I18n.t("every returned value is negative, e.g. \"", "回傳值都是負數，例如 \"") + r.negativeExample + "\"";
        }
        return I18n.t("returned value is malformed, e.g. \"", "回傳值格式不正確，例如 \"") + r.formatExample + "\"";
    }

    private static List<String> defects(Report r) {
        List<String> d = new ArrayList<>();
        if (!r.biased.isEmpty()) {
            d.add(r.biased.size() + I18n.t(" biased bits", " 個 bit 有偏差"));
        }
        if (r.correlatedPairs > 0) {
            d.add(r.correlatedPairs + I18n.t(" correlated bit pairs", " 對 bit 相關"));
        }
        if (r.affineDimension < r.varyingBits()) {
            d.add(r.varyingBits() + I18n.t(" varying bits but only ", " 個變動 bit 中只有 ") + r.affineDimension + I18n.t(" linearly independent", " 個線性獨立"));
        }
        if (!r.byteFailures.isEmpty()) {
            d.add(r.byteFailures.size() + I18n.t(" non-uniform bytes", " 個 byte 分布不均勻"));
        }
        if (r.collisions > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%2$,d collisions in %1$,d samples", "%,d 個樣本中有 %,d 次碰撞"), r.samples, r.collisions));
        }
        if (r.exceptions > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%,d calls threw an exception", "%,d 次呼叫丟出例外"), r.exceptions));
        }
        if (r.formatErrors > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%,d malformed values", "%,d 個回傳值格式不正確"), r.formatErrors));
        }
        if (r.negatives > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%,d negative values", "%,d 個回傳值是負數"), r.negatives));
        }
        if (r.zeros > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%,d values equal to 0 (serial number not greater than zero)",
                    "%,d 個回傳值是 0（序號未大於 0）"), r.zeros));
        }
        if (r.tooLarge > 0) {
            d.add(String.format(Locale.ROOT, I18n.t("%,d values of 2^159 or more (serial number not less than 2^159)",
                    "%,d 個回傳值大於等於 2^159（序號未小於 2^159）"), r.tooLarge));
        }
        return d;
    }

    static String bitRanges(BigInteger mask) {
        List<String> parts = new ArrayList<>();
        int p = mask.bitLength() - 1;
        while (p >= 0) {
            if (!mask.testBit(p)) {
                p--;
                continue;
            }
            int hi = p;
            while (p >= 0 && mask.testBit(p)) {
                p--;
            }
            parts.add(hi == p + 1 ? String.valueOf(hi) : hi + ".." + (p + 1));
        }
        return String.join(",", parts);
    }
}
