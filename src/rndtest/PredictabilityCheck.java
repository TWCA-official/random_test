package rndtest;

import java.io.PrintStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/**
 * Additional checks, not part of SP 800-22: is the random field produced by a known predictable
 * generator, or does it repeat after a restart?
 *
 * java.util.Random (48-bit LCG): each next(32) call returns the top 32 bits of the new state, so a
 *   32-bit output leaves only 2^16 possible states. For each pair of consecutive 32-bit outputs those
 *   states are tried; an unrelated pair matches by chance with probability 2^-16.
 *     nextBytes          bytes written low byte first, 4 bytes per next(32) call
 *     nextInt / nextLong big-endian words; nextLong = (next(32) << 32) + next(32), the low word signed
 *
 * ThreadLocalRandom / SplittableRandom (SplitMix64): seed += gamma per call, output = mix(seed).
 *   The 64-bit mix functions are invertible, so every 64-bit output gives back its seed, and
 *   consecutive seeds differ by a constant gamma (ThreadLocalRandom: 0x9e3779b97f4a7c15 up to JDK 17,
 *   0x9e3779b97f4a7c15 + 2 * thread id in later JDKs; SplittableRandom: any odd constant). nextLong is big-endian; SplittableRandom.nextBytes writes nextLong low byte first.
 *   ThreadLocalRandom.nextInt / nextBytes return mix32 (top 32 bits only): the missing 32 bits are
 *   searched (2^32 candidates) on the first three outputs, then the recovered seed has to predict the rest.
 *
 * Restart: two fresh instances of the generator (the class reloaded, so static fields start over)
 *   must not return the same values. Catches a fixed or guessable seed of any generator, e.g.
 *   SHA1PRNG with setSeed(constant) before first use, Bouncy Castle DigestRandomGenerator / DRBG with a
 *   fixed seed, FixedSecureRandom.
 *
 * Clock seed search (ClockSeedSearch, Bugzilla 2096163, 2096366): the clock read while each start ran,
 *   in ms, s, us and nanoTime, as a number, decimal text or yyyyMMddHHmmss[SSS], fed to SHA1PRNG or hashed.
 *
 * Seed searches (SeedSearch, Bugzilla 2085752): SHA1PRNG seeded with a number such as clock + hash code
 *   (EJBCA before 2016; the starts above never repeat, so the seed itself is searched), and MD5 of the
 *   decimal text of a number below 2^31 (SHECA), then SHA-1 and SHA-256 of the same numbers.
 *   Skipped with --no-seed-search.
 */
final class PredictabilityCheck {
    private PredictabilityCheck() {}

    private static final long MULT = 0x5DEECE66DL;
    private static final long ADD = 0xBL;
    private static final long MASK = (1L << 48) - 1;
    static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;
    private static final long M1 = 0xff51afd7ed558ccdL, M2 = 0xc4ceb9fe1a85ec53L;
    private static final long S1 = 0xbf58476d1ce4e5b9L, S2 = 0x94d049bb133111ebL;
    private static final long INV_M1 = inverse(M1), INV_M2 = inverse(M2);
    private static final long INV_S1 = inverse(S1), INV_S2 = inverse(S2);

    /** A row counts as predictable when at least this share of at least MIN_PAIRS pairs is predictable. */
    static final double SHARE = 0.5;
    static final int MIN_PAIRS = 20;

    record Row(String generator, String layout, String where, int pairs, int matches) {
        boolean detected() {
            return pairs >= MIN_PAIRS && matches >= SHARE * pairs;
        }
    }

    static final class Result {
        boolean tested;
        String skipReason;
        int values;
        List<Row> rows = new ArrayList<>();
        Row restart;
        /** First values of many fresh instances: how many instances, how many repeated another's value. */
        int starts, startDups;
        double startExpected;
        /** Seed searches (Bugzilla 2085752); null when not run. */
        SeedSearch.Hit sha1prng, md5;
        /** SHA-1 and SHA-256 of a decimal number, searched when MD5 explains nothing; null when not run. */
        List<SeedSearch.Hit> otherHashes = new ArrayList<>();
        String sha1prngSkip, md5Skip;
        long seedFrom, seedTo;
        /** Clock seed search (ClockSeedSearch); null when not run. */
        SeedSearch.Hit clock;
        String clockSkip;
        /** Clock readings around each start, aligned with the first values kept by starts(). */
        List<ClockSeedSearch.Window> windows = new ArrayList<>();

