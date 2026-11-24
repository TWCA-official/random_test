// SecureRandom SHA1PRNG seeded once with Math.abs(clock in ms + this.hashCode()), as EJBCA's
// SernoGeneratorRandom did before 2016-05-25; 16-octet serial in its "abs" layout
// (Bugzilla 2085752: BJCA, GDCA, SECOM, SSL.com, TunTrust and others).
// The 31-bit hash code keeps starts from repeating, but the seed is one of about 2^31 numbers.
SecureRandom r = init();
SecureRandom init() {
    try {
        SecureRandom s = SecureRandom.getInstance("SHA1PRNG");
        s.setSeed(Math.abs(new Date().getTime() + this.hashCode()));
        return s;
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException(e);
    }
}
String genRandom() {
    byte[] b = new byte[16];
    BigInteger v;
    do {
        r.nextBytes(b);
        v = new BigInteger(b).abs();
    } while (v.bitLength() < 120 || v.bitLength() > 127);
    return v.toString(16);
}
