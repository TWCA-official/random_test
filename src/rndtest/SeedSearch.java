package rndtest;

import java.math.BigInteger;
import java.security.DigestException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.stream.LongStream;

/**
 * Exhaustive seed searches for generators whose whole state comes from a small number (Bugzilla 2085752).
 *
 * SHA1PRNG seeded with a number: SecureRandom.getInstance("SHA1PRNG") followed by setSeed(long) before the
 *   first use makes the seed the whole state: state = SHA1(seed as 8 bytes, low byte first), and the first
 *   20 output bytes are SHA1(state). EJBCA before 2016-05-25 (SernoGeneratorRandom) seeded it with
 *   Math.abs(System.currentTimeMillis() + this.hashCode()); the identity hash code is at most 31 bits, so
 *   every start of the process lies in [start time, start time + 2^31). The first value of each fresh start
 *   is compared with the first output of every seed in that range (and of seeds below 2^24: counters,
 *   process ids). The output may be stored as is, with its top bit cleared (new BigInteger(bits, rnd)) or
 *   as the absolute value of a signed number (new BigInteger(bytes).abs()).
 *
 * MD5 of a decimal number: SHECA made CA certificate serials as MD5 of the decimal text of a counter, and
 *   (Bugzilla 2090881) of a 31-bit random number. Every number below 2^31 is hashed and the digest compared
 *   with the low 64 bits of consecutive values (digest bytes 8..15, or bytes 0..7 for a truncated digest).
 *   SHA-1 and SHA-256 of the same numbers are searched the same way (whole digest or cut to 8..32 bytes):
 *   a counter hashed with another algorithm passes every other check.
 *
 * Both searches run on all processors with the JDK's SHA-1 and MD5 (which use the CPU's SHA instructions
 * where present); SelfTest checks the SHA1PRNG model against SecureRandom and the decimal counter.
 */
final class SeedSearch {
    private SeedSearch() {}

    static final long HASH_RANGE = 1L << 31;
    static final long SMALL_SEEDS = 1L << 24;
    static final long MD5_RANGE = 1L << 31;
    private static final long M63 = Long.MAX_VALUE;

    /** A result: how many values were compared, how many were explained, and one example. */
    record Hit(int compared, int matched, long example, String layout) {}

    // ------------------------------------------------------------------ open-addressing set of longs

    private static final class LongSet {
        final long[] keys;
        final boolean[] used;
        final int mask;

        LongSet(int n) {
            int cap = Integer.highestOneBit(Math.max(16, n * 4) - 1) << 1;
            keys = new long[cap];
            used = new boolean[cap];
            mask = cap - 1;
        }

        private static int mix(long k) {
            k ^= k >>> 33;
            k *= 0xff51afd7ed558ccdL;
            return (int) (k ^ (k >>> 29));
        }

        void add(long k) {
            int i = mix(k) & mask;
            while (used[i]) {
                if (keys[i] == k) {
                    return;
                }
                i = (i + 1) & mask;
            }
            used[i] = true;
            keys[i] = k;
        }

