// A plain counter starting at 100,000,000 (27 bits), as I.CA's CA certificate serials (Bugzilla 2085752).
long n = 100_000_000L;
String genRandom() {
    return Long.toHexString(n++);
}
