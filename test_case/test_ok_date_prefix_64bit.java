// Correct: 0x40, the date as YYYYMMDD (4 bytes), then 8 SecureRandom bytes kept unsigned:
// a structured prefix is fine as long as 64 full random bits follow (compare test_date_counter_24bit.java).
SecureRandom r = new SecureRandom();
String genRandom() {
    byte[] b = new byte[13];
    b[0] = 0x40;
    int d = Integer.parseInt(LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE));
    for (int i = 0; i < 4; i++) {
        b[1 + i] = (byte) (d >>> (24 - 8 * i));
    }
    byte[] x = new byte[8];
    r.nextBytes(x);
    System.arraycopy(x, 0, b, 5, 8);
    return new BigInteger(1, b).toString(16);
}