        boolean contains(long k) {
            int i = mix(k) & mask;
            while (used[i]) {
                if (keys[i] == k) {
                    return true;
                }
                i = (i + 1) & mask;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ hashing (JDK, uses SHA/MD5 CPU instructions)

    /** One per thread: reusable digests and buffers, so the searches allocate nothing per candidate. */
    static final class Hasher {
        private final MessageDigest sha1, md5;
        private final byte[] in = new byte[8], state = new byte[20], out = new byte[20];

        Hasher() {
            try {
                sha1 = MessageDigest.getInstance("SHA-1");
                md5 = MessageDigest.getInstance("MD5");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        /** First 8 output bytes of SHA1PRNG after setSeed(seed): the top 64 bits of SHA1(SHA1(le64(seed))). */
        long sha1prngFirst(long seed) {
            for (int i = 0; i < 8; i++) {
                in[i] = (byte) (seed >>> (8 * i));
            }
            try {
                sha1.update(in);
                sha1.digest(state, 0, 20);
                sha1.update(state);
                sha1.digest(out, 0, 20);
            } catch (DigestException e) {
                throw new IllegalStateException(e);
            }
            return int64(out, 0);
        }

        /** MD5 of text[0..len) into out[0..16). */
        byte[] md5(byte[] text, int len) {
            md5.update(text, 0, len);
            try {
                md5.digest(out, 0, 16);
            } catch (DigestException e) {
                throw new IllegalStateException(e);
            }
            return out;
        }
    }

    /** SHA1PRNG's first 8 output bytes for one seed; used by SelfTest and to re-check hits. */
    static long sha1prngFirst(long seed) {
        return new Hasher().sha1prngFirst(seed);
    }

    /** MD5 of the decimal text of n (n >= 0), as 16 bytes. */
    static byte[] md5Decimal(long n) {
        byte[] d = Long.toString(n).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        return java.util.Arrays.copyOf(new Hasher().md5(d, d.length), 16);
    }

    // ------------------------------------------------------------------ MD5 written out (faster than MessageDigest here)

    /** MD5 of one padded block w[0..15] (little-endian words); writes A..D to out. RFC 1321, steps unrolled. */
    static void md5Block(int[] w, int[] out) {
        int w0 = w[0], w1 = w[1], w2 = w[2], w3 = w[3], w4 = w[4], w5 = w[5], w6 = w[6], w7 = w[7];
        int w8 = w[8], w9 = w[9], w10 = w[10], w11 = w[11], w12 = w[12], w13 = w[13], w14 = w[14], w15 = w[15];
        int a = 0x67452301, b = 0xefcdab89, c = 0x98badcfe, d = 0x10325476;
        a = ff(a, b, c, d, w0, 7, 0xd76aa478);
        d = ff(d, a, b, c, w1, 12, 0xe8c7b756);
        c = ff(c, d, a, b, w2, 17, 0x242070db);
        b = ff(b, c, d, a, w3, 22, 0xc1bdceee);
        a = ff(a, b, c, d, w4, 7, 0xf57c0faf);
        d = ff(d, a, b, c, w5, 12, 0x4787c62a);
        c = ff(c, d, a, b, w6, 17, 0xa8304613);
        b = ff(b, c, d, a, w7, 22, 0xfd469501);
        a = ff(a, b, c, d, w8, 7, 0x698098d8);
        d = ff(d, a, b, c, w9, 12, 0x8b44f7af);
        c = ff(c, d, a, b, w10, 17, 0xffff5bb1);
        b = ff(b, c, d, a, w11, 22, 0x895cd7be);
        a = ff(a, b, c, d, w12, 7, 0x6b901122);
        d = ff(d, a, b, c, w13, 12, 0xfd987193);
        c = ff(c, d, a, b, w14, 17, 0xa679438e);
        b = ff(b, c, d, a, w15, 22, 0x49b40821);
        a = gg(a, b, c, d, w1, 5, 0xf61e2562);
        d = gg(d, a, b, c, w6, 9, 0xc040b340);
        c = gg(c, d, a, b, w11, 14, 0x265e5a51);
        b = gg(b, c, d, a, w0, 20, 0xe9b6c7aa);
        a = gg(a, b, c, d, w5, 5, 0xd62f105d);
        d = gg(d, a, b, c, w10, 9, 0x02441453);
        c = gg(c, d, a, b, w15, 14, 0xd8a1e681);
        b = gg(b, c, d, a, w4, 20, 0xe7d3fbc8);
        a = gg(a, b, c, d, w9, 5, 0x21e1cde6);
        d = gg(d, a, b, c, w14, 9, 0xc33707d6);
        c = gg(c, d, a, b, w3, 14, 0xf4d50d87);
        b = gg(b, c, d, a, w8, 20, 0x455a14ed);
        a = gg(a, b, c, d, w13, 5, 0xa9e3e905);
        d = gg(d, a, b, c, w2, 9, 0xfcefa3f8);
        c = gg(c, d, a, b, w7, 14, 0x676f02d9);
        b = gg(b, c, d, a, w12, 20, 0x8d2a4c8a);
        a = hh(a, b, c, d, w5, 4, 0xfffa3942);
        d = hh(d, a, b, c, w8, 11, 0x8771f681);
        c = hh(c, d, a, b, w11, 16, 0x6d9d6122);
        b = hh(b, c, d, a, w14, 23, 0xfde5380c);
        a = hh(a, b, c, d, w1, 4, 0xa4beea44);
        d = hh(d, a, b, c, w4, 11, 0x4bdecfa9);
        c = hh(c, d, a, b, w7, 16, 0xf6bb4b60);
        b = hh(b, c, d, a, w10, 23, 0xbebfbc70);
        a = hh(a, b, c, d, w13, 4, 0x289b7ec6);
        d = hh(d, a, b, c, w0, 11, 0xeaa127fa);
        c = hh(c, d, a, b, w3, 16, 0xd4ef3085);
        b = hh(b, c, d, a, w6, 23, 0x04881d05);
        a = hh(a, b, c, d, w9, 4, 0xd9d4d039);
        d = hh(d, a, b, c, w12, 11, 0xe6db99e5);
        c = hh(c, d, a, b, w15, 16, 0x1fa27cf8);
        b = hh(b, c, d, a, w2, 23, 0xc4ac5665);
        a = ii(a, b, c, d, w0, 6, 0xf4292244);
        d = ii(d, a, b, c, w7, 10, 0x432aff97);
        c = ii(c, d, a, b, w14, 15, 0xab9423a7);
        b = ii(b, c, d, a, w5, 21, 0xfc93a039);
        a = ii(a, b, c, d, w12, 6, 0x655b59c3);
        d = ii(d, a, b, c, w3, 10, 0x8f0ccc92);
        c = ii(c, d, a, b, w10, 15, 0xffeff47d);
        b = ii(b, c, d, a, w1, 21, 0x85845dd1);
        a = ii(a, b, c, d, w8, 6, 0x6fa87e4f);
        d = ii(d, a, b, c, w15, 10, 0xfe2ce6e0);
        c = ii(c, d, a, b, w6, 15, 0xa3014314);
        b = ii(b, c, d, a, w13, 21, 0x4e0811a1);
        a = ii(a, b, c, d, w4, 6, 0xf7537e82);
        d = ii(d, a, b, c, w11, 10, 0xbd3af235);
        c = ii(c, d, a, b, w2, 15, 0x2ad7d2bb);
        b = ii(b, c, d, a, w9, 21, 0xeb86d391);
        out[0] = 0x67452301 + a;
        out[1] = 0xefcdab89 + b;
        out[2] = 0x98badcfe + c;
        out[3] = 0x10325476 + d;
    }

    private static int ff(int a, int b, int c, int d, int x, int s, int t) {
        return b + Integer.rotateLeft(a + ((b & c) | (~b & d)) + x + t, s);
    }

    private static int gg(int a, int b, int c, int d, int x, int s, int t) {
        return b + Integer.rotateLeft(a + ((b & d) | (c & ~d)) + x + t, s);
    }

    private static int hh(int a, int b, int c, int d, int x, int s, int t) {
        return b + Integer.rotateLeft(a + (b ^ c ^ d) + x + t, s);
    }

    private static int ii(int a, int b, int c, int d, int x, int s, int t) {
        return b + Integer.rotateLeft(a + (c ^ (b | ~d)) + x + t, s);
    }

    /** Puts a message of at most 55 bytes, MD5 padding and its bit length into w (16 little-endian words). */
    static void fillMd5(int[] w, byte[] msg, int len) {
        java.util.Arrays.fill(w, 0);
        for (int i = 0; i < len; i++) {
            w[i >> 2] |= (msg[i] & 0xff) << (8 * (i & 3));
        }
        w[len >> 2] |= 0x80 << (8 * (len & 3));
        w[14] = len * 8;
    }

    /** MD5 of the decimal text of n with the written-out block; SelfTest compares it with MessageDigest. */
    static byte[] md5DecimalFast(long n) {
        byte[] d = Long.toString(n).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int[] w = new int[16], o = new int[4];
        fillMd5(w, d, d.length);
        md5Block(w, o);
        byte[] r = new byte[16];
        for (int i = 0; i < 16; i++) {
            r[i] = (byte) (o[i / 4] >>> (8 * (i % 4)));
        }
        return r;
    }
    // ------------------------------------------------------------------ searches

    /**
     * SHA1PRNG seeded with a number from [from, to) or below 2^24. firsts holds the first value of each fresh
     * start as len bytes, most significant first.
     */
    static Hit sha1prng(List<byte[]> firsts, long from, long to) {
        if (firsts.size() < 2) {
            return null;
        }
        int len = firsts.get(0).length;
        if (len < 8) {
            return null;
        }
        // offset 0: compared without the top bit (as is, top bit cleared, or abs of a negative number);
        // further offsets (a fixed prefix before the output): all 64 bits as is
        LongSet lead = new LongSet(firsts.size()), inner = new LongSet(firsts.size() * Math.max(1, len - 8));
        for (byte[] b : firsts) {
            lead.add(int64(b, 0) & M63);
            for (int o = 1; o + 8 <= len; o++) {
                inner.add(int64(b, o));
            }
        }
        AtomicLongArray seeds = new AtomicLongArray(firsts.size() + 1);
        AtomicLong found = new AtomicLong();
        long[] ranges = concat(chunks(0, SMALL_SEEDS), chunks(Math.max(SMALL_SEEDS, from), to));
        LongStream.of(ranges).parallel().forEach(start -> {
            long end = Math.min(start + CHUNK, start < SMALL_SEEDS ? SMALL_SEEDS : to);
            Hasher hasher = new Hasher();
            for (long s = start; s < end; s++) {
                long y = hasher.sha1prngFirst(s);
                if (lead.contains(y & M63) || lead.contains(~y & M63) || lead.contains(-y & M63) || inner.contains(y)) {
                    int i = (int) found.getAndIncrement();
                    if (i < seeds.length()) {
                        seeds.set(i, s);
                    }
                }
            }
        });
        // count the starts explained: re-derive each found seed's output and look for it in each first value
        int matched = 0;
        long example = -1;
        String layout = "";
        int n = (int) Math.min(found.get(), seeds.length());
        long[] ys = new long[n];
        Hasher hasher = new Hasher();
        for (int i = 0; i < n; i++) {
            ys[i] = hasher.sha1prngFirst(seeds.get(i));
        }
        for (byte[] b : firsts) {
            for (int i = 0; i < n; i++) {
                long y = ys[i];
                String l = layoutOf(b, y);
                if (l != null) {
                    matched++;
                    if (example < 0) {
                        example = seeds.get(i);
                        layout = l;
                    }
                    break;
                }
            }
        }
        return new Hit(firsts.size(), matched, example, layout);
    }

    private static String layoutOf(byte[] b, long y) {
        long v = int64(b, 0);
        if (v == y) {
            return I18n.t("as is", "原樣");
        }
        if ((v & M63) == (y & M63) && v >= 0) {
            return I18n.t("top bit cleared", "最高位元清除");
        }
        if (v >= 0 && (v == (~y & M63) || v == (-y & M63))) {
            return I18n.t("abs() of a signed number", "有號數取 abs()");
        }
        for (int o = 1; o + 8 <= b.length; o++) {
            if (int64(b, o) == y) {
                return I18n.t("after a " + o + "-byte prefix", "前面有 " + o + " byte 前綴");
            }
        }
        return null;
    }

    /** MD5 of the decimal text of a number below 2^31; vals are consecutive values, len bytes each. */
    static Hit md5Decimal(List<byte[]> vals) {
        if (vals.size() < 2 || vals.get(0).length < 8) {
            return null;
        }
        int len = vals.get(0).length;
        LongSet low = new LongSet(vals.size());
        for (byte[] b : vals) {
            low.add(int64(b, len - 8));
        }
        AtomicLongArray nums = new AtomicLongArray(vals.size() * 2 + 1);
        AtomicLong found = new AtomicLong();
        LongStream.of(chunks(0, MD5_RANGE)).parallel().forEach(start -> {
            long end = Math.min(start + CHUNK, MD5_RANGE);
            int[] w = new int[16];
            int[] o = new int[4];
            byte[] digits = new byte[20];
            int nd = setDigits(digits, start);
            for (long n = start; n < end; n++) {
                fillMd5(w, digits, nd);
                md5Block(w, o);
                long hi = ((long) Integer.reverseBytes(o[0]) << 32) | (Integer.reverseBytes(o[1]) & 0xffffffffL);
                long lo = ((long) Integer.reverseBytes(o[2]) << 32) | (Integer.reverseBytes(o[3]) & 0xffffffffL);
                if (low.contains(lo) || low.contains(hi)) {
                    int i = (int) found.getAndIncrement();
                    if (i < nums.length()) {
                        nums.set(i, n);
                    }
                }
                nd = increment(digits, nd);
            }
        });
        return explain(vals, nums, (int) Math.min(found.get(), nums.length()), "MD5");
    }

    /** Hash algorithms searched after MD5, over the same decimal numbers below 2^31. */
    static final String[] OTHER_HASHES = {"SHA-1", "SHA-256"};

    /**
     * Ends of the 8-byte windows of a digest of dlen bytes that may be the low 64 bits of a value:
     * the digest cut to 8, 16, 20, 24 or 32 bytes, and the whole digest.
     */
    private static int[] windowEnds(int dlen) {
        return java.util.stream.IntStream.concat(
                java.util.stream.IntStream.of(8, 16, 20, 24, 32).filter(t -> t < dlen),
                java.util.stream.IntStream.of(dlen)).toArray();
    }

    private static MessageDigest digest(String alg) {
        try {
            return MessageDigest.getInstance(alg);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The hash of the decimal text of n (n >= 0) with the given algorithm. */
    static byte[] hashOfDecimal(String alg, long n) {
        return digest(alg).digest(Long.toString(n).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    /**
     * SHA-1, SHA-256 (any MessageDigest algorithm) of the decimal text of a number below 2^31, as md5Decimal
     * does for MD5: the low 64 bits of consecutive values are compared with the digest, whole or cut to
     * 8/16/20/24/32 bytes. Uses the JDK's MessageDigest (CPU SHA instructions where present).
     */
    static Hit hashDecimal(List<byte[]> vals, String alg) {
        if (vals.size() < 2 || vals.get(0).length < 8) {
            return null;
        }
        int len = vals.get(0).length;
        LongSet low = new LongSet(vals.size());
        for (byte[] b : vals) {
            low.add(int64(b, len - 8));
        }
        int dlen = digest(alg).getDigestLength();
        int[] ends = windowEnds(dlen);
        AtomicLongArray nums = new AtomicLongArray(vals.size() * 2 + 1);
        AtomicLong found = new AtomicLong();
        LongStream.of(chunks(0, MD5_RANGE)).parallel().forEach(start -> {
            long end = Math.min(start + CHUNK, MD5_RANGE);
            MessageDigest md = digest(alg);
            byte[] digits = new byte[20];
            byte[] d = new byte[dlen];
            int nd = setDigits(digits, start);
            for (long n = start; n < end; n++) {
                md.update(digits, 0, nd);
                try {
                    md.digest(d, 0, dlen);
                } catch (DigestException e) {
                    throw new IllegalStateException(e);
                }
                for (int t : ends) {
                    if (low.contains(int64(d, t - 8))) {
                        int i = (int) found.getAndIncrement();
                        if (i < nums.length()) {
                            nums.set(i, n);
                        }
                        break;
                    }
                }
                nd = increment(digits, nd);
            }
        });
        return explain(vals, nums, (int) Math.min(found.get(), nums.length()), alg);
    }

    /**
     * Counts the values whose low 64 bits come from the hash of one of the n numbers found, and describes
     * the numbers (a counter or scattered) and where the digest was cut.
     */
    private static Hit explain(List<byte[]> vals, AtomicLongArray nums, int n, String alg) {
        int len = vals.get(0).length;
        int dlen = digest(alg).getDigestLength();
        int[] ends = windowEnds(dlen);
        long[][] win = new long[n][ends.length];
        LongSet hits = new LongSet(n * ends.length + 1);
        for (int i = 0; i < n; i++) {
            byte[] d = hashOfDecimal(alg, nums.get(i));
            for (int e = 0; e < ends.length; e++) {
                win[i][e] = int64(d, ends[e] - 8);
                hits.add(win[i][e]);
            }
        }
        long example = -1;
        int cut = dlen;
        long minN = Long.MAX_VALUE, maxN = -1;
        int matched = 0;
        for (byte[] b : vals) {
            long k = int64(b, len - 8);
            if (hits.contains(k)) {
                matched++;
                for (int i = 0; i < n; i++) {
                    for (int e = 0; e < ends.length; e++) {
                        if (win[i][e] == k) {
                            cut = Math.min(cut, ends[e]);
                            if (example < 0) {
                                example = nums.get(i);
                            }
                            minN = Math.min(minN, nums.get(i));
                            maxN = Math.max(maxN, nums.get(i));
                        }
                    }
                }
            }
        }
        String layout = alg;
        if (matched > 0) {
            boolean counter = maxN - minN + 1 <= 2L * matched + 16;
            layout += ", " + (counter ? I18n.t("consecutive numbers (a counter) ", "連續的數字（計數器）")
                    : I18n.t("scattered numbers ", "分散的數字"))
                    + minN + ".." + maxN
                    + (cut < dlen ? I18n.t(", digest truncated to " + cut + " bytes", "，摘要截成 " + cut + " bytes") : "");
        }
        return new Hit(vals.size(), matched, example, layout);
    }

    /** SelfTest: the in-place decimal counter of the MD5 search must spell every number like Long.toString. */
    static boolean decimalCounterOk() {
        for (long start : new long[] {0, 999_990, MD5_RANGE - 100_000}) {
            byte[] d = new byte[20];
            int nd = setDigits(d, start);
            for (long n = start; n < start + 100_000; n++) {
                if (!new String(d, 0, nd, java.nio.charset.StandardCharsets.US_ASCII).equals(Long.toString(n))) {
                    return false;
                }
                nd = increment(d, nd);
            }
        }
        return true;
    }

    private static int setDigits(byte[] d, long n) {
        byte[] s = Long.toString(n).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(s, 0, d, 0, s.length);
        return s.length;
    }

    /** Adds one to the decimal text in d[0..nd); returns the new length. */
    private static int increment(byte[] d, int nd) {
        for (int i = nd - 1; i >= 0; i--) {
            if (d[i] != '9') {
                d[i]++;
                return nd;
            }
            d[i] = '0';
        }
        System.arraycopy(d, 0, d, 1, nd);
        d[0] = '1';
        return nd + 1;
    }

    private static final long CHUNK = 1L << 20;

    /** Chunk starts as an array: an array stream splits evenly across threads (concat/map streams may not). */
    private static long[] chunks(long from, long to) {
        if (to <= from) {
            return new long[0];
        }
        long[] s = new long[(int) ((to - from + CHUNK - 1) / CHUNK)];
        for (int i = 0; i < s.length; i++) {
            s[i] = from + i * CHUNK;
        }
        return s;
    }

    private static long[] concat(long[] a, long[] b) {
        long[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private static long int64(byte[] b, int i) {
        long x = 0;
        for (int k = 0; k < 8; k++) {
            x = (x << 8) | (b[i + k] & 0xff);
        }
        return x;
    }

    /** The low len bytes of v, big-endian. */
    static byte[] bytes(BigInteger v, int len) {
        byte[] a = v.toByteArray();
        byte[] out = new byte[len];
        int n = Math.min(len, a.length);
        System.arraycopy(a, a.length - n, out, len - n, n);
        return out;
    }
}
