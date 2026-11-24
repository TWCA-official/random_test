// MD5 of the decimal text of a counter, first byte modified, used as a serial number
// (Bugzilla 2085752, SHECA CA certificates: counters of 22 to 31 bits).
// No value repeats and every bit looks random, but the serial follows from a number below 2^32.
// The counter starts at an unknown point, as one kept in a database would.
static long counter = new SecureRandom().nextInt(1 << 30) + (1L << 30);
String genRandom() throws Exception {
    byte[] h = MessageDigest.getInstance("MD5").digest(String.valueOf(counter++).getBytes("US-ASCII"));
    h[0] = (byte) ((h[0] & 0x3F) | 0x40);
    return new BigInteger(1, h).toString(16);
}
