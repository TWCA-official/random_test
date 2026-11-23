// SecureRandom SHA1PRNG seeded with the current time before first use
// (Bugzilla 2096163, BJCA: SHA1PRNG explicitly seeded with low-entropy seed material).
// Two starts in the same millisecond produce the same values.
static SecureRandom r = init();
static SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(System.currentTimeMillis());
        return s;
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
String genRandom() {
    byte[] b = new byte[16];
    r.nextBytes(b);
    return new BigInteger(1, b).toString(16);
}
