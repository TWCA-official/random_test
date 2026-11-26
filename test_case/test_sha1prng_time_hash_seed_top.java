// SHA1PRNG seeded once with Math.abs(clock in ms + this.hashCode()), as EJBCA before 2016, combined with
// EJBCA's serial code since 2019: new BigInteger(8 * octets - 1, random), 16 octets, top bit always 0.
// Stock EJBCA never seeds this code from the clock; BJCA, GDCA and SECOM subscriber serials were made this
// way (Bugzilla 2085752 comment 4; Bugzilla 2096163, 2096366). Caught by the SHA1PRNG seed search.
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
    BigInteger v;
    do {
        v = new BigInteger(8 * 16 - 1, r);
    } while (v.signum() == 0);
    return v.toString(16);
}
