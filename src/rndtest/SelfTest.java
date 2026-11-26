package rndtest;

import java.io.PrintStream;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;

/**
 * Checks this implementation against the worked examples of SP 800-22 Rev. 1a:
 * the small examples of sections 2.x and the results for the first 1,000,000 binary digits
 * of e listed in Appendix B.
 */
public final class SelfTest {
    private SelfTest() {}

    private static int failures;

    public static boolean run(PrintStream out) {
        failures = 0;
        out.println("== Section 2 worked examples ==");
        check(out, "2.1.4 Frequency", Nist80022.frequency(bits("1011010101")).pValue(), 0.527089);
        check(out, "2.2.4 BlockFrequency (M=3)", Nist80022.blockFrequency(bits("0110011010"), 3).pValue(), 0.801252);
        check(out, "2.3.4 Runs", Nist80022.runs(bits("1001101011")).pValue(), 0.147232);
        check(out, "2.13.4 CumulativeSums forward",
                Nist80022.cumulativeSums(bits("1011010111")).get(0).pValue(), 0.4116588);
        int templates = Nist80022.aperiodicTemplates(9).length;
        out.printf(Locale.ROOT, "  %-44s %10d  expected %10d  %s%n", "2.7 aperiodic templates (m=9)",
                templates, 148, templates == 148 ? "ok" : "MISMATCH");
        if (templates != 148) {
            failures++;
        }

        out.println();
        out.println("== Appendix B: first 1,000,000 binary digits of e ==");
        byte[] e = binaryExpansionOfE(1_000_000);
        List<Nist80022.Result> r = Nist80022.runAll(e);
        check(out, "Frequency", find(r, "Frequency"), 0.953749);
        check(out, "BlockFrequency (M=128)", find(r, "BlockFrequency"), 0.211072);
        check(out, "CumulativeSums forward", find(r, "CumulativeSums [forward]"), 0.669887);
        check(out, "CumulativeSums reverse", find(r, "CumulativeSums [reverse]"), 0.724266);
        check(out, "Runs", find(r, "Runs"), 0.561917);
        check(out, "LongestRun", find(r, "LongestRun"), 0.718945);
        check(out, "Rank", find(r, "Rank"), 0.306156);
        check(out, "FFT", find(r, "FFT"), 0.847187);
        check(out, "NonOverlappingTemplate (B=000000001)", find(r, "NonOverlappingTemplate [000000001]"), 0.078790);
        check(out, "OverlappingTemplate (m=9, legacy pi)",
                Nist80022.overlappingTemplate(e, 9, Nist80022.OVERLAPPING_PI_LEGACY).pValue(), 0.110434);
        check(out, "Universal", find(r, "Universal"), 0.282568);
        check(out, "ApproximateEntropy (m=10)", find(r, "ApproximateEntropy"), 0.700073);
        check(out, "RandomExcursions (x=+1)", find(r, "RandomExcursions [x=1]"), 0.786868);
        check(out, "RandomExcursionsVariant (x=-1)", find(r, "RandomExcursionsVariant [x=-1]"), 0.826009);
        check(out, "LinearComplexity (M=500, sts pi)",
                Nist80022.linearComplexity(e, 500, Nist80022.LINEAR_COMPLEXITY_PI_STS).pValue(), 0.826335);
        check(out, "Serial (m=16) P1", find(r, "Serial [P1]"), 0.766182);

        out.println();
        out.println("  Appendix B was produced with an older overlapping-template table and with the reference");
        out.println("  program's mistyped linear-complexity pi_0; those two rows are reproduced with the same");
        out.println("  constants. The tool itself uses the corrected values:");
        out.printf(Locale.ROOT, "  %-44s %10.6f%n", "OverlappingTemplate (Rev. 1a pi)", find(r, "OverlappingTemplate"));
        out.printf(Locale.ROOT, "  %-44s %10.6f%n", "LinearComplexity (pi_0 = 1/96)", find(r, "LinearComplexity"));
        out.println();
        out.println("== Seed searches ==");
        seedSearch(out);
        out.println();
        out.println(failures == 0 ? "SELF-TEST PASSED" : "SELF-TEST: " + failures + " MISMATCH(ES)");
        return failures == 0;
    }

