// 8 random bytes from SecureRandom, each redrawn while it is 0x00: only 255 values per byte
String genRandom() {
    SecureRandom r = new SecureRandom();
    byte[] b = new byte[8];
    for (int i = 0; i < b.length; i++) {
        do {
            b[i] = (byte) r.nextInt(256);
        } while (b[i] == 0);
    }
    return new BigInteger(1, b).toString();
}