        boolean startsDetected() {
            return starts > 0 && startDups >= 3 && startDups > 10 * startExpected;
        }

        /** Two independent values explained: one chance match over the whole search is already below 1e-5. */
        static boolean hit(SeedSearch.Hit h) {
            return h != null && h.matched() >= 2;
        }

        boolean detected() {
            return rows.stream().anyMatch(Row::detected) || (restart != null && restart.detected()) || startsDetected()
                    || hit(sha1prng) || hit(clock) || hashHit() != null;
        }

        /** The hash search (MD5, SHA-1, SHA-256 of a decimal number) that explained values, or null. */
        SeedSearch.Hit hashHit() {
            if (hit(md5)) {
                return md5;
            }
            return otherHashes.stream().filter(Result::hit).findFirst().orElse(null);
        }

        /** Names of the generators found, e.g. "java.util.Random". */
        String found() {
            List<String> names = new ArrayList<>();
            for (Row r : rows) {
                if (r.detected() && !names.contains(r.generator())) {
                    names.add(r.generator());
                }
            }
            if (restart != null && restart.detected()) {
                names.add(I18n.t("same values after a restart (a fixed seed, or a counter or clock that starts from the same value)",
                        "重新啟動後產生相同的值（種子固定，或計數器、時間從同一個值開始）"));
            } else if (startsDetected()) {
                names.add(I18n.t("low-entropy seed, e.g. the clock (different starts produce the same values)",
                        "種子熵不足，例如取自時間（不同次啟動產生相同的值）"));
            }
            if (hit(clock)) {
                names.add(I18n.t("seed or hash input taken from the clock while the generator started (clock reading recovered)",
                        "種子或雜湊輸入取自啟動時的時間（已反推出時鐘讀數）"));
            }
            if (hit(sha1prng)) {
                names.add(I18n.t("SHA1PRNG seeded with a small number, e.g. the clock plus a hash code (seed recovered)",
                        "SHA1PRNG 以範圍小的數字當種子，例如時間加 hashCode（已反推出種子）"));
            }
            SeedSearch.Hit h = hashHit();
            if (h != null) {
                String alg = h.layout().split(",")[0];
                names.add(I18n.t(alg + " of a decimal number below 2^31 (number recovered)", "對 2^31 以下的十進位數字取 " + alg + "（已反推出數字）"));
            }
            return String.join(", ", names);
        }
    }

    // ---------------------------------------------------------------- java.util.Random

    /** True when some state whose top 32 bits are x1 is followed by a state whose top 32 bits are x2. */
    static boolean follows(int x1, int x2) {
        long hi = (x1 & 0xffffffffL) << 16;
        for (long low = 0; low < 65536; low++) {
            long next = ((hi | low) * MULT + ADD) & MASK;
            if ((int) (next >>> 16) == x2) {
                return true;
            }
        }
        return false;
    }

    /** Pair test; for the nextLong layout the high word may carry +1 from the signed low word. */
    private static boolean pair(int x1, int x2, boolean nextBytes) {
        if (follows(x1, x2)) {
            return true;
        }
        return !nextBytes && x2 < 0 && follows(x1 + 1, x2);
    }

    // ---------------------------------------------------------------- SplitMix64

    static long inverse(long a) {
        long x = a;
        for (int i = 0; i < 6; i++) {
            x *= 2 - a * x;
        }
        return x;
    }

    private static long unxorshift(long y, int s) {
        long x = y;
        for (int i = 0; i * s < 64; i++) {
            x = y ^ (x >>> s);
        }
        return x;
    }

    /** ThreadLocalRandom.mix64 (MurmurHash3 finalizer). */
    static long murmur64(long z) {
        z = (z ^ (z >>> 33)) * M1;
        z = (z ^ (z >>> 33)) * M2;
        return z ^ (z >>> 33);
    }

