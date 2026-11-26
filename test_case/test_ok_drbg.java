// Correct: the JDK's SP 800-90A DRBG (SecureRandom.getInstance("DRBG")), 8 bytes, seeded by the JDK.
SecureRandom r = init();
SecureRandom init() {
    try {
        return SecureRandom.getInstance("DRBG");
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
String genRandom() {
    byte[] b = new byte[8];
    r.nextBytes(b);
    return new BigInteger(1, b).toString();
}
