package rndtest;

import java.math.BigInteger;
import java.security.SecureRandom;

/**
 * 64-bit random generators, one correct and several deliberately broken. They exist only to prove
 * that the structural analysis detects each kind of entropy loss ("demo" mode) and as built-in
 * targets for "check --generator".
 */
public final class FaultyGenerator implements RndGenerator {
    public enum Fault {
        /** Correct: 8 random bytes read as an unsigned number. */
        GOOD("correct: new BigInteger(1, 8 bytes) -> 64 bits", "正確：new BigInteger(1, 8 bytes) -> 64 bits"),
        /** Only 4 random bytes are used. */
        RAND32("only 4 random bytes used -> 32 bits", "只用了 4 個亂數 byte -> 32 bits"),
        /** Zero bytes are skipped, so every byte is 1..255. */
        NOZERO("random byte is never 0x00 -> about 63.95 bits", "亂數 byte 永遠不是 0x00 -> 約 63.95 bits"),
        /** 4 random bytes are repeated twice. */
        DUP("4 random bytes repeated twice -> 32 bits, yet every bit still looks balanced", "4 個亂數 byte 重複兩次 -> 32 bits，但每個 bit 看起來仍然平衡"),
        /** new BigInteger(bytes).abs(): sign bit is lost. */
        SIGNED_ABS("new BigInteger(bytes).abs(): signed conversion -> 63 bits", "new BigInteger(bytes).abs()：有號轉換 -> 63 bits"),
        /** Reduced modulo a power of ten: the range is not a power of two. */
        MOD10("Math.floorMod(nextLong(), 10^18): range is not a power of two -> top bits biased, about 59.8 bits", "Math.floorMod(nextLong(), 10^18)：值域不是 2 的次方 -> 最高位有偏差，約 59.8 bits"),
        /** java.util.Random.nextBytes: statistically fine but predictable. */
        JRANDOM_BYTES("java.util.Random.nextBytes(8 bytes): looks random but is predictable", "java.util.Random.nextBytes(8 bytes)：看起來亂，但可被預測"),
        /** java.util.Random.nextLong: statistically fine but predictable. */
        JRANDOM_LONG("java.util.Random.nextLong(): looks random but is predictable", "java.util.Random.nextLong()：看起來亂，但可被預測"),
        /** ThreadLocalRandom.nextLong: statistically fine but predictable. */
        TLR_LONG("ThreadLocalRandom.current().nextLong(): looks random but is predictable", "ThreadLocalRandom.current().nextLong()：看起來亂，但可被預測"),
        /** ThreadLocalRandom.nextBytes: two 32-bit outputs per value. */
        TLR_BYTES("ThreadLocalRandom.current().nextBytes(8 bytes): looks random but is predictable", "ThreadLocalRandom.current().nextBytes(8 bytes)：看起來亂，但可被預測"),
        /** SplittableRandom.nextLong. */
        SR_LONG("SplittableRandom.nextLong(): looks random but is predictable", "SplittableRandom.nextLong()：看起來亂，但可被預測"),
        /** SplittableRandom.nextBytes. */
        SR_BYTES("SplittableRandom.nextBytes(8 bytes): looks random but is predictable", "SplittableRandom.nextBytes(8 bytes)：看起來亂，但可被預測"),
        /** SHA1PRNG seeded with a constant before first use: the same sequence after every restart. */
        FIXED_SEED("SecureRandom SHA1PRNG with setSeed(constant): same values after every restart", "SecureRandom SHA1PRNG 先 setSeed(固定值)：每次重新啟動都產生相同的值"),
        /** MD5 of a 31-bit integer (Bugzilla 2090881): 64 bits that look random, but only 2^31 possible values. */
        HASH31("MD5 of a 31-bit random integer (as in Bugzilla 2090881): looks random, only 2^31 values", "對 31-bit 亂數整數取 MD5（同 Bugzilla 2090881）：看起來亂，但只有 2^31 種值");

        private final String en;
        private final String zh;

        Fault(String en, String zh) {
            this.en = en;
            this.zh = zh;
        }

        String description() {
            return I18n.t(en, zh);
        }
    }

    private final Fault fault;
    private final SecureRandom sr = new SecureRandom();
    private final java.util.Random jr = new java.util.Random();
    private final java.util.SplittableRandom split = new java.util.SplittableRandom();
    private final SecureRandom fixed;

    public FaultyGenerator(Fault fault) {
        this.fault = fault;
        if (fault == Fault.FIXED_SEED) {
            try {
                fixed = SecureRandom.getInstance("SHA1PRNG");
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            fixed.setSeed("constant seed".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } else {
            fixed = null;
        }
    }

    Fault fault() {
        return fault;
    }

    @Override
    public String genRandom() {
        byte[] r = new byte[8];
        sr.nextBytes(r);
        BigInteger d;
        switch (fault) {
            case RAND32 -> d = new BigInteger(1, java.util.Arrays.copyOf(r, 4));
            case NOZERO -> {
                for (int i = 0; i < r.length; i++) {
                    while (r[i] == 0) {
                        r[i] = (byte) sr.nextInt(256);
                    }
                }
                d = new BigInteger(1, r);
            }
            case DUP -> {
                System.arraycopy(r, 0, r, 4, 4);
                d = new BigInteger(1, r);
            }
            case SIGNED_ABS -> d = new BigInteger(r).abs();
            case MOD10 -> d = BigInteger.valueOf(Math.floorMod(sr.nextLong(), 1_000_000_000_000_000_000L));
            case JRANDOM_BYTES -> {
                jr.nextBytes(r);
                d = new BigInteger(1, r);
            }
            case JRANDOM_LONG -> d = new BigInteger(Long.toUnsignedString(jr.nextLong()));
            case TLR_LONG -> d = new BigInteger(Long.toUnsignedString(java.util.concurrent.ThreadLocalRandom.current().nextLong()));
            case TLR_BYTES -> {
                java.util.concurrent.ThreadLocalRandom.current().nextBytes(r);
                d = new BigInteger(1, r);
            }
            case SR_LONG -> d = new BigInteger(Long.toUnsignedString(split.nextLong()));
            case SR_BYTES -> {
                split.nextBytes(r);
                d = new BigInteger(1, r);
            }
            case FIXED_SEED -> {
                fixed.nextBytes(r);
                d = new BigInteger(1, r);
            }
            case HASH31 -> {
                try {
                    byte[] h = java.security.MessageDigest.getInstance("MD5")
                            .digest(String.valueOf(jr.nextInt(Integer.MAX_VALUE)).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    d = new BigInteger(1, java.util.Arrays.copyOf(h, 8));
                } catch (java.security.NoSuchAlgorithmException e) {
                    throw new IllegalStateException(e);
                }
            }
            default -> d = new BigInteger(1, r);
        }
        return d.toString(10);
    }
}
