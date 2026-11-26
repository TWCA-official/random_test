// The first 16 bytes of SHA-256 of System.nanoTime() as decimal text: a hashed clock. Never repeats and
// looks random, but the hash adds no entropy (as SHECA's MD5 of a number, Bugzilla 2090881).
// Caught by the clock seed search.
String genRandom() {
    try {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(Long.toString(System.nanoTime()).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return new BigInteger(1, Arrays.copyOf(h, 16)).toString(16);
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
