// 72-bit serial: 32-bit sequential number followed by 40 bits from SecureRandom
// (Bugzilla 2087990, SECOM: 8 sequential hex digits + 10 random hex digits). Only 40 random bits.
static long counter = 0x22B9B100L;
static SecureRandom sr = new SecureRandom();
static synchronized long next() {
    return counter++;
}
String genRandom() {
    BigInteger seqPart = BigInteger.valueOf(next());
    BigInteger rnd = new BigInteger(40, sr);
    return seqPart.shiftLeft(40).or(rnd).toString(16);
}
