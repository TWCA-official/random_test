// Correct: new BigInteger(159, SecureRandom), 20 octets, as current EJBCA with the serial octet size set to 20.
SecureRandom r = new SecureRandom();
String genRandom() {
    BigInteger v;
    do {
        v = new BigInteger(159, r);
    } while (v.signum() == 0);
    return v.toString(16);
}
