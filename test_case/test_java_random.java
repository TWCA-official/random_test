// 8 random bytes from java.util.Random (predictable: 48-bit internal state)
String genRandom() {
    byte[] b = new byte[8];
    new Random().nextBytes(b);
    return new BigInteger(1, b).toString();
}
