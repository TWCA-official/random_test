// MD5 of a 31-bit random integer, first byte modified, used as a serial number
// (the construction in Bugzilla 2090881, SHECA; originally C# System.Random.Next()).
// 128 bits that look random, but only 2^31 possible values.
String genRandom() throws Exception {
    int n = new Random().nextInt(Integer.MAX_VALUE);
    byte[] h = MessageDigest.getInstance("MD5").digest(String.valueOf(n).getBytes("US-ASCII"));
    h[0] = (byte) ((h[0] & 0x3F) | 0x40);
    return new BigInteger(1, h).toString(16);
}