    static long unmurmur64(long z) {
        z = unxorshift(z, 33) * INV_M2;
        z = unxorshift(z, 33) * INV_M1;
        return unxorshift(z, 33);
    }

    /** ThreadLocalRandom.mix32. */
    static int murmur32(long z) {
        z = (z ^ (z >>> 33)) * M1;
        return (int) (((z ^ (z >>> 33)) * M2) >>> 32);
    }

    /** SplittableRandom.mix64 (Stafford variant 13). */
    static long stafford64(long z) {
        z = (z ^ (z >>> 30)) * S1;
        z = (z ^ (z >>> 27)) * S2;
        return z ^ (z >>> 31);
    }

    static long unstafford64(long z) {
        z = unxorshift(z, 31) * INV_S2;
        z = unxorshift(z, 27) * INV_S1;
        return unxorshift(z, 30);
    }

    /** Pairs of consecutive seeds whose difference is the most frequent difference (the gamma). */
    private static Row gammaRow(String generator, String layout, long[] seeds, String where) {
        Map<Long, Integer> count = new HashMap<>();
        int best = 0;
        for (int i = 0; i + 1 < seeds.length; i++) {
            best = Math.max(best, count.merge(seeds[i + 1] - seeds[i], 1, Integer::sum));
        }
        // a difference seen only once is no evidence: with gamma unknown every difference is "the most frequent" once
        return new Row(generator, layout, where, Math.max(0, seeds.length - 1), best > 1 ? best : 0);
    }

    /** ThreadLocalRandom 32-bit outputs: search the seed from o[0..2], then count how many later outputs it predicts. */
    private static Row tlr32Row(String layout, int[] o, long g1, long g2) {
        int a = o[0], b = o[1], c = o[2];
        long[] gammaFound = new long[1];
        AtomicLong found = new AtomicLong();
        boolean hit = IntStream.range(0, 1 << 16).parallel().anyMatch(hi -> {
            long base = ((a & 0xffffffffL) << 32) | ((long) hi << 16);
            for (int lo = 0; lo < 65536; lo++) {
                long z = unxorshift((base | lo) * INV_M2, 33) * INV_M1;
                z = z ^ (z >>> 33);
                int next = murmur32(z + g1);
                if (next == b && murmur32(z + 2 * g1) == c) {
                    found.set(z);
                    gammaFound[0] = g1;
                    return true;
                }
                if (murmur32(z + g2) == b && murmur32(z + 2 * g2) == c) {
                    found.set(z);
                    gammaFound[0] = g2;
                    return true;
                }
            }
            return false;
        });
        int matches = 0;
        if (hit) {
            long z = found.get();
            for (int i = 1; i < o.length; i++) {
                z += gammaFound[0];
                if (murmur32(z) == o[i]) {
                    matches++;
                }
            }
        }
        return new Row("ThreadLocalRandom", layout, offset(0), o.length - 1, matches);
    }

    // ---------------------------------------------------------------- driver

    /** Pairs tested per layout and offset; enough for a clear verdict and keeps the check fast. */
    private static final int MAX_PAIRS = 400;
    /** Fresh instances started for the seed-entropy check. */
    static final int STARTS = 300;

    /** The low len bytes of v, big-endian (most significant first). */
    private static byte[] bytes(BigInteger v, int len) {
        byte[] a = v.toByteArray();
        byte[] out = new byte[len];
        int n = Math.min(len, a.length);
        System.arraycopy(a, a.length - n, out, len - n, n);
        return out;
    }

    private static int int32(byte[] b, int i, boolean littleEndian) {
        int x = ((b[i] & 0xff) << 24) | ((b[i + 1] & 0xff) << 16) | ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
        return littleEndian ? Integer.reverseBytes(x) : x;
    }

    private static long int64(byte[] b, int i) {
        return ((long) int32(b, i, false) << 32) | (int32(b, i + 4, false) & 0xffffffffL);
    }

    private static String offset(int s) {
        return I18n.t("from byte " + s, "自第 " + s + " byte");
    }

