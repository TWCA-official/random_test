package rndtest;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Command line entry point. Run without arguments for usage. */
public final class Main {
    private Main() {}

    /** Version of the tool; shown in every report. */
    public static final String VERSION = "1.3.1";

    /** Options without a value: the next argument (e.g. the file name) is never taken as their value. */
    private static final java.util.Set<String> SWITCHES = java.util.Set.of("skip-nist", "no-seed-search", "no-range-check");

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            usage(System.out);
            return;
        }
        if (args[0].equals("version") || args[0].equals("--version")) {
            System.out.println(VERSION);
            return;
        }
        Map<String, String> opt = new HashMap<>();
        List<String> positional = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String name = args[i].substring(2);
                boolean hasValue = !SWITCHES.contains(name) && i + 1 < args.length && !args[i + 1].startsWith("--");
                opt.put(name, hasValue ? args[++i] : "true");
            } else {
                positional.add(args[i]);
            }
        }
        String lang = opt.getOrDefault("lang", "en").toLowerCase(Locale.ROOT).replace('_', '-');
        I18n.zh = lang.equals("zh") || lang.equals("zh-tw");
        PredictabilityCheck.seedSearch = !opt.containsKey("no-seed-search");
        Analyzer.serialRange = !opt.containsKey("no-range-check");
        // before the first parallel stream: the common pool reads these when it is created
        if (opt.containsKey("threads")) {
            int threads = 0;
            try {
                threads = Integer.parseInt(opt.get("threads"));
            } catch (NumberFormatException e) {
                // reported below
            }
            if (threads < 1) {
                System.err.println(I18n.t("--threads needs a positive integer: ", "--threads 必須是正整數：") + opt.get("threads"));
                System.exit(2);
            }
            // a parallel stream runs on the pool's workers plus the calling thread
            System.setProperty("java.util.concurrent.ForkJoinPool.common.parallelism", String.valueOf(threads - 1));
        }
        System.setProperty("java.util.concurrent.ForkJoinPool.common.threadFactory", LowPriorityThreads.class.getName());
        Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
        PrintStream out = System.out;
        if (args[0].equals("check") && !opt.containsKey("report") && !positional.isEmpty()
                && positional.get(0).endsWith(".java")) {
            String base = Path.of(positional.get(0)).getFileName().toString();
            opt.put("report", "reports/" + base.substring(0, base.length() - 5) + "-report.txt");
        }
        if (opt.containsKey("report")) {
            Path p = Path.of(opt.get("report"));
            if (p.getParent() != null) {
                Files.createDirectories(p.getParent());
            }
            FileOutputStream fileOut = new FileOutputStream(p.toFile());
            fileOut.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            out = new PrintStream(new Tee(new ConsoleBridge(System.out), fileOut), true, StandardCharsets.UTF_8);
        }
        int exit;
        switch (args[0]) {
            case "check" -> exit = check(positional, opt, out);
            case "file" -> exit = file(positional, opt, out);
            case "selftest" -> exit = SelfTest.run(out) ? 0 : 1;
            case "demo" -> exit = demo(opt, out);
            default -> {
                usage(out);
                exit = 2;
            }
        }
        out.flush();
        System.exit(exit);
    }

    private static void usage(PrintStream out) {
        out.println("random_test " + VERSION);
        out.println("""
                SP 800-22 randomness tester for a 'String genRandom()' method

                  check <File.java> [N]      analyse the 'String genRandom()' method of a source file;
                                   N = minimum number of random bits each value must carry (default 64);
                                   the report is printed and saved to reports/<File>-report.txt
                              --classpath <cp>          extra jars/directories the source file needs
                              --format <dec|hex|base64> how to read the returned string (default: detected)
                              --generator <name|class>  instead of a file: a built-in generator (GOOD, RAND32,
                                                        NOZERO, DUP, SIGNED_ABS, MOD10, JRANDOM_BYTES,
                                                        JRANDOM_LONG, TLR_LONG, TLR_BYTES, SR_LONG,
                                                        SR_BYTES, FIXED_SEED, HASH31, TIME_HASH_SEED,
                                                        MD5_COUNTER) or a class
                                                        implementing rndtest.RndGenerator
                              --samples <n>             calls in the structural phase (default 200000)
                              --sequences <m>           SP 800-22 sequences (default 100)
                              --bits <n>                bits per sequence (default 1048576)
                              --required-bits <n>       same as N, for use with --generator (default 64)
                              --skip-nist               structural phase only
                              --no-seed-search          skip the clock, SHA1PRNG seed and MD5/SHA-1/SHA-256
                                                        number searches (a few minutes on 8 cores)
                              --no-range-check          the values are not certificate serial numbers: do
                                                        not require 0 < value < 2^159 (TLS BR 7.1.2)
                              --threads <n>             use at most n threads (default: every processor;
                                                        the tool always runs at the lowest priority)
                              --rounds <n>              maximum number of samples for a test that misses (default 3)
                              --report <file>           also write the report to a file
                              --lang zh                 Traditional Chinese output (default: English)
                  file <path>   run SP 800-22 on a binary file (8 bits per byte, MSB first)
                              --sequences <m> --bits <n> --report <file>
                  selftest  verify the implementation against the examples in SP 800-22
                  version   print the version number
                  demo      show that the structural phase catches deliberately broken generators
                """);
    }

    private static RndGenerator generator(String name, String classpath) throws Exception {
        if (name.endsWith(".java")) {
            return new JavaFileGenerator(Path.of(name), classpath);
        }
        for (FaultyGenerator.Fault f : FaultyGenerator.Fault.values()) {
            if (f.name().equalsIgnoreCase(name)) {
                return new FaultyGenerator(f);
            }
        }
        return (RndGenerator) Class.forName(name).getDeclaredConstructor().newInstance();
    }

    /** Creates a new, independent instance of the generator, as if the program were started again. */
    private static java.util.function.Supplier<RndGenerator> freshFactory(RndGenerator gen) {
        if (gen instanceof JavaFileGenerator j) {
            return j::fresh;
        }
        if (gen instanceof FaultyGenerator f) {
            return () -> new FaultyGenerator(f.fault());
        }
        return () -> {
            try {
                return gen.getClass().getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        };
    }

    /** Decides how to read the returned strings: --format, or detected from the first 1,000 values. */
    private static OutputFormat format(RndGenerator gen, String requested, PrintStream out) {
        if (requested != null) {
            try {
                return OutputFormat.valueOf(requested.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                out.println(I18n.t("Error: --format must be dec, hex or base64", "錯誤：--format 只能是 dec、hex 或 base64"));
                return null;
            }
        }
        List<String> probe = new ArrayList<>();
        String firstError = null;
        for (int i = 0; i < 1000; i++) {
            try {
                probe.add(gen.genRandom());
            } catch (Exception e) {
                if (firstError == null) {
                    firstError = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
            }
        }
        if (probe.isEmpty()) {
            out.println(I18n.t("Error: every call of genRandom() threw an exception: ", "錯誤：genRandom() 每次呼叫都丟出例外：") + firstError);
            return null;
        }
        OutputFormat f = OutputFormat.detect(probe);
        if (f == null) {
            String bad = probe.stream().filter(s -> !OutputFormat.BASE64.matches(s)).findFirst().orElse(probe.get(0));
            out.println(I18n.t("Error: cannot tell the format of the returned value (decimal, hexadecimal or Base64), e.g. \"", "錯誤：無法判斷回傳值的格式（十進位、十六進位或 Base64），例如 \"") + bad + I18n.t("\".", "\"。"));
            out.println(I18n.t("       Specify it with --format dec|hex|base64.", "      請用 --format dec|hex|base64 指定。"));
        }
        return f;
    }

    private static int check(List<String> positional, Map<String, String> opt, PrintStream out) throws Exception {
        String name = positional.isEmpty() ? opt.getOrDefault("generator", "good") : positional.get(0);
        String requiredText = positional.size() >= 2 ? positional.get(1) : opt.getOrDefault("required-bits", "64");
        int required;
        try {
            required = Integer.parseInt(String.valueOf(requiredText));
        } catch (NumberFormatException e) {
            required = -1;
        }
        if (required < 1 || required > Analyzer.MAX_BITS) {
            out.println(I18n.t("Error: specify how many random bits each value must carry at least (1..", "錯誤：請指定每個值至少要帶有幾 bits 亂數（1..") + Analyzer.MAX_BITS
                    + I18n.t("), e.g.: check.bat test_case\\test_secure_random.java 64", "），例如： check.bat test_case\\test_secure_random.java 64"));
            return 2;
        }
        RndGenerator gen;
        try {
            gen = generator(name, opt.get("classpath"));
        } catch (IllegalArgumentException | IllegalStateException | ClassNotFoundException | ClassCastException e) {
            out.println(I18n.t("Error: ", "錯誤：") + e.getMessage());
            return 2;
        }
        OutputFormat fmt = format(gen, opt.get("format"), out);
        if (fmt == null) {
            return 2;
        }
        int samples = Integer.parseInt(opt.getOrDefault("samples", "200000"));
        int sequences = Integer.parseInt(opt.getOrDefault("sequences", "100"));
        int bits = Integer.parseInt(opt.getOrDefault("bits", "1048576"));

        out.println("=".repeat(88));
        out.println(I18n.t("Randomness Test Report", "亂數亂度檢測報告"));
        out.println(I18n.t("  Tool version : ", "  工具版本 : ") + VERSION);
        out.println(I18n.t("  Under test   : ", "  受測程式 : ") + (gen instanceof JavaFileGenerator j ? j.description()
                : gen.getClass().getName() + (gen instanceof FaultyGenerator ? " (" + name.toUpperCase(Locale.ROOT) + ")" : "")));
        out.println(I18n.t("  Value format : ", "  回傳格式 : ") + fmt.label() + (opt.containsKey("format") ? I18n.t(" (--format)", "（--format 指定）") : I18n.t(" (detected)", "（自動判斷）")));
        out.println(I18n.t("  Test time    : ", "  檢測時間 : ") + java.time.LocalDateTime.now().withNano(0));
        out.println(I18n.t("  Requirement  : at least ", "  檢測要求 : 每個值至少 ") + required + I18n.t(" random bits per value", " bits 亂度"));
        out.println(I18n.t("  Basis        : TLS BR 7.1.2 serialNumber: \"MUST be a non-sequential number greater than zero (0)",
                "  檢測依據 : TLS BR 7.1.2 serialNumber：「MUST be a non-sequential number greater than zero (0)"));
        out.println(I18n.t("                 and less than 2^159 containing at least 64 bits of output from a CSPRNG\""
                        + (Analyzer.serialRange ? "" : " (range not checked: --no-range-check)"),
                "             and less than 2^159 containing at least 64 bits of output from a CSPRNG」"
                        + (Analyzer.serialRange ? "" : "（未檢查值域：--no-range-check）")));
        out.println(I18n.t("  Method       : NIST SP 800-22 Rev. 1a (statistical tests; 1.1.2: the seed must not be derivable",
                "  檢測方法 : NIST SP 800-22 Rev. 1a（統計檢定；1.1.2：種子不可由輸出推得）、"));
        out.println(I18n.t("                 from the output), SP 800-90A Rev. 1 8.6 (seeding a DRBG), SP 800-90B 3.1.4 (restarts)",
                "             SP 800-90A Rev. 1 8.6（DRBG 取種子）、SP 800-90B 3.1.4（重新啟動測試）"));
        out.println("=".repeat(88));
        out.println();
        out.println(I18n.t("Part 1: structural analysis", "第 1 部分：結構分析"));
        out.println(I18n.t("  (Preparation for SP 800-22: locates the random bits in the returned value and points out defective bits;", "  （SP 800-22 的前置分析：找出亂數 bit 在回傳值中的位置，並指出有問題的 bit；"));
        out.println(I18n.t("   whether the randomness is sufficient is decided by SP 800-22 in part 2)", "    亂數是否足夠由第 2 部分的 SP 800-22 判定）"));
        out.printf(Locale.ROOT, I18n.t("  genRandom() is called %,d times; bits that vary are random, bits that never change belong to the format.%n", "  呼叫 genRandom() %,d 次；會變動的 bit 才是亂數，固定不變的 bit 屬於格式。%n"), samples);
        out.println(I18n.t("  Layout from MSB to LSB: 0/1 = constant bit, R = random bit, b = varying but biased bit", "  配置圖由高位到低位：0/1 = 固定的 bit，R = 亂數 bit，b = 會變動但有偏差的 bit"));
        out.println();
        Analyzer.Report rep = Analyzer.analyze(gen, fmt, samples, required, out);

        out.printf(Locale.ROOT, I18n.t("  Varying bits observed: %d (required: %d)%n", "  觀察到會變動的 bit 數：%d（要求：%d）%n"), rep.effectiveBits, required);
        out.println(I18n.t("  This is an upper bound: counter and clock bits vary too. SP 800-22 in part 2 decides how many are random.",
                "  這是上限：計數器、時間欄位的 bit 也會變動；實際有多少是亂數由第 2 部分的 SP 800-22 判定。"));
        BigInteger fixedInField = rep.claimedField.andNot(rep.varyingMask);
        if (rep.shortfall) {
            out.printf(Locale.ROOT, I18n.t("  Fewer than required. Part 2 tests the claimed %d-bit random field (bits %s)%s%n", "  少於要求。第 2 部分將檢定宣稱的 %d-bit 亂數欄位（bit %s）%s%n"),
                    rep.claimedField.bitCount(), Analyzer.bitRanges(rep.claimedField),
                    fixedInField.signum() != 0
                            ? I18n.t(";\n  of these, bits ", "，\n  其中 bit ") + Analyzer.bitRanges(fixedInField) + I18n.t(" never change in any sample.", " 在所有樣本中固定不變。")
                            : I18n.t(".", "。"));
        }
        double provable = Math.log((double) samples * (samples - 1) / 2 / 4.6) / Math.log(2);
        out.printf(Locale.ROOT, I18n.t("  Note: zero collisions in %,d samples alone prove only about %.0f bits of collision entropy (99%% confidence);%n", "  說明：%,d 個樣本零碰撞，單獨只能證明約 %.0f bits 的碰撞熵（99%% 信心水準）；%n")
                + I18n.t("        the bit count above rests on the per-bit checks together with part 2.%n", "        上面的 bit 數是由逐 bit 檢查加上第 2 部分共同支持的。%n"),
                samples, provable);
        for (String f : rep.failures) {
            out.println(I18n.t("  FAIL: ", "  不通過：") + f);
        }
        out.println(I18n.t("  Part 1 result: ", "  第 1 部分結果：") + (!rep.structuralPass ? I18n.t("FAIL", "不通過")
                : rep.shortfall ? I18n.t("fewer random bits than required; decided by part 2", "亂數 bit 數少於要求，交由第 2 部分判定") : I18n.t("PASS", "通過")));
        out.println();

        Boolean nistPass = null;
        java.util.Set<String> pending = null;
        if (!opt.containsKey("skip-nist") && rep.samples > 0) {
            int[] positions = positions(rep.claimedField);
            int maxRounds = Integer.parseInt(opt.getOrDefault("rounds", "3"));
            out.println(I18n.t("Part 2: SP 800-22 Rev. 1a statistical tests (all 15) on the claimed ", "第 2 部分：對宣稱的 ") + positions.length + I18n.t("-bit random field", "-bit 亂數欄位執行 SP 800-22 Rev. 1a 統計檢定（全部 15 項）"));
            out.printf(Locale.ROOT, I18n.t("  Bit stream   : bits %s of every returned value, MSB first, concatenated in order of generation%n", "  受測位元流 : 每個回傳值的 bit %s，高位在前，依產生順序串接%n"),
                    Analyzer.bitRanges(rep.claimedField));
            out.println(I18n.t("  Parameters   : BlockFrequency M=128, Template m=9, ApproximateEntropy m=10, Serial m=16,", "  檢定參數   : BlockFrequency M=128、Template m=9、ApproximateEntropy m=10、Serial m=16、"));
            out.println(I18n.t("                 LinearComplexity M=500 (defaults of the NIST reference program)", "               LinearComplexity M=500（NIST 參考程式預設值）"));
            out.println(I18n.t("  Assessment   : SP 800-22 section 4.2: proportion of passing sequences and uniformity of P-values.", "  判讀方式   : SP 800-22 4.2 節：通過比例與 P-value 均勻性。"));
            out.println(I18n.t("                 A test that misses is repeated on fresh samples (section 4.2) to tell chance from non-randomness", "               未達標的檢定依 4.2 節以新樣本重測，以區分統計偶然與真正的非隨機"));
            out.println(I18n.t("                 (at most ", "               （最多 ") + maxRounds + I18n.t(" samples).", " 批樣本）。"));
            out.println();

            for (int round = 1; round <= maxRounds; round++) {
                long[] calls = {0, 0};
                List<byte[]> seqs = collect(gen, fmt, positions, bits, sequences, calls);
                SuiteRunner.Summary summary = SuiteRunner.run(seqs);
                java.util.Set<String> failed = summary.failedKeys();
                String skipped = calls[1] > 0
                        ? String.format(Locale.ROOT, I18n.t(" (%,d more calls skipped because of exceptions or malformed values)", "（另有 %,d 次呼叫因例外或格式錯誤而略過）"), calls[1]) : "";
                if (round == 1) {
                    out.printf(Locale.ROOT, I18n.t("  Sample 1: %,d returned values%s%n", "  第 1 批樣本：%,d 個回傳值%s%n"), calls[0], skipped);
                    SuiteRunner.print(summary, out, null);
                    pending = failed;
                } else {
                    out.printf(Locale.ROOT, I18n.t("  Sample %d (fresh data, %,d returned values%s), repeating the tests that missed:%n", "  第 %d 批樣本（新資料，%,d 個回傳值%s），重測先前未達標的檢定：%n"),
                            round, calls[0], skipped);
                    SuiteRunner.print(summary, out, pending);
                    pending.retainAll(failed);
                }
                out.println();
                if (pending.isEmpty()) {
                    out.println(round == 1
                            ? I18n.t("  Every test meets both criteria of SP 800-22 section 4.2.", "  所有檢定都符合 SP 800-22 4.2 節的兩項準則。")
                            : I18n.t("  No test missed in every sample: the earlier misses were chance.", "  沒有任何檢定在每一批樣本都未達標：先前的未達標屬於統計偶然。"));
                    break;
                }
                out.println((round == 1 ? I18n.t("  Missed in this sample: ", "  本批樣本未達標：") : I18n.t("  Missed in every sample so far: ", "  到目前為止每批樣本都未達標：")) + summarize(pending));
                out.println();
            }
            nistPass = pending.isEmpty();
            if (!nistPass) {
                out.println(I18n.t("  These tests missed in every sample: evidence of non-randomness.", "  上述檢定每一批樣本都未達標：為非隨機的證據。"));
            }
            out.println(I18n.t("  Part 2 result: ", "  第 2 部分結果：") + (nistPass ? I18n.t("PASS", "通過") : I18n.t("FAIL", "不通過")));
            out.println();
        }

        PredictabilityCheck.Result predict = null;
        if (rep.samples > 0) {
            predict = PredictabilityCheck.run(gen, fmt, positions(rep.claimedField), 1000, freshFactory(gen));
            PredictabilityCheck.print(predict, out);
        }
        boolean predictable = predict != null && predict.detected();
        if (name.endsWith(".java")) {
            try {
                SourceNotes.print(SourceNotes.scan(Path.of(name)), out);
            } catch (java.io.IOException e) {
                out.println(I18n.t("Source code notes skipped: ", "原始碼提示略過：") + e.getMessage());
                out.println();
            }
        }

        boolean pass =!predictable && rep.structuralPass && (nistPass == null ? !rep.shortfall : nistPass);
        out.println("=".repeat(88));
        if (predictable) {
            out.println(I18n.t("CONCLUSION: FAIL. The output is predictable (additional check): ",
                    "總結論：不通過。輸出可被預測（附加檢查）：") + predict.found() + I18n.t(".", "。"));
            out.println(I18n.t("            Use a cryptographically secure generator such as java.security.SecureRandom or an HSM,",
                    "        請改用密碼學安全的亂數產生器，例如 java.security.SecureRandom 或 HSM，"));
            out.println(I18n.t("            and do not give it a fixed seed.", "        且不要給固定的種子。"));
            if (nistPass != null) {
                out.println(I18n.t("            SP 800-22 result: ", "        SP 800-22 結果：")
                        + (nistPass ? I18n.t("PASS (statistical tests cannot see this)", "通過（統計檢定看不出這個問題）")
                                : I18n.t("FAIL", "不通過")));
            }
        } else if (pass) {
            out.printf(Locale.ROOT, I18n.t("CONCLUSION: PASS. Each value carries %d random bits (required >= %d), %s%n", "總結論：通過。每個值帶有 %d bits 亂數（要求 >= %d），%s%n"),
                    rep.effectiveBits, required,
                    nistPass == null ? I18n.t("part 2 was skipped.", "第 2 部分已略過。") : I18n.t("and passes SP 800-22.", "且通過 SP 800-22。"));
        } else if (nistPass != null && !nistPass) {
            out.printf(Locale.ROOT, I18n.t("CONCLUSION: FAIL. The claimed %d-bit random field (bits %s) fails SP 800-22.%n", "總結論：不通過。宣稱的 %d-bit 亂數欄位（bit %s）未通過 SP 800-22。%n"),
                    rep.claimedField.bitCount(), Analyzer.bitRanges(rep.claimedField));
            out.printf(Locale.ROOT, I18n.t("            Failed tests: %s%n", "        未通過的檢定：%s%n"), summarize(pending));
            if (rep.shortfall) {
                out.printf(Locale.ROOT, I18n.t("            See part 1 for the cause: only %d of these bits vary%s.%n", "        原因見第 1 部分：其中只有 %d 個 bit 會變動%s。%n"), rep.effectiveBits,
                        fixedInField.signum() != 0 ? I18n.t(" (bits ", "（bit ") + Analyzer.bitRanges(fixedInField) + I18n.t(" never change)", " 固定不變）") : "");
            } else {
                out.println(I18n.t("            Every bit of the field varies, yet SP 800-22 rejects the field: some of these bits are not",
                        "        欄位中的 bit 都會變動，但未通過 SP 800-22：其中有些 bit 不是亂數，"));
                out.println(I18n.t("            random output, e.g. a counter, a clock or a value derived from other bits.",
                        "        例如計數器、時間，或由其他 bit 算出來的值。"));
            }
            for (String f : rep.failures) {
                out.println(I18n.t("            Part 1 also found: ", "        第 1 部分另發現：") + f);
            }
        } else if (!rep.structuralPass) {
            out.printf(Locale.ROOT, I18n.t("CONCLUSION: FAIL. %s%n", "總結論：不通過。%s%n"), rep.failures.get(0));
        } else {
            out.printf(Locale.ROOT, I18n.t("CONCLUSION: FAIL. Only %d effective random bits, %d required (part 2 was skipped)%n", "總結論：不通過。有效亂數只有 %d bits，要求 %d bits（第 2 部分已略過）%n"),
                    rep.effectiveBits, required);
        }
        out.println(I18n.t("            Warning: statistical tests can only show that output is non-random; they cannot prove",
                "        警語：統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。"));
        out.println(I18n.t("            that it is unpredictable. A PASS is not proof that the generator is cryptographically secure;",
                "        「通過」不代表亂數產生器在密碼學上安全；附加檢查只抓得到 java.util.Random、ThreadLocalRandom、"));
        out.println(I18n.t("            the additional checks only catch java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based",
                "        SplittableRandom、種子固定與種子取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5／SHA-1／SHA-256，"));
        out.println(I18n.t("            seeds, SHA1PRNG seeded with a small number and MD5/SHA-1/SHA-256 of a number below 2^31, and a seed or",
                "        以及啟動時讀取時鐘當種子或雜湊輸入。其他可被預測的產生器、只在啟動時取一次種子的 DRBG、"));
        out.println(I18n.t("            hash input read from the clock at start-up. Other predictable generators, a DRBG seeded once",
                "        虛擬機快照還原後狀態重複等問題仍可能通過（見上方原始碼提示）。亂數源請使用 SecureRandom 或 HSM"));
        out.println(I18n.t("            and never reseeded, or a state repeated by a restored virtual machine snapshot can still pass",
                "        （SP 800-90A Rev. 1 8.6.3、8.6.5：種子須來自核可的亂數源，熵至少等於安全強度）。"));
        if (!I18n.zh) {
            out.println("            (see the source code notes above). Use SecureRandom or an HSM (SP 800-90A Rev. 1 8.6.3, 8.6.5:");
            out.println("            the seed must come from an approved randomness source with at least the security strength).");
        }
        out.println("=".repeat(88));
        return pass ? 0 : 1;
    }

    /** Calls the generator and collects the random-field bits into sequences. calls = {used, skipped}. */
    private static List<byte[]> collect(RndGenerator gen, OutputFormat fmt, int[] positions, int bits,
                                        int sequences, long[] calls) {
        List<byte[]> seqs = new ArrayList<>();
        byte[] cur = new byte[bits];
        int fill = 0;
        while (seqs.size() < sequences) {
            BigInteger v;
            try {
                v = fmt.parse(gen.genRandom());
            } catch (Exception e) {
                if (++calls[1] > 1000 && calls[1] > calls[0]) {
                    throw new IllegalStateException(I18n.t("most calls of genRandom() fail: ", "genRandom() 大多數呼叫都失敗：") + e.getMessage(), e);
                }
                continue;
            }
            if (v.signum() < 0) {
                calls[1]++;
                continue;
            }
            calls[0]++;
            for (int p : positions) {
                cur[fill++] = (byte) (v.testBit(p) ? 1 : 0);
                if (fill == bits) {
                    seqs.add(cur);
                    cur = new byte[bits];
                    fill = 0;
                    if (seqs.size() == sequences) {
                        break;
                    }
                }
            }
        }
        return seqs;
    }

    /** Test names with the 148 template rows collapsed into one entry. */
    private static String summarize(java.util.Set<String> keys) {
        List<String> names = new ArrayList<>();
        int templates = 0;
        for (String k : keys) {
            if (k.startsWith("NonOverlappingTemplate")) {
                templates++;
            } else {
                names.add(k);
            }
        }
        if (templates > 3) {
            names.add(I18n.t("NonOverlappingTemplate (", "NonOverlappingTemplate（") + templates + I18n.t(" templates)", " 個樣板）"));
        } else {
            for (String k : keys) {
                if (k.startsWith("NonOverlappingTemplate")) {
                    names.add(k);
                }
            }
        }
        return String.join(I18n.t(", ", "、"), names);
    }

    private static int[] positions(BigInteger mask) {
        int[] pos = new int[mask.bitCount()];
        int i = 0;
        for (int p = mask.bitLength() - 1; p >= 0; p--) {
            if (mask.testBit(p)) {
                pos[i++] = p;
            }
        }
        return pos;
    }

    private static int file(List<String> positional, Map<String, String> opt, PrintStream out) throws IOException {
        if (positional.isEmpty()) {
            usage(out);
            return 2;
        }
        Path path = Path.of(positional.get(0));
        long available = Files.size(path) * 8;
        int bits = Integer.parseInt(opt.getOrDefault("bits", "1048576"));
        long max = available / bits;
        if (max == 0) {
            out.printf(Locale.ROOT, I18n.t("The file has only %,d bits, less than one sequence of %,d bits%n", "檔案只有 %,d bits，不足一條 %,d bits 的序列%n"), available, bits);
            return 2;
        }
        int sequences = (int) Math.min(max, Long.parseLong(opt.getOrDefault("sequences", String.valueOf(Math.min(max, 100)))));
        List<byte[]> seqs = new ArrayList<>();
        try (InputStream in = new java.io.BufferedInputStream(Files.newInputStream(path))) {
            int current = 0;
            int left = 0;
            for (int s = 0; s < sequences; s++) {
                byte[] eps = new byte[bits];
                for (int i = 0; i < bits; i++) {
                    if (left == 0) {
                        current = in.read();
                        left = 8;
                    }
                    eps[i] = (byte) ((current >> --left) & 1);
                }
                seqs.add(eps);
            }
        }
        out.println(I18n.t("SP 800-22 tests: ", "SP 800-22 檢定：") + path);
        SuiteRunner.Summary summary = SuiteRunner.run(seqs);
        SuiteRunner.print(summary, out, null);
        out.println(I18n.t("  Result: ", "  結果：") + (summary.pass() ? I18n.t("PASS, every test meets both criteria of SP 800-22 section 4.2", "通過，所有檢定都符合 SP 800-22 4.2 節的兩項準則")
                : I18n.t("tests that missed: ", "未達標的檢定：") + String.join(I18n.t(", ", "、"), summary.failedKeys())
                + I18n.t("\n          Per SP 800-22 section 4.2, repeat with different data to tell chance from non-randomness", "\n        依 SP 800-22 4.2 節，請以不同的資料重測，以區分統計偶然與非隨機")));
        return summary.pass() ? 0 : 1;
    }

    private static int demo(Map<String, String> opt, PrintStream out) {
        int samples = Integer.parseInt(opt.getOrDefault("samples", "200000"));
        PrintStream quiet = new PrintStream(OutputStream.nullOutputStream());
        out.println(I18n.t("Checking part 1 and the additional checks against deliberately broken 64-bit generators (", "以故意寫錯的 64-bit 亂數產生方式驗證第 1 部分與附加檢查（每種 ") + samples + I18n.t(" samples each):", " 個樣本）："));
        out.println();
        boolean ok = true;
        int[] field64 = positions(BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE));
        for (FaultyGenerator.Fault f : FaultyGenerator.Fault.values()) {
            FaultyGenerator g = new FaultyGenerator(f);
            Analyzer.Report rep = Analyzer.analyze(g, OutputFormat.DEC, samples, 64, quiet);
            // the exhaustive seed searches take minutes: only where part 1 found nothing
            boolean search = PredictabilityCheck.seedSearch;
            PredictabilityCheck.seedSearch = search && rep.structuralPass && !rep.shortfall;
            PredictabilityCheck.Result pr = PredictabilityCheck.run(g, OutputFormat.DEC, field64, 200, freshFactory(g));
            PredictabilityCheck.seedSearch = search;
            boolean predictable = pr.detected();
            if (predictable) {
                rep.failures.add(I18n.t("predictable (additional check): ", "可被預測（附加檢查）：") + pr.found());
            }
            boolean flagged = !rep.structuralPass || rep.shortfall || predictable;
            boolean good = f == FaultyGenerator.Fault.GOOD;
            out.printf(Locale.ROOT, "  %-13s %s%n", f.name(), f.description());
            out.printf(Locale.ROOT, I18n.t("                -> %s, %d effective bits%n", "                -> %s，有效 %d bits%n"),
                    good ? (flagged ? I18n.t("flagged (should not happen)", "被標記（不應發生）") : I18n.t("no defect", "無缺陷")) : (flagged ? I18n.t("detected", "已偵測到") : I18n.t("NOT detected", "未偵測到")),
                    rep.effectiveBits);
            for (String s : rep.failures) {
                out.println("                " + s);
            }
            ok &= good != flagged;
        }
        return ok ? 0 : 1;
    }

    /** Receives UTF-8 bytes and prints them, line by line, in the console's own encoding. */
    private static final class ConsoleBridge extends OutputStream {
        private final PrintStream console;
        private final java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();

        ConsoleBridge(PrintStream console) {
            this.console = console;
        }

        @Override
        public void write(int c) {
            line.write(c);
            if (c == '\n') {
                flush();
            }
        }

        @Override
        public void flush() {
            if (line.size() > 0 && line.toByteArray()[line.size() - 1] == '\n') {
                console.print(line.toString(StandardCharsets.UTF_8));
                line.reset();
            }
            console.flush();
        }

        @Override
        public void close() {
            console.print(line.toString(StandardCharsets.UTF_8));
            line.reset();
            console.flush();
        }
    }

    /** Writes to two streams. */
    private static final class Tee extends OutputStream {
        private final OutputStream a;
        private final OutputStream b;

        Tee(OutputStream a, OutputStream b) {
            this.a = a;
            this.b = b;
        }

        @Override
        public void write(int c) throws IOException {
            a.write(c);
            b.write(c);
        }

        @Override
        public void write(byte[] buf, int off, int len) throws IOException {
            a.write(buf, off, len);
            b.write(buf, off, len);
        }

        @Override
        public void flush() throws IOException {
            a.flush();
            b.flush();
        }
    }
}
