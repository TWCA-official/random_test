// Correct for 64 bits: a version 4 UUID in hex (122 random bits; the 6 version and variant bits are fixed).
String genRandom() {
    return UUID.randomUUID().toString().replace("-", "");
}
