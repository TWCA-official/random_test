// 128-bit serial: 0x40 | notBefore date as YYYYMMDD (32 bits) | 48 zero bits | 16-bit counter | 24 bits from SecureRandom
// (Bugzilla 2087236, TWCA CA certificates). Only 24 random bits.
static int counter = 0;
static SecureRandom sr = new SecureRandom();
static synchronized int next() {
    return counter++ & 0xFFFF;
}
String genRandom() {
    long date = Long.parseLong(java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE));
    BigInteger v = BigInteger.valueOf(0x40).shiftLeft(120)
            .or(BigInteger.valueOf(date).shiftLeft(88))
            .or(BigInteger.valueOf(next()).shiftLeft(24))
            .or(new BigInteger(24, sr));
    return v.toString(16);
}
