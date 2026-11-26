// SHA1PRNG seeded with the start time of the Java process (RuntimeMXBean.getStartTime()), read when the
// generator is created: a seed derived from the start-up time (Bugzilla 2096163, 2096366). Every instance in
// one process gets the same seed. Caught by the restart check.
static SecureRandom r = init();
static SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime());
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
