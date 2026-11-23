// java.util.concurrent.ThreadLocalRandom.nextLong() as an unsigned number (predictable)
String genRandom() {
    return Long.toUnsignedString(java.util.concurrent.ThreadLocalRandom.current().nextLong());
}
