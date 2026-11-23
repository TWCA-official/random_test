// java.util.Random.nextLong() as an unsigned number (predictable: 48-bit internal state)
static Random r = new Random();
String genRandom() {
    return Long.toUnsignedString(r.nextLong());
}
