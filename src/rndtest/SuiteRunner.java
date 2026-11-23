package rndtest;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Runs SP 800-22 over several sequences and interprets the P-values exactly as SP 800-22 Rev. 1a
 * section 4.2 prescribes:
 *   4.2.1  proportion of sequences passing a test must lie above  (1-alpha) - 3*sqrt(alpha(1-alpha)/m)
 *   4.2.2  the P-values must be uniformly distributed: P-value_T >= 0.0001 (needs >= 55 sequences)
 * The printed table has the layout of the reference program's finalAnalysisReport.
 */
public final class SuiteRunner {
    private SuiteRunner() {}

    /** Threshold of SP 800-22 4.2.2 for the uniformity P-value. */
    public static final double UNIFORMITY_THRESHOLD = 1e-4;
    /** Minimum number of sequences for the uniformity assessment (SP 800-22 4.2.2). */
    public static final int UNIFORMITY_MIN_SEQUENCES = 55;

    public record Row(String key, int samples, int passed, double minProportion, double uniformityP, int[] bins) {
        public double proportion() {
            return samples == 0 ? Double.NaN : (double) passed / samples;
        }

        public boolean proportionFail() {
            return samples > 0 && proportion() < minProportion;
        }

        public boolean uniformityFail() {
            return !Double.isNaN(uniformityP) && uniformityP < UNIFORMITY_THRESHOLD;
        }

        /** Fails one of the two criteria of SP 800-22 4.2. */
        public boolean fail() {
            return proportionFail() || uniformityFail();
        }
    }

    public record Summary(List<Row> rows, int sequences, int bitsPerSequence) {
        public Set<String> failedKeys() {
            Set<String> keys = new LinkedHashSet<>();
            for (Row r : rows) {
                if (r.fail()) {
                    keys.add(r.key());
                }
            }
            return keys;
        }

        public boolean pass() {
            return failedKeys().isEmpty();
        }
    }

    public static Summary run(List<byte[]> sequences) {
        List<List<Nist80022.Result>> all = sequences.parallelStream().map(Nist80022::runAll).toList();
        Map<String, List<Double>> byKey = new LinkedHashMap<>();
        for (List<Nist80022.Result> results : all) {
            for (Nist80022.Result r : results) {
                List<Double> list = byKey.computeIfAbsent(r.key(), k -> new ArrayList<>());
                if (r.applicable()) {
                    list.add(r.pValue());
                }
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, List<Double>> e : byKey.entrySet()) {
            rows.add(row(e.getKey(), e.getValue()));
        }
        return new Summary(rows, sequences.size(), sequences.isEmpty() ? 0 : sequences.get(0).length);
    }

    private static Row row(String key, List<Double> pValues) {
        int s = pValues.size();
        int[] bins = new int[10];
        if (s == 0) {
            return new Row(key, 0, 0, Double.NaN, Double.NaN, bins);
        }
        int passed = 0;
        for (double p : pValues) {
            if (p >= Nist80022.ALPHA) {
                passed++;
            }
            bins[Math.min(9, (int) (p * 10))]++;
        }
        double uniformity = Double.NaN;
        if (s >= UNIFORMITY_MIN_SEQUENCES) {
            double chi2 = 0;
            double expected = s / 10.0;
            for (int b : bins) {
                chi2 += (b - expected) * (b - expected) / expected;
            }
            uniformity = SpecialFunctions.igamc(4.5, chi2 / 2.0);
        }
        return new Row(key, s, passed, minProportion(s), uniformity, bins);
    }

    /** Lower bound of the acceptable proportion, SP 800-22 4.2.1. */
    static double minProportion(int s) {
        double a = Nist80022.ALPHA;
        return (1 - a) - 3 * Math.sqrt(a * (1 - a) / s);
    }

    /** Prints the table; when 'only' is non-null just those rows are listed. */
    public static void print(Summary summary, PrintStream out, Set<String> only) {
        out.printf(Locale.ROOT, I18n.t("  Sequences m = %d, n = %,d bits per sequence, significance level alpha = %.2f%n", "  序列數 m = %d，每條序列 n = %,d bits，顯著水準 alpha = %.2f%n"),
                summary.sequences(), summary.bitsPerSequence(), Nist80022.ALPHA);
        if (summary.bitsPerSequence() < 1_000_000) {
            out.println(I18n.t("  Note: SP 800-22 recommends n >= 10^6 bits per sequence; some tests do not apply to shorter sequences.", "  注意：SP 800-22 建議每條序列 n >= 10^6 bits；長度不足時部分檢定不適用。"));
        }
        if (summary.sequences() < UNIFORMITY_MIN_SEQUENCES) {
            out.println(I18n.t("  Note: fewer than 55 sequences, P-value uniformity is not assessed (SP 800-22 4.2.2).", "  注意：序列數少於 55，不評估 P-value 均勻性（SP 800-22 4.2.2）。"));
        }
        out.println();
        out.println("   C1  C2  C3  C4  C5  C6  C7  C8  C9 C10   P-VALUE  PROPORTION  MINIMUM  STATISTICAL TEST");
        out.println("  " + "-".repeat(100));
        for (Row r : summary.rows()) {
            if (only != null && !only.contains(r.key())) {
                continue;
            }
            if (r.samples() == 0) {
                out.printf(Locale.ROOT, I18n.t("  %s      ----      ------  ------   %s (not applicable)%n", "  %s      ----      ------  ------   %s（不適用）%n"),
                        " ".repeat(39), r.key());
                continue;
            }
            StringBuilder sb = new StringBuilder("  ");
            for (int b : r.bins()) {
                sb.append(String.format(Locale.ROOT, "%3d ", b));
            }
            String pT = Double.isNaN(r.uniformityP()) ? "    ----"
                    : String.format(Locale.ROOT, "%8.6f", r.uniformityP());
            sb.append(String.format(Locale.ROOT, " %s%s %7s%s %8s  %s", pT, r.uniformityFail() ? "*" : " ",
                    r.passed() + "/" + r.samples(), r.proportionFail() ? "*" : " ",
                    Math.round(Math.ceil(r.minProportion() * r.samples() - 1e-9)) + "/" + r.samples(), r.key()));
            out.println(sb);
        }
        out.println("  " + "-".repeat(100));
        out.println(I18n.t("  C1..C10    : number of sequences whose P-value falls in [0.0,0.1), [0.1,0.2) ... [0.9,1.0]", "  C1..C10    : P-value 落在 [0.0,0.1)、[0.1,0.2) ... [0.9,1.0] 各區間的序列數"));
        out.println(I18n.t("  P-VALUE    : uniformity of the P-values (P-value_T), must be >= 0.0001   (SP 800-22 4.2.2)", "  P-VALUE    : P-value 的均勻性（P-value_T），須 >= 0.0001          （SP 800-22 4.2.2）"));
        out.println(I18n.t("  PROPORTION : sequences with P-value >= 0.01, must be >= MINIMUM       (SP 800-22 4.2.1)", "  PROPORTION : P-value >= 0.01 的序列數，須 >= MINIMUM              （SP 800-22 4.2.1）"));
        out.println(I18n.t("  *          : missed", "  *          : 未達標"));
    }
}
