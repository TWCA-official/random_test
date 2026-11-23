// Only 4 random bytes from SecureRandom: 32 bits
String genRandom() {
    byte[] b = new byte[4];
    new SecureRandom().nextBytes(b);
    return new BigInteger(1, b).toString();
}
