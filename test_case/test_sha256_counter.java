// SHA-256 of the decimal text of a counter, first 16 bytes of the digest. Looks random and never repeats,
// but every value follows from the counter: same weakness as SHECA's MD5 of a counter (Bugzilla 2085752),
// with another hash. Caught by the SHA-1 / SHA-256 search.
long n = new SecureRandom().nextInt(1 << 30);
String genRandom() {
    try {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(Long.toString(n++).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return new BigInteger(1, Arrays.copyOf(h, 16)).toString(16);
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
