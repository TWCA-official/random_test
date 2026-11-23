// 128-bit serial: 24-bit fixed prefix | 52-bit Snowflake-style ID (time, worker, sequence) | 52 bits from SecureRandom
// (Bugzilla 2090925, CFCA). Only 52 bits come from a CSPRNG; the ID is time and a counter.
static final long PREFIX = 0x5A1B2CL;
static final long WORKER = 3;
static final long EPOCH = 1735689600000L;
static long lastMs = -1;
static long seq = 0;
static SecureRandom sr = new SecureRandom();
static synchronized long nextId() {
    long ms = System.currentTimeMillis();
    if (ms == lastMs) {
        seq = (seq + 1) & 63;
        if (seq == 0) {
            while ((ms = System.currentTimeMillis()) == lastMs) { }
        }
    } else {
        seq = 0;
    }
    lastMs = ms;
    return ((ms - EPOCH) << 12) | (WORKER << 6) | seq;    // 40-bit time, 6-bit worker, 6-bit sequence
}
String genRandom() {
    BigInteger id = BigInteger.valueOf(nextId() & ((1L << 52) - 1));
    BigInteger rnd = new BigInteger(52, sr);
    return BigInteger.valueOf(PREFIX).shiftLeft(104).or(id.shiftLeft(52)).or(rnd).toString(16);
}
