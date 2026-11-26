// One random 128-bit value, incremented for every certificate (Certum, Bugzilla 2085752): the first value
// is random, every later one is the previous plus one. Sequential, not 64 fresh bits per value.
BigInteger v = new BigInteger(127, new SecureRandom()).setBit(126);
String genRandom() {
    v = v.add(BigInteger.ONE);
    return v.toString(16);
}
