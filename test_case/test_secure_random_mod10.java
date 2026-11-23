// SecureRandom.nextLong() modulo 10^18: the range is not a power of two, the top bits are biased
String genRandom() {
    return String.valueOf(Math.floorMod(new SecureRandom().nextLong(), 1_000_000_000_000_000_000L));
}
