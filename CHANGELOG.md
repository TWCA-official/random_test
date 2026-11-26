# Changelog

All notable changes to this project are documented in this file.

## 1.3.1 - 2026-11-26

### Bug fixes

- An option without a value (`--skip-nist`, `--no-seed-search`, `--no-range-check`) took the next argument
  as its value. Written before the file name (`check.bat --skip-nist File.java`), it took the file name, and the
  tool tested its built-in example generator instead of the file: a broken generator could be reported as PASS.
  These options now never take a value.

### Changes

- README (en / zh-TW): "Which options do I need?" with an example for each option, using the files in
  `test_case/` (results and times measured); the `--threads` option and the "CPU use" section, lost in 1.3.0,
  are back.

## 1.3.0 - 2026-11-26

An independent check with generators the tool had not seen before (19 cases: 7 correct, 12 broken) found
one broken generator that passed and some report wording that could mislead. A review of the serial-number
incidents in Bugzilla (2085752, 2096163, 2087677, 2096366, 2096692, 2097438, 2090881, 2097595, 2087236, 2087990) and
of NIST SP 800-90A/B/C added the clock seed search, the serial number range and the source code notes.

### New features/enhancements

- **Basis and methodology.** The report header and the README now quote the BR requirement
  (TLS BR 7.1.2 `serialNumber`) and name the NIST sections the method rests on: SP 800-22 Rev. 1a (statistical
  tests; 1.1.2 and 1.1.4 on seeds), SP 800-90A Rev. 1 8.6.3, 8.6.5, 8.6.7 (seeding a DRBG), SP 800-90B 3.1.4
  (restart tests). The NIST publications are in `nist/` (`NIST.SP.800-22r1a.pdf`, moved from the top folder
  and renamed; `NIST.SP.800-90Ar1.pdf`, `NIST.SP.800-90B.pdf`, `NIST.SP.800-90C.pdf` added).
- **Clock seed search.** BJCA and SECOM seeded SHA1PRNG with a value derived from the start-up time
  (Bugzilla 2096163, 2096366) without saying how. A seed such as `System.nanoTime()` or the time as text was
  not caught: every start differs and it is not in the SHA1PRNG seed search range. The tool now reads the clock
  before each start and after its first value, tries every reading in that window (ms, s, µs, nanoTime; as a
  number, decimal text or `yyyyMMddHHmmss[SSS]` in local time or UTC) as the SHA1PRNG seed and as MD5, SHA-1 and
  SHA-256 input, and compares the output with the first value of that start. FAIL when 2 starts are explained.
  It takes a few seconds and runs before the other searches. `selftest` checks the SHA1PRNG model for
  `setSeed(byte[])` against `SecureRandom`.
- **Serial number range.** Part 1 now fails values of 0 and of 2^159 or more (TLS BR 7.1.2: "greater than zero
  (0) and less than 2¹⁵⁹"). `--no-range-check` turns this off for random values that are not serial numbers.
- **Source code notes.** After the checks the report lists constructs in the `.java` file that caused CA
  incidents or that no output test can see, with line numbers, Bugzilla incidents and SP 800-90A sections:
  `setSeed()` with the clock, a hash code or a process id; any `setSeed()`; non-cryptographic generators; a DRBG
  built in the application (`BCSP800Hybrid`, `SP800SecureRandomBuilder`); hashes; the clock in a value; `abs()`
  and signed `new BigInteger(bytes)`; counters; modulo; byte arrays shorter than 8. They do not change the result.
- New test cases: `test_sha1prng_time_hash_seed_top.java` (the EJBCA clock seed with EJBCA's serial code since
  2019, as in BJCA's, GDCA's and SECOM's subscriber serials), `test_sha1prng_nanotime_seed.java`,
  `test_sha1prng_time_text_seed.java`, `test_sha256_nanotime.java` (clock seed search) and
  `test_sha1prng_jvm_start_seed.java` (restart check).

- **SHA-1 / SHA-256 search.** A counter hashed with SHA-256 (e.g. the first 16 bytes of `SHA-256(counter)`)
  passed every check: it never repeats and looks random. When the MD5 search explains nothing, the same
  2^31 decimal numbers are now hashed with SHA-1 and SHA-256 and compared with the low 64 bits of the values
  (whole digest, or cut to 8, 16, 20, 24 or 32 bytes). New test case `test_sha256_counter.java`.
  A run in which no check finds anything now takes about 4–5 minutes, about 3.5 of them for the searches
  (16 threads); `--no-seed-search` still skips them all. README states these times instead of "20–60 s".
- New test cases for generators that must PASS, so users can see the tool does not raise false alarms:
  `test_ok_ejbca_159bit.java`, `test_ok_drbg.java`, `test_ok_date_prefix_64bit.java`, `test_ok_uuid.java`.
- New test cases from Bugzilla 2085752: `test_sha1prng_time_hash_seed_8octets.java` (EJBCA seed, 8 octets),
  `test_counter_27bit.java` (I.CA), `test_increment_128bit.java` (Certum), and `test_counter_byte.java`
  (a counter in the last byte).

### Changes

- Part 1 now reports "varying bits" instead of "effective random bits" and says the count is an upper bound:
  counter and clock bits vary too. An 8-byte value whose last byte is a counter was reported as
  "64 effective random bits" and then failed SP 800-22, which read like a contradiction.
- When SP 800-22 rejects a field in which every bit varies, the conclusion now says that some of the bits are
  not random output (e.g. a counter, a clock or a value derived from other bits).
- The restart check now says "same values after a restart (a fixed seed, or a counter or clock that starts
  from the same value)" instead of "fixed seed": a plain counter and a clock in seconds are caught by it too.
- The conclusion's warning now names the clock seed search and the weaknesses no output test can see (a DRBG
  seeded once and never reseeded, a state repeated by a restored virtual machine snapshot), and quotes
  SP 800-90A Rev. 1 8.6.3 and 8.6.5.
- README (en / zh-TW): a scope note at the top (the tool tests source code, not issued certificates), the
  "Basis and methodology" section, the SHA-1 / SHA-256 and clock seed searches, the source code notes, the new
  test cases, a table of the Bugzilla incidents (cause as each report states it, the cases that model it and
  the check that catches it), the example reports in the new format, and the limits found in the independent
  check.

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
