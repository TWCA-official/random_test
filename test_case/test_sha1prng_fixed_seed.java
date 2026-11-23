// SecureRandom SHA1PRNG with setSeed(constant) before first use: the same values on every start
static SecureRandom r = init();
static SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(12345L);
        return s;
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
String genRandom() {
    byte[] b = new byte[8];
    r.nextBytes(b);
    return new BigInteger(1, b).toString();
}
