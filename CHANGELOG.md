# Changelog

All notable changes to this project are documented in this file.

## 1.2.0 - 2026-11-24

### New features/enhancements

- `--threads <n>` limits the number of threads used by SP 800-22 and the searches (default: every processor).
- The tool runs at the lowest thread priority, so a browser or other interactive program stays responsive
  during a run; an idle computer still runs it at full speed.

## 1.1.0 - 2026-11-24

Two kinds of serial generator found in [Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)
passed every check of 1.0.0. Both are now caught by exhaustive searches in the additional checks.

### New features/enhancements

- **SHA1PRNG seed search** (new class `SeedSearch`). EJBCA before 2016 seeded `SHA1PRNG` once with
  `Math.abs(System.currentTimeMillis() + this.hashCode())` (BJCA, GDCA, SECOM, SSL.com, TunTrust and others).
  The 31-bit hash code makes every start different, so the seed-entropy check (repeats among 300 starts)
  could not see it, and the output passes SP 800-22. The seed now is searched: every value in
  [start time − 60 s, end time + 2^31) and below 2^24 (counters, process ids) is fed to SHA1PRNG and its first
  output compared with the first value of each of the 300 starts, stored as is, with the top bit cleared
  (`new BigInteger(bits, rnd)`), as `abs()` of a signed number, or after a fixed prefix. FAIL when 2 starts are
  explained; the report shows a recovered seed and the layout.
- **MD5 search**. SHECA made CA certificate serials as MD5 of the decimal text of a counter. A counter never
  collides, so part 1 could not see it either (1.0.0 caught only MD5 of a *random* 31-bit number, through
  collisions). The MD5 of the decimal text of every number below 2^31 is now compared with the low 64 bits of
  consecutive values (digest bytes 8..15, or 0..7 for a digest cut to 8 bytes). FAIL when 2 values are explained;
  the report shows a recovered number and whether the numbers are consecutive (a counter) or scattered.
- Speed: the SHA1PRNG search uses the JDK's SHA-1 (CPU SHA instructions where present), the MD5 search an
  unrolled MD5, both on every processor: about 1.5 minutes in all on 8 cores / 16 threads. Both run last
  and only when every quick check found nothing; `demo` runs them only where part 1 found nothing.
- `--no-seed-search` skips both searches.
- `selftest` checks the SHA1PRNG model against `SecureRandom`, the written-out MD5 against `MessageDigest`,
  and the in-place decimal counter of the MD5 search (300,000 numbers).
- New test cases `test_sha1prng_time_hash_seed.java` (EJBCA, 16 octets, `abs()` layout) and
  `test_md5_counter.java` (MD5 of a counter starting at an unknown point); `test_md5_31bit.java` is now also
  caught by the MD5 search.
- New built-in generators `TIME_HASH_SEED` and `MD5_COUNTER` for `demo` and `--generator`.

### Changes

- The report's "not detected" line and the final warning list the two new searches among what the additional
  checks cover.
- README (en / zh-TW): the two searches in the additional-checks table, `--no-seed-search`, the new test cases,
  example runs for 1.1.0, and the limits that remain (other guessable seeds such as `System.nanoTime()`,
  a DRBG repeated by a VM snapshot or never reseeded).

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