    /**
     * @param positions the claimed random field (MSB first); the value is read as bytes up to its top bit, and
     *                  outputs are searched at every byte offset, so the field need not be aligned
     * @param fresh     creates a new, independent instance of the generator (class reloaded), or null to skip
     *                  the restart checks
     */
    static Result run(RndGenerator gen, OutputFormat fmt, int[] positions, int n, Supplier<RndGenerator> fresh) {
        Result r = new Result();
        List<BigInteger> firsts = new ArrayList<>();
        if (fresh != null) {
            r.restart = restart(fresh, n);
            firsts = starts(r, fresh, fmt, positions.length);
        }
        int len = positions.length == 0 ? 0 : (positions[0] + 8) / 8;
        if (len < 4) {
            r.skipReason = I18n.t("the random field is shorter than 32 bits", "亂數欄位短於 32 bits");
            clockSearch(r, fresh, firsts);
            sha1prngSearch(r, fresh, firsts);
            return r;
        }
        List<byte[]> vals = new ArrayList<>();
        for (int i = 0; i < n * 3 && vals.size() < n; i++) {
            try {
                BigInteger v = fmt.parse(gen.genRandom());
                if (v.signum() >= 0) {
                    vals.add(bytes(v, len));
                }
            } catch (Exception e) {
                // exceptions and malformed values are reported by part 1
            }
        }
        r.values = vals.size();
        if (vals.size() < MIN_PAIRS + 1) {
            r.skipReason = I18n.t("too few usable values", "可用的值太少");
            clockSearch(r, fresh, firsts);
            sha1prngSearch(r, fresh, firsts);
            return r;
        }
        r.tested = true;

        // java.util.Random: consecutive 32-bit outputs at every byte offset (0..3), both byte orders
        for (boolean nb : new boolean[] {true, false}) {
            Row best = null;
            for (int s = 0; s < 4 && s + 4 <= len; s++) {
                int pairs = 0, matches = 0;
                for (byte[] b : vals) {
                    for (int i = s; i + 8 <= len && pairs < MAX_PAIRS; i += 4) {
                        pairs++;
                        if (pair(int32(b, i, nb), int32(b, i + 4, nb), nb)) {
                            matches++;
                        }
                    }
                }
                // values holding a single output: pair the output of one value with that of the next
                if (pairs == 0) {
                    for (int v = 0; v + 1 < vals.size() && pairs < MAX_PAIRS; v++) {
                        pairs++;
                        if (pair(int32(vals.get(v), s, nb), int32(vals.get(v + 1), s, nb), nb)) {
                            matches++;
                        }
                    }
                }
                Row row = new Row("java.util.Random", nb ? "nextBytes" : "nextInt / nextLong", offset(s), pairs, matches);
                if (best == null || (long) row.matches() * best.pairs() > (long) best.matches() * row.pairs()) {
                    best = row;
                }
            }
            r.rows.add(best);
        }

        // SplitMix64 family, 64-bit outputs at every byte offset (0..7): consecutive seeds differ by gamma
        if (len >= 8) {
            Row[] best = new Row[3];
            for (int s = 0; s < 8 && s + 8 <= len; s++) {
                List<Long> t = new ArrayList<>(), sb = new ArrayList<>(), sl = new ArrayList<>();
                for (byte[] b : vals) {
                    for (int i = s; i + 8 <= len && t.size() <= MAX_PAIRS; i += 8) {
                        long v = int64(b, i);
                        t.add(unmurmur64(v));
                        sb.add(unstafford64(v));
                        sl.add(unstafford64(Long.reverseBytes(v)));
                    }
                }
                Row[] rows = {
                    gammaRow("ThreadLocalRandom", "nextLong", toArray(t), offset(s)),
                    gammaRow("SplittableRandom", "nextLong", toArray(sb), offset(s)),
                    gammaRow("SplittableRandom", "nextBytes", toArray(sl), offset(s)),
                };
                for (int k = 0; k < 3; k++) {
                    if (best[k] == null || rows[k].matches() > best[k].matches()) {
                        best[k] = rows[k];
                    }
                }
            }
            for (Row row : best) {
                r.rows.add(row);
            }
        }

        // ThreadLocalRandom 32-bit outputs from byte 0 (nextBytes uses nextInt; 2^32 search each)
        int per = len / 4;
        int[] be = new int[Math.min(vals.size() * per, 2 * MAX_PAIRS)], le = new int[be.length];
        for (int k = 0; k < be.length; k++) {
            be[k] = int32(vals.get(k / per), 4 * (k % per), false);
            le[k] = Integer.reverseBytes(be[k]);
        }
        if (be.length >= 3) {
            long perThread = GOLDEN_GAMMA + (threadId() << 1);
            r.rows.add(tlr32Row("nextBytes", le, perThread, GOLDEN_GAMMA));
            r.rows.add(tlr32Row("nextInt", be, perThread, GOLDEN_GAMMA));
        }

        // the clock seed search (a few seconds), then the exhaustive searches, only when nothing was found yet
        clockSearch(r, fresh, firsts);
        sha1prngSearch(r, fresh, firsts);
        // MD5 of a decimal number below 2^31 (2^31 digests)
        if (seedSearch && r.md5Skip == null) {
            if (len < 8) {
                r.md5Skip = I18n.t("the random field is shorter than 64 bits", "亂數欄位短於 64 bits");
            } else if (r.detected()) {
                r.md5Skip = I18n.t("not needed, already predictable", "不需要，已可被預測");
            } else {
                List<byte[]> v = vals.subList(0, Math.min(vals.size(), MAX_PAIRS));
                r.md5 = SeedSearch.md5Decimal(v);
                for (String alg : SeedSearch.OTHER_HASHES) {
                    if (r.detected()) {
                        break;
                    }
                    r.otherHashes.add(SeedSearch.hashDecimal(v, alg));
                }
            }
        }
        return r;
    }

