// SHA1PRNG seeded once with the clock in ms plus this.hashCode() (EJBCA before 2016, Bugzilla 2085752),
// 8-octet serial taken as is (unsigned). Same weakness as test_sha1prng_time_hash_seed.java, other layout.
SecureRandom r = init();
SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(System.currentTimeMillis() + this.hashCode());
        return s;
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
String genRandom() {
    byte[] b = new byte[8];
    r.nextBytes(b);
    return new BigInteger(1, b).toString(16);
}
