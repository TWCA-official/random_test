// 4 random bytes from SecureRandom repeated twice to fill 8 bytes: 32 bits
String genRandom() {
    byte[] b = new byte[8];
    byte[] r = new byte[4];
    new SecureRandom().nextBytes(r);
    System.arraycopy(r, 0, b, 0, 4);
    System.arraycopy(r, 0, b, 4, 4);
    return new BigInteger(1, b).toString();
}
