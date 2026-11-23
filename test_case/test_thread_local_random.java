// 8 random bytes from java.util.concurrent.ThreadLocalRandom (predictable)
String genRandom() {
    byte[] b = new byte[8];
    java.util.concurrent.ThreadLocalRandom.current().nextBytes(b);
    return new BigInteger(1, b).toString();
}
