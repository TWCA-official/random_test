package rndtest;

import java.nio.charset.StandardCharsets;
import java.security.DigestException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/**
 * Clock seed search: a seed, or the input of a hash, taken from the clock while the generator starts.
 *
 * BJCA (Bugzilla 2096163) and SECOM (Bugzilla 2096366) seeded SHA1PRNG with a value derived from the
 * start-up time, without saying how; EJBCA before 2016 used clock + hash code (searched by SeedSearch).
 * NIST SP 800-90A Rev. 1 allows a timestamp only as a nonce (8.6.7); the entropy input must carry at least
 * the security strength (8.6.3) and come from an approved randomness source (8.6.5).
 *
 * The tool runs every start itself, so it knows the clock to within a few milliseconds: before each fresh
 * instance is created and after its first value is returned, System.currentTimeMillis() and
 * System.nanoTime() are read. Every clock reading in that window is tried, in milliseconds, seconds,
 * microseconds and nanoTime, written as a number (8 bytes, low byte first as setSeed(long) does, or high
 * byte first), as decimal text, and (milliseconds and seconds) as yyyyMMddHHmmss[SSS] in the local time zone
 * and in UTC. Each is fed to SHA1PRNG (setSeed before first use) and to MD5, SHA-1 and SHA-256, and the
 * output is compared with the first value of the start (as is, top bit cleared, abs() of a signed number,
 * after a fixed prefix, or the value's low 64 bits at the end of a digest cut to 8..32 bytes).
 * Two starts explained make a FAIL: a chance match is below 1e-9 over the whole search.
 */
final class ClockSeedSearch {
    private ClockSeedSearch() {}

    /** Clock readings around one start: before the instance is created, after its first value. */
    record Window(long ms0, long ms1, long ns0, long ns1) {}

    /** Starts whose nanoTime window is wider than this (8.4 ms) are not searched. */
    static final long MAX_NS = 1L << 23;
    /** At most this many starts (the narrowest windows) are searched; two explained are enough. */
    static final int MAX_STARTS = 8;
    private static final long M63 = Long.MAX_VALUE;
    private static final DateTimeFormatter F17 = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final DateTimeFormatter F14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId[] ZONES = ZoneId.systemDefault().normalized().equals(ZoneOffset.UTC)
            ? new ZoneId[] {ZoneOffset.UTC} : new ZoneId[] {ZoneId.systemDefault(), ZoneOffset.UTC};

    enum Clock {
        MS("currentTimeMillis()", "currentTimeMillis()", " ms"),
        SEC("seconds (currentTimeMillis() / 1000)", "秒（currentTimeMillis() / 1000）", " s"),
        US("microseconds (Instant)", "微秒（Instant）", " us"),
        NS("nanoTime()", "nanoTime()", " ns");

        final String en, zh, unit;

        Clock(String en, String zh, String unit) {
            this.en = en;
            this.zh = zh;
            this.unit = unit;
        }

        String label() {
            return I18n.t(en, zh);
        }
    }

    /** Per-thread digests and buffers. */
    private static final class Hasher {
        final MessageDigest sha1, md5, sha256;
        final byte[] state = new byte[20], out20 = new byte[20], out16 = new byte[16], out32 = new byte[32];
        final byte[] le = new byte[8], be = new byte[8];

