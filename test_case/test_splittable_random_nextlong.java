// java.util.SplittableRandom.nextLong() as an unsigned number (predictable)
static SplittableRandom r = new SplittableRandom();
String genRandom() {
    return Long.toUnsignedString(r.nextLong());
}