    /** False skips the two exhaustive seed searches (about 1.5 minutes in all on 8 cores). */
    static boolean seedSearch = true;

    /** The clock read around each start, as a seed or hash input, against the first value of that start. */
    private static void clockSearch(Result r, Supplier<RndGenerator> fresh, List<BigInteger> firsts) {
        if (!seedSearch) {
            r.clockSkip = I18n.t("turned off (--no-seed-search)", "已關閉（--no-seed-search）");
        } else if (fresh == null || firsts.size() < 2) {
            r.clockSkip = I18n.t("the generator cannot be started again", "受測程式無法重新啟動");
        } else if (r.detected()) {
            r.clockSkip = I18n.t("not needed, already predictable", "不需要，已可被預測");
        } else {
            int bits = firsts.stream().mapToInt(BigInteger::bitLength).max().orElse(0);
            if (bits < 63) {
                r.clockSkip = I18n.t("the value is shorter than 63 bits", "回傳值短於 63 bits");
                return;
            }
            int flen = (bits + 7) / 8;
            List<byte[]> fb = new ArrayList<>();
            for (BigInteger v : firsts) {
                fb.add(SeedSearch.bytes(v, flen));
            }
            r.clock = ClockSeedSearch.search(fb, r.windows);
            if (r.clock != null && r.clock.compared() == 0) {
                r.clock = null;
                r.clockSkip = I18n.t("every start took longer than 8 ms", "每次啟動都超過 8 ms");
            }
        }
    }

    /** SHA1PRNG seeded with a number: 2^31 + 2^24 seeds against the first value of each start. */
    private static void sha1prngSearch(Result r, Supplier<RndGenerator> fresh, List<BigInteger> firsts) {
        if (!seedSearch) {
            r.sha1prngSkip = r.md5Skip = I18n.t("turned off (--no-seed-search)", "已關閉（--no-seed-search）");
        } else if (fresh == null || firsts.size() < 2) {
            r.sha1prngSkip = I18n.t("the generator cannot be started again", "受測程式無法重新啟動");
        } else if (r.detected()) {
            r.sha1prngSkip = I18n.t("not needed, already predictable", "不需要，已可被預測");
        } else {
            int bits = firsts.stream().mapToInt(BigInteger::bitLength).max().orElse(0);
            if (bits < 63) {
                r.sha1prngSkip = I18n.t("the value is shorter than 63 bits", "回傳值短於 63 bits");
            } else {
                int flen = (bits + 7) / 8;
                List<byte[]> fb = new ArrayList<>();
                for (BigInteger v : firsts) {
                    fb.add(SeedSearch.bytes(v, flen));
                }
                r.sha1prng = SeedSearch.sha1prng(fb, r.seedFrom, r.seedTo);
            }
        }
    }