        Hasher() {
            try {
                sha1 = MessageDigest.getInstance("SHA-1");
                md5 = MessageDigest.getInstance("MD5");
                sha256 = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        /** The first 20 output bytes of SHA1PRNG after setSeed(seed bytes) before first use: SHA1(SHA1(seed)). */
        byte[] sha1prng(byte[] seed) {
            try {
                sha1.update(seed);
                sha1.digest(state, 0, 20);
                sha1.update(state);
                sha1.digest(out20, 0, 20);
            } catch (DigestException e) {
                throw new IllegalStateException(e);
            }
            return out20;
        }

        byte[] hash(MessageDigest md, byte[] in, byte[] out) {
            md.update(in);
            try {
                md.digest(out, 0, out.length);
            } catch (DigestException e) {
                throw new IllegalStateException(e);
            }
            return out;
        }
    }

    /** SHA1PRNG's first 20 output bytes after setSeed(seed bytes); SelfTest compares it with SecureRandom. */
    static byte[] sha1prngFirst(byte[] seed) {
        return new Hasher().sha1prng(seed).clone();
    }

    /** A hit: which clock, how it was written, what it was fed to, the layout, and the clock reading. */
    private record Found(Clock clock, String input, String model, String layout, long reading) {}

    /**
     * Searches the clock windows of the starts. firsts and windows are aligned (one per start); firsts holds
     * the first value of each start as len bytes, most significant first. Returns null when nothing can be
     * searched (fewer than two values of 64 bits or more), a Hit with compared = 0 when no window is narrow
     * enough.
     */
    static SeedSearch.Hit search(List<byte[]> firsts, List<Window> windows) {
        if (firsts.size() < 2 || firsts.get(0).length < 8) {
            return null;
        }
        List<Integer> order = new ArrayList<>(IntStream.range(0, firsts.size())
                .filter(i -> windows.get(i).ns1() - windows.get(i).ns0() <= MAX_NS).boxed().toList());
        order.sort(Comparator.comparingLong(i -> windows.get(i).ns1() - windows.get(i).ns0()));
        if (order.size() < 2) {
            return new SeedSearch.Hit(0, 0, -1, "");
        }
        List<Integer> chosen = order.subList(0, Math.min(MAX_STARTS, order.size()));
        int matched = 0, compared = 0;
        Found first = null;
        Window firstWindow = null;
        for (int i : chosen) {
            compared++;
            Found f = searchStart(firsts.get(i), windows.get(i));
            if (f != null) {
                matched++;
                if (first == null) {
                    first = f;
                    firstWindow = windows.get(i);
                }
                if (matched >= 2) {
                    break;
                }
            }
        }
        if (first == null) {
            return new SeedSearch.Hit(compared, 0, -1, "");
        }
        long offset = first.reading() - base(first.clock(), firstWindow);
        String layout = first.clock().label() + ", " + first.input() + " -> " + first.model() + ", " + first.layout()
                + I18n.t(", read " + offset + first.clock().unit + " after the start began",
                        "，讀取時間在啟動開始後 " + offset + first.clock().unit);
        return new SeedSearch.Hit(compared, matched, first.reading(), layout);
    }

    private static long base(Clock c, Window w) {
        return switch (c) {
            case MS -> w.ms0();
            case SEC -> Math.floorDiv(w.ms0(), 1000);
            case US -> w.ms0() * 1000;
            case NS -> w.ns0();
        };
    }

    /** Every reading of every clock in the window of one start; the first explanation found, or null. */
    private static Found searchStart(byte[] b, Window w) {
        for (Clock c : Clock.values()) {
            long from, to;
            switch (c) {
                case MS -> { from = w.ms0() - 1; to = w.ms1() + 1; }
                case SEC -> { from = Math.floorDiv(w.ms0(), 1000) - 1; to = Math.floorDiv(w.ms1(), 1000) + 1; }
                case US -> { from = w.ms0() * 1000 - 1000; to = w.ms1() * 1000 + 2000; }
                default -> { from = w.ns0() - 1000; to = w.ns1() + 1000; }
            }
            final long lo = from, hi = to;
            final long chunk = 1L << 13;
            AtomicReference<Found> hit = new AtomicReference<>();
            LongStream.range(0, (hi - lo) / chunk + 1).parallel().forEach(ci -> {
                if (hit.get() != null) {
                    return;
                }
                Hasher h = new Hasher();
                long end = Math.min(hi + 1, lo + (ci + 1) * chunk);
                for (long x = lo + ci * chunk; x < end && hit.get() == null; x++) {
                    Found f = tryReading(h, b, c, x);
                    if (f != null) {
                        hit.compareAndSet(null, f);
                    }
                }
            });
            if (hit.get() != null) {
                return hit.get();
            }
        }
        return null;
    }

    /** The ways a clock reading x is written before it is used as a seed or hashed. */
    private static List<String[]> texts(Clock c, long x) {
        List<String[]> t = new ArrayList<>(5);
        t.add(new String[] {Long.toString(x), I18n.t("decimal text", "十進位文字")});
        if (c == Clock.MS || c == Clock.SEC) {
            Instant at = c == Clock.MS ? Instant.ofEpochMilli(x) : Instant.ofEpochSecond(x);
            for (ZoneId z : ZONES) {
                String zone = z.equals(ZoneOffset.UTC) ? "UTC" : I18n.t("local time", "本地時間");
                if (c == Clock.MS) {
                    t.add(new String[] {F17.format(at.atZone(z)), "yyyyMMddHHmmssSSS (" + zone + ")"});
                }
                t.add(new String[] {F14.format(at.atZone(z)), "yyyyMMddHHmmss (" + zone + ")"});
            }
        }
        return t;
    }

    private static Found tryReading(Hasher h, byte[] b, Clock c, long x) {
        for (int i = 0; i < 8; i++) {
            h.le[i] = (byte) (x >>> (8 * i));
            h.be[7 - i] = (byte) (x >>> (8 * i));
        }
        String l;
        if ((l = match(b, h.sha1prng(h.le))) != null) {
            return new Found(c, I18n.t("setSeed(long)", "setSeed(long)"), "SHA1PRNG", l, x);
        }
        if ((l = match(b, h.sha1prng(h.be))) != null) {
            return new Found(c, I18n.t("8 bytes, high byte first", "8 bytes，高位在前"), "SHA1PRNG setSeed(byte[])", l, x);
        }
        String[] algs = {"MD5", "SHA-1", "SHA-256"};
        MessageDigest[] mds = {h.md5, h.sha1, h.sha256};
        byte[][] outs = {h.out16, h.out20, h.out32};
        for (int a = 0; a < 3; a++) {
            if ((l = match(b, h.hash(mds[a], h.be, outs[a]))) != null) {
                return new Found(c, I18n.t("8 bytes, high byte first", "8 bytes，高位在前"), algs[a], l, x);
            }
        }
        for (String[] t : texts(c, x)) {
            byte[] in = t[0].getBytes(StandardCharsets.US_ASCII);
            if ((l = match(b, h.sha1prng(in))) != null) {
                return new Found(c, t[1], "SHA1PRNG setSeed(byte[])", l, x);
            }
            for (int a = 0; a < 3; a++) {
                if ((l = match(b, h.hash(mds[a], in, outs[a]))) != null) {
                    return new Found(c, t[1], algs[a], l, x);
                }
            }
        }
        return null;
    }

    /**
     * How the value b (most significant byte first) holds the output o, or null: its first 8 bytes as is, with
     * the top bit cleared or as abs() of a signed number; o's first 8 bytes after a fixed prefix of b; or b's
     * low 64 bits at the end of o cut to 8, 16, 20, 24 or 32 bytes (a digest whose first byte was changed).
     */
    static String match(byte[] b, byte[] o) {
        long y = int64(o, 0);
        long v = int64(b, 0);
        if (v == y) {
            return I18n.t("as is", "原樣");
        }
        if (v >= 0 && v == (y & M63)) {
            return I18n.t("top bit cleared", "最高位元清除");
        }
        if (v >= 0 && (v == (~y & M63) || v == (-y & M63))) {
            return I18n.t("abs() of a signed number", "有號數取 abs()");
        }
        for (int p = 1; p + 8 <= b.length; p++) {
            if (int64(b, p) == y) {
                return I18n.t("after a " + p + "-byte prefix", "前面有 " + p + " byte 前綴");
            }
        }
        long low = int64(b, b.length - 8);
        for (int t : new int[] {8, 16, 20, 24, 32}) {
            if (t <= o.length && t > 8 && int64(o, t - 8) == low) {
                return t == o.length ? I18n.t("low 64 bits = end of the output", "低 64 bits = 輸出的結尾")
                        : I18n.t("low 64 bits = end of the output cut to " + t + " bytes", "低 64 bits = 輸出截成 " + t + " bytes 的結尾");
            }
        }
        return null;
    }

    private static long int64(byte[] b, int i) {
        long x = 0;
        for (int k = 0; k < 8; k++) {
            x = (x << 8) | (b[i + k] & 0xff);
        }
        return x;
    }
}
