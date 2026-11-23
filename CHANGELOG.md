# Changelog

All notable changes to this project are documented in this file.

## 1.0.0 - 2026-11-23

First public release.

### New features/enhancements

- Self-check of a Java `String genRandom()` method: at least N random bits per value (default 64)
- Structural analysis: varying bits, bias, pairwise correlation, GF(2) rank, byte chi-square, collisions
- All 15 statistical tests of NIST SP 800-22 Rev. 1a on the claimed random field, with retesting per section 4.2
- Additional checks for predictable generators: `java.util.Random`, `ThreadLocalRandom`, `SplittableRandom`,
  fixed seeds (restart) and low-entropy seeds such as the clock (seed entropy)
- Decimal, hexadecimal and Base64 return values
- English and Traditional Chinese console output and report (`--lang zh`)
- `check.bat` finds the JDK from `JAVA_HOME`, `JDK_PATH` in `check.bat` or the `PATH`, and requires JDK 17 or later
- `test_case/` with one example per detected case, including cases from Bugzilla incidents about
  certificate serial numbers