    /** Thread.threadId() exists only from JDK 19; getId() returns the same value and runs on JDK 17. */
    @SuppressWarnings("deprecation")
    private static long threadId() {
        return Thread.currentThread().getId();
    }

    private static long[] toArray(List<Long> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = l.get(i);
        }
        return a;
    }

    /** Takes n values from each of two fresh instances and counts positions where they are equal. */
    private static Row restart(Supplier<RndGenerator> fresh, int n) {
        int pairs = 0, same = 0;
        try {
            RndGenerator g1 = fresh.get(), g2 = fresh.get();
            for (int i = 0; i < n; i++) {
                String a, b;
                try {
                    a = g1.genRandom();
                    b = g2.genRandom();
                } catch (Exception e) {
                    continue;
                }
                pairs++;
                if (a != null && a.equals(b)) {
                    same++;
                }
            }
        } catch (RuntimeException e) {
            return null;
        }
        return new Row(I18n.t("restart", "重新啟動"), "", "", pairs, same);
    }

    /**
     * Starts STARTS fresh instances one after another and takes the first value of each. A seed with little
     * entropy (the clock in milliseconds, a process id, a small counter) makes different starts produce the
     * same value; a good generator repeats a value only by chance (birthday bound over the field size).
     */
    private static List<BigInteger> starts(Result r, Supplier<RndGenerator> fresh, OutputFormat fmt, int fieldBits) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<BigInteger> firsts = new ArrayList<>();
        int count = 0, dups = 0;
        // a seed taken from the clock lies between these two times (plus whatever is added to it)
        r.seedFrom = System.currentTimeMillis() - 60_000;
        try {
            for (int i = 0; i < STARTS; i++) {
                String v;
                long ms0 = System.currentTimeMillis(), ns0 = System.nanoTime();
                try {
                    v = fresh.get().genRandom();
                } catch (Exception e) {
                    continue;
                }
                long ns1 = System.nanoTime(), ms1 = System.currentTimeMillis();
                count++;
                if (!seen.add(v)) {
                    dups++;
                }
                try {
                    BigInteger b = fmt.parse(v);
                    if (b.signum() >= 0) {
                        firsts.add(b);
                        r.windows.add(new ClockSeedSearch.Window(ms0, ms1, ns0, ns1));
                    }
                } catch (Exception e) {
                    // malformed values are reported by part 1
                }
            }
        } catch (RuntimeException e) {
            r.windows.clear();
            return new ArrayList<>();
        }
        r.seedTo = System.currentTimeMillis() + 1_000 + SeedSearch.HASH_RANGE;
        r.starts = count;
        r.startDups = dups;
        r.startExpected = (double) count * (count - 1) / 2 / Math.pow(2, Math.max(1, fieldBits));
        return firsts;
    }

    static void print(Result r, PrintStream out) {
        out.println(I18n.t("Additional checks: is the output predictable? (not part of SP 800-22)",
                "附加檢查：輸出是否可被預測（不屬於 SP 800-22）"));
        if (r.restart != null) {
            out.println(I18n.t("  Restart : the generator is loaded twice from scratch (static fields start over) and the first",
                    "  重新啟動：把受測程式從頭載入兩次（static 欄位重新初始化），比較兩者的前 "));
            out.printf(Locale.ROOT, I18n.t("            %,d values are compared; same values mean a fixed seed, or a counter or clock that%n",
                    "          %,d 個值；相同代表種子固定，或計數器、時間從同一個值開始。%n"), r.restart.pairs());
            if (!I18n.zh) {
                out.println("            starts from the same value.");
            }
            out.printf(Locale.ROOT, I18n.t("            identical %,d / %,d%s%n", "          相同 %,d / %,d%s%n"),
                    r.restart.matches(), r.restart.pairs(), r.restart.detected() ? I18n.t("  <- same values after a restart", "  <- 重新啟動後相同") : "");
        }
        if (r.starts > 0) {
            out.printf(Locale.ROOT, I18n.t("  Seed    : %,d starts one after another (class reloaded each time), first value of each;%n",
                    "  種子熵 : 連續從頭啟動 %,d 次（每次重新載入），各取第一個值；%n"), r.starts);
            out.println(I18n.t("            a seed from the clock or another small source makes different starts repeat a value.",
                    "          種子取自時間等範圍小的來源時，不同次啟動會產生相同的值。"));
            out.printf(Locale.ROOT, I18n.t("            repeated %,d (expected by chance %.2g)%s%n", "          重複 %,d 次（偶然重複的期望值 %.2g）%s%n"),
                    r.startDups, r.startExpected, r.startsDetected() ? I18n.t("  <- low-entropy seed", "  <- 種子熵不足") : "");
        }
        out.println(I18n.t("  Known generators: the value is cut into 32/64-bit outputs at every byte offset, in the orders",
                "  已知產生器：把回傳值從每個 byte 位置起切成 32/64-bit 片段（依各產生器的輸出順序），"));
        out.println(I18n.t("            each generator produces them, and its internal state is reconstructed to predict the next output.",
                "          試著還原內部狀態，看能否預測下一個輸出；每種切法列出最可疑的位置。"));
        out.println(I18n.t("            java.util.Random: 2^16 states per pair (chance match 1 in 65,536).",
                "          java.util.Random：每對試 2^16 種狀態（偶然算中機率 1/65,536）。"));
        out.println(I18n.t("            ThreadLocalRandom / SplittableRandom: the 64-bit mix is inverted; consecutive seeds must",
                "          ThreadLocalRandom / SplittableRandom：反推 64-bit 混合函數，相鄰種子差值固定（gamma）"));
        out.println(I18n.t("            differ by a constant gamma (32-bit outputs: 2^32 candidate seeds searched).",
                "          即可預測（32-bit 輸出則搜尋 2^32 種候選種子）。"));
        if (!r.tested) {
            out.println(I18n.t("  Known generators skipped: ", "  已知產生器檢查略過：") + r.skipReason);
        } else {
            out.printf(Locale.ROOT, I18n.t("  Values : %,d consecutive values%n", "  樣本 : 連續 %,d 個回傳值%n"), r.values);
            for (Row row : r.rows) {
                out.printf(Locale.ROOT, I18n.t("    %-18s %-19s %-12s predictable %,d / %,d%s%n", "    %-18s %-19s %-12s 可預測 %,d / %,d%s%n"),
                        row.generator(), row.layout(), row.where(), row.matches(), row.pairs(),
                        row.detected() ? "  <- " + row.generator() : "");
            }
        }
        out.println(I18n.t("  Clock seed search: the clock read while each start ran (ms, s, us, nanoTime; as a number, decimal",
                "  時鐘種子搜尋：每次啟動期間的時鐘讀數（毫秒、秒、微秒、nanoTime；數字、十進位文字或"));
        out.println(I18n.t("            text or yyyyMMddHHmmss[SSS]) is tried as the SHA1PRNG seed and as MD5/SHA-1/SHA-256 input,",
                "          yyyyMMddHHmmss[SSS]）逐一當成 SHA1PRNG 種子或 MD5／SHA-1／SHA-256 的輸入，"));
        out.println(I18n.t("            against the first value of that start (the 8 starts with the narrowest windows).",
                "          比對該次啟動的第一個值（取時間範圍最窄的 8 次啟動）。"));
        printSearch(out, r.clock, r.clockSkip, I18n.t("starts explained", "次啟動可由時鐘算出"),
                r.clock == null ? "" : I18n.t("  e.g. ", "  例：") + r.clock.layout());
        out.println(I18n.t("  SHA1PRNG seed search: every seed in [start time, start time + 2^31) and below 2^24 is tried",
                "  SHA1PRNG 種子搜尋：試遍 [啟動時間, 啟動時間 + 2^31) 與 2^24 以下的每個種子"));
        out.println(I18n.t("            (setSeed(number) before first use, e.g. EJBCA before 2016: clock + hashCode); its first",
                "          （第一次取值前 setSeed(數字)，例如 2016 年前的 EJBCA：時間 + hashCode），"));
        out.println(I18n.t("            output is compared with the first value of each start above.",
                "          比對上面每次啟動的第一個值。"));
        printSearch(out, r.sha1prng, r.sha1prngSkip, I18n.t("starts explained", "次啟動可由種子算出"),
                r.sha1prng == null ? "" : I18n.t("  e.g. seed ", "  例：種子 ") + r.sha1prng.example()
                        + (r.sha1prng.example() >= r.seedFrom ? I18n.t(" = start time + ", " = 啟動時間 + ") + (r.sha1prng.example() - r.seedFrom - 60_000) + " ms" : "")
                        + ", " + r.sha1prng.layout());
        out.println(I18n.t("  MD5 search: MD5 of the decimal text of every number below 2^31, compared with the low 64 bits",
                "  MD5 搜尋：對 2^31 以下每個數字的十進位文字取 MD5，比對連續回傳值的低 64 bits"));
        out.println(I18n.t("            of consecutive values (e.g. SHECA: MD5 of a counter).", "          （例如 SHECA：對計數器取 MD5）。"));
        printSearch(out, r.md5, r.md5Skip, I18n.t("values explained", "個值可由數字算出"),
                r.md5 == null ? "" : I18n.t("  e.g. number ", "  例：數字 ") + r.md5.example() + ", " + r.md5.layout());
        out.println(I18n.t("  SHA-1 / SHA-256 search: the same with SHA-1 and SHA-256 (whole digest or cut to 8..32 bytes),",
                "  SHA-1 / SHA-256 搜尋：同上，改用 SHA-1 與 SHA-256（完整摘要或截成 8..32 bytes），"));
        out.println(I18n.t("            run when MD5 explains nothing.", "          MD5 沒有算中時才執行。"));
        if (r.otherHashes.isEmpty()) {
            printSearch(out, null, r.md5Skip != null ? r.md5Skip : r.md5 != null && Result.hit(r.md5)
                    ? I18n.t("not needed, already predictable", "不需要，已可被預測") : null, "", "");
        }
        for (SeedSearch.Hit h : r.otherHashes) {
            printSearch(out, h, null, (h == null ? "" : h.layout().split(",")[0] + " ") + I18n.t("values explained", "個值可由數字算出"),
                    h == null ? "" : I18n.t("  e.g. number ", "  例：數字 ") + h.example() + ", " + h.layout());
        }
        out.println(I18n.t("  Result : ", "  結果 : ") + (r.detected()
                ? I18n.t("FAIL. Predictable: ", "不通過。可被預測：") + r.found()
                        + I18n.t(". It does not come from a properly seeded CSPRNG.", "。不是來自正確取種子的密碼學安全亂數產生器（CSPRNG）。")
                : I18n.t("not detected (covers java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based seeds,",
                        "未偵測到（只涵蓋 java.util.Random、ThreadLocalRandom、SplittableRandom、種子固定與取自時間、")
                        + I18n.t(" a seed or hash input read from the clock at start-up,", "啟動時讀取時鐘當種子或雜湊輸入、")
                        + I18n.t(" SHA1PRNG seeded with a small number and MD5/SHA-1/SHA-256 of a number below 2^31 only;",
                                "以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5／SHA-1／SHA-256；")
                        + I18n.t(" other non-cryptographic generators may still go unnoticed).", "其他非密碼學亂數產生器仍可能無法發現）。")));
        out.println();
    }

    private static void printSearch(PrintStream out, SeedSearch.Hit h, String skip, String what, String example) {
        if (h == null) {
            out.println(I18n.t("            skipped: ", "          略過：") + (skip == null ? I18n.t("no usable values", "沒有可用的值") : skip));
            return;
        }
        out.printf(Locale.ROOT, I18n.t("            ", "          ") + "%,d / %,d %s%s%n", h.matched(), h.compared(), what,
                Result.hit(h) ? example + "  <- " + I18n.t("predictable", "可被預測") : "");
    }
}
