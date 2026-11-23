// 8 random bytes from java.security.SecureRandom (correct)
String genRandom() {
    byte[] b = new byte[8];
    new SecureRandom().nextBytes(b);
    return new BigInteger(1, b).toString();
}
