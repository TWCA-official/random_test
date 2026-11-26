// SHA1PRNG seeded at start-up with the start time written as text (yyyyMMddHHmmssSSS), another form of a
// seed derived from the start-up time (Bugzilla 2096163, 2096366). The text has millisecond resolution, so
// starts in the same millisecond repeat (seed-entropy check); when they do not, the clock seed search finds it.
static SecureRandom r = init();
static SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(new SimpleDateFormat("yyyyMMddHHmmssSSS").format(new Date()).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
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
