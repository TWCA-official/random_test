// 8 random bytes from SecureRandom, converted as a signed number and then abs(): 63 bits
// (Bugzilla 2087918, TWCA subscriber certificates: the 64-bit CSPRNG value handled as a signed integer with abs())
String genRandom() {
    byte[] b = new byte[8];
    new SecureRandom().nextBytes(b);
    return new BigInteger(b).abs().toString();
}
