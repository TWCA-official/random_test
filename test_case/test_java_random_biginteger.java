// 160-bit serial from one java.util.Random: first byte 1 + nextInt(127), then new BigInteger(152, random)
// (Bugzilla 2085769, Certigna). At most 48 bits of randomness (the state of java.util.Random).
static Random random = new Random();
String genRandom() {
    BigInteger first = BigInteger.valueOf(1 + random.nextInt(127));
    BigInteger rest = new BigInteger(152, random);
    return first.shiftLeft(152).or(rest).toString(16);
}