    /** SeedSearch's model of SHA1PRNG must give what SecureRandom gives; its decimal counter must be exact. */
    private static void seedSearch(PrintStream out) {
        try {
            int bad = 0;
            long[] seeds = {1, 255, 12345, 1_700_000_000_000L, (1L << 40) + 7, Long.MAX_VALUE};
            for (long seed : seeds) {
                java.security.SecureRandom s = java.security.SecureRandom.getInstance("SHA1PRNG");
                s.setSeed(seed);
                byte[] b = new byte[8];
                s.nextBytes(b);
                if (new BigInteger(1, b).longValue() != SeedSearch.sha1prngFirst(seed)) {
                    bad++;
                }
            }
            out.printf(Locale.ROOT, "  %-44s %10d  expected %10d  %s%n", "SHA1PRNG first output vs SecureRandom",
                    seeds.length - bad, seeds.length, bad == 0 ? "ok" : "MISMATCH");
            String[] texts = {"1700000000000", "20261126083015123", "\u0001\u0002\u0003\u0004\u0005\u0006\u0007\u0008"};
            int badBytes = 0;
            for (String t : texts) {
                byte[] seed = t.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
                java.security.SecureRandom s = java.security.SecureRandom.getInstance("SHA1PRNG");
                s.setSeed(seed);
                byte[] b = new byte[20];
                s.nextBytes(b);
                if (!java.util.Arrays.equals(b, ClockSeedSearch.sha1prngFirst(seed))) {
                    badBytes++;
                }
            }
            out.printf(Locale.ROOT, "  %-44s %10d  expected %10d  %s%n", "SHA1PRNG setSeed(byte[]) vs SecureRandom",
                    texts.length - badBytes, texts.length, badBytes == 0 ? "ok" : "MISMATCH");
            bad += badBytes;
            long[] nums = {0, 9, 10, 99, 4_150_381, 1_780_570_662L, 4_294_967_295L};
            int badMd5 = 0;
            for (long n : nums) {
                if (!java.util.Arrays.equals(SeedSearch.md5Decimal(n), SeedSearch.md5DecimalFast(n))) {
                    badMd5++;
                }
            }
            out.printf(Locale.ROOT, "  %-44s %10d  expected %10d  %s%n", "MD5 written out vs MessageDigest",
                    nums.length - badMd5, nums.length, badMd5 == 0 ? "ok" : "MISMATCH");
            bad += badMd5;
            boolean counter = SeedSearch.decimalCounterOk();
            out.printf(Locale.ROOT, "  %-44s %10s  expected %10s  %s%n", "MD5 search decimal counter (300,000 numbers)",
                    counter ? "same" : "differs", "same", counter ? "ok" : "MISMATCH");
            if (!counter) {
                bad++;
            }
            failures += bad;
        } catch (java.security.NoSuchAlgorithmException e) {
            out.println("  SHA1PRNG or MD5 not available: " + e.getMessage());
            failures++;
        }
    }

    private static double find(List<Nist80022.Result> results, String key) {
        for (Nist80022.Result r : results) {
            if (r.key().equals(key)) {
                return r.pValue();
            }
        }
        return Double.NaN;
    }

    private static void check(PrintStream out, String name, double actual, double expected) {
        boolean ok = Math.abs(actual - expected) < 2e-6;
        if (!ok) {
            failures++;
        }
        out.printf(Locale.ROOT, "  %-44s %10.6f  expected %10.6f  %s%n", name, actual, expected, ok ? "ok" : "MISMATCH");
    }

    static byte[] bits(String s) {
        byte[] b = new byte[s.length()];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) (s.charAt(i) - '0');
        }
        return b;
    }

    /** First n binary digits of e = 10.1011011111100001..., integer part included. */
    static byte[] binaryExpansionOfE(int n) {
        int terms = 2;
        double log2Factorial = 1;
        while (log2Factorial < n + 64) {
            terms++;
            log2Factorial += Math.log(terms) / Math.log(2);
        }
        BigInteger[] pq = split(0, terms);
        BigInteger scaled = pq[0].add(pq[1]).shiftLeft(n - 2).divide(pq[1]);
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) (scaled.testBit(n - 1 - i) ? 1 : 0);
        }
        return out;
    }

    /** Binary splitting: P/Q = sum over k in (a, b] of 1 / ((a+1)(a+2)...k). */
    private static BigInteger[] split(int a, int b) {
        if (b - a == 1) {
            return new BigInteger[] {BigInteger.ONE, BigInteger.valueOf(b)};
        }
        int m = (a + b) >>> 1;
        BigInteger[] left = split(a, m);
        BigInteger[] right = split(m, b);
        return new BigInteger[] {left[0].multiply(right[1]).add(right[0]), left[1].multiply(right[1])};
    }
}
