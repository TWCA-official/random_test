// 8 random bytes from java.util.SplittableRandom (predictable)
static SplittableRandom r = new SplittableRandom();
String genRandom() {
    byte[] b = new byte[8];
    r.nextBytes(b);
    return new BigInteger(1, b).toString();
}
