// SHA1PRNG seeded at start-up with System.nanoTime(): every start differs, so no restart repeats, and the
// output passes SP 800-22. A seed "derived from the CA system startup time" (Bugzilla 2096366, SECOM;
// 2096163, BJCA) can take this form. Caught by the clock seed search.
static SecureRandom r = init();
static SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(System.nanoTime());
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
