// 8 SecureRandom bytes, but the last byte is overwritten by a counter: 56 random bits.
// Every bit still varies and looks balanced; SP 800-22 rejects the field (BlockFrequency, FFT).
SecureRandom r = new SecureRandom();
int c = 0;
String genRandom() {
    byte[] b = new byte[8];
    r.nextBytes(b);
    b[7] = (byte) c++;
    return new BigInteger(1, b).toString();
}
