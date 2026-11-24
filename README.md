# random_test

English | [繁體中文](README.zh-TW.md)

random_test is a self-check tool for functions that generate random values, such as certificate serial
numbers, tokens or identifiers. It applies the NIST SP 800-22 Rev. 1a methodology to a Java
`String genRandom()` method and tells you whether every value carries at least N random bits
(default 64).

It is meant for developers who write code such as "take 8 random bytes and turn them into a number or
a string" and want to know whether the assembly (byte-to-number conversion, sign handling, truncation,
modulo, encoding, ...) loses randomness along the way. Besides the 15 statistical tests of SP 800-22,
it runs a structural analysis and additional checks for predictable generators (`java.util.Random`,
`ThreadLocalRandom`, `SplittableRandom`, fixed seeds and seeds taken from the clock).

> **Disclaimer:** this is a self-check tool provided "as is". TAIWAN-CA Inc. accepts no liability for its
> use or results. A PASS does not prove that a generator is secure; think twice before relying on it
> in production. See [Disclaimer](#disclaimer).

## Installation

### Requirements

- **JDK 17 or later.** A JRE is not enough: the tool compiles the `.java` file under test.
  Older JDKs (8, 11, ...) are refused with an error message.
- No third-party dependencies.
- `check.bat` is for Windows. On other platforms run
  `javac -encoding UTF-8 -d out src/rndtest/*.java` and `java -cp out rndtest.Main check <file> [N]`.

### Installing locally

1. Install JDK 17 or later, for example from https://adoptium.net/ or your operating system's package manager.

2. Clone the repository:

    ```shell
    git clone <repository URL>
    cd random_test
    ```

There is no separate build step: `check.bat` compiles the tool into `out` on every run (a few seconds).
`build.bat` only compiles, with the same JDK.

#### Choosing the JDK

`check.bat` looks for the JDK in this order:

1. the `JAVA_HOME` environment variable, if it is set;
2. otherwise `JDK_PATH` at the top of `check.bat`;
3. otherwise `java` and `javac` on the `PATH`.

To use a JDK of your own without changing environment variables, edit this line near the top of
`check.bat`:

```bat
set "JDK_PATH=C:\Program Files\Java\jdk-21"
```

`JAVA_HOME` takes precedence: if it is set, `JDK_PATH` is ignored. If no suitable JDK is found,
`check.bat` says where it looked and stops with exit code 2.

#### Upgrading

When a new version is released, update the clone:

```shell
git pull
```

`check.bat` recompiles the tool on its next run. Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## Usage

`check.bat` tests one `.java` file and prints a report, which is also saved as UTF-8 to
`reports\<File>-report.txt`. The exit code is 0 for PASS, 1 for FAIL and 2 for a problem with the input
or no suitable JDK. A run takes about 20–60 s.

### check.bat

```
check.bat <File.java> [N] [options]
```

| Argument / option | Description |
| --- | --- |
| `<File.java>` | the file with the `String genRandom()` method under test (see [Input file format](#input-file-format)) |
| `N` | minimum number of random bits each value must carry (default 64) |
| `--lang zh` | Traditional Chinese console output and report (default: English) |
| `--format dec\|hex\|base64` | how to read the returned string (default: detected from the first 1,000 values) |
| `--classpath a.jar;b.jar` | extra jars or directories the file needs, e.g. to call an HSM |
| `--report <file>` | where to save the report (default `reports\<File>-report.txt`) |
| `--samples <n>` | calls of `genRandom()` in part 1 (default 200,000) |
| `--sequences <m>` / `--bits <n>` | SP 800-22 sequences and bits per sequence (default 100 and 1,048,576) |
| `--rounds <n>` | maximum number of samples for an SP 800-22 test that misses (default 3) |
| `--skip-nist` | skip SP 800-22 (part 1 and the additional checks only) |
| `--no-seed-search` | skip the two exhaustive searches of the additional checks (SHA1PRNG seed, MD5 number) |
| `--threads <n>` | use at most n threads (default: every processor); see [CPU use](#cpu-use) |

#### CPU use

SP 800-22 and the two searches of the additional checks use every processor (on 8 cores / 16 threads the
searches take about 1.5 minutes). The tool always runs at the lowest thread priority: other programs such as a
browser get the processors first when they need them, and the tool uses whatever is left, so an idle computer
is not slowed down. To keep processors free all the time, limit the threads, e.g. `--threads 4`; the run then
takes longer in proportion. `--no-seed-search` skips the searches altogether.

#### Input file format

The only requirement is this method (name, no parameters and return type are fixed; any
visibility, may be static):

```java
String genRandom()
```

Two layouts are accepted:

1. **Method only** (like the examples in `test_case/`), optionally with fields and helper methods.
   The tool wraps it in a class that imports `java.math.*`, `java.util.*`, `java.text.*`,
   `java.security.*`, `java.nio.*` and `java.time.*`. Compiler messages keep the line numbers of the file.
2. **A complete class** with its own imports. A non-static method needs a no-argument
   constructor; add `--classpath a.jar;b.jar` for extra jars (for example to call an HSM).

The returned string may be:

| Format | Example | How it is read |
| --- | --- | --- |
| decimal | `12345678901234567890` | integer; a `-` sign is reported as a defect |
| hexadecimal | `9f3a0c...` or `0x9F3A...` | unsigned integer |
| Base64 / Base64url | `nzoM...` | decoded bytes as an unsigned big-endian integer |

The format is detected from the first 1,000 values; use `--format dec|hex|base64` to force it.
Bit 0 is the least significant bit of the resulting number; values up to 1024 bits are supported.

#### Example command execution

A correct generator (`test_case/test_secure_random.java`):

```
> check.bat test_case\test_secure_random.java
========================================================================================
Randomness Test Report
  Tool version : 1.2.0
  Under test   : test_case\test_secure_random.java
             method only, wrapped in the built-in class (imports java.math, java.util, java.text, java.security, java.nio, java.time)
  Value format : decimal (detected)
  Test time    : 2026-11-23T12:31:55
  Requirement  : at least 64 random bits per value
========================================================================================
Part 1: structural analysis
  ...
    samples 200,000   string length 14..20   max bit length 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    varying bits 64   linearly independent 64   biased 0   correlated bit pairs 0   non-uniform bytes 0   collisions 0
  Effective random bits observed: 64 (required: 64)
  ...
  Part 1 result: PASS

Part 2: SP 800-22 Rev. 1a statistical tests (all 15) on the claimed 64-bit random field
  ...
  Sample 1: 1,638,400 returned values
  ...
  Missed in this sample: RandomExcursions [x=-2], NonOverlappingTemplate (9 templates)
  Sample 2 (fresh data, 1,638,400 returned values), repeating the tests that missed:
  ...
  No test missed in every sample: the earlier misses were chance.
  Part 2 result: PASS

Additional checks: is the output predictable? (not part of SP 800-22)
  ...
            identical 0 / 1,000
  ...
            repeated 0 (expected by chance 2.4e-15)
  ...
    java.util.Random   nextBytes           from byte 0  predictable 0 / 400
    java.util.Random   nextInt / nextLong  from byte 0  predictable 0 / 400
    ThreadLocalRandom  nextLong            from byte 0  predictable 0 / 400
    SplittableRandom   nextLong            from byte 0  predictable 0 / 400
    SplittableRandom   nextBytes           from byte 0  predictable 0 / 400
    ThreadLocalRandom  nextBytes           from byte 0  predictable 0 / 799
    ThreadLocalRandom  nextInt             from byte 0  predictable 0 / 799
  SHA1PRNG seed search: every seed in [start time, start time + 2^31) and below 2^24 is tried
  ...
            0 / 300 starts explained
  MD5 search: MD5 of the decimal text of every number below 2^31, compared with the low 64 bits
  ...
            0 / 400 values explained
  Result : not detected (covers java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based seeds, SHA1PRNG seeded with a small number and MD5 of a number below 2^31 only; other non-cryptographic generators may still go unnoticed).

========================================================================================
CONCLUSION: PASS. Each value carries 64 random bits (required >= 64), and passes SP 800-22.
            Warning: statistical tests can only show that output is non-random; they cannot prove
            that it is unpredictable. A PASS is not proof that the generator is cryptographically secure;
            the additional checks only catch java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based
            seeds, SHA1PRNG seeded with a small number and MD5 of a number below 2^31. Other predictable generators
            can still pass.
========================================================================================
```

`java.util.Random` passes SP 800-22 but is caught by the additional checks
(`test_case/test_java_random.java`):

```
> check.bat test_case\test_java_random.java
========================================================================================
Randomness Test Report
  Tool version : 1.2.0
  Under test   : test_case\test_java_random.java
             method only, wrapped in the built-in class (imports java.math, java.util, java.text, java.security, java.nio, java.time)
  Value format : decimal (detected)
  Test time    : 2026-11-23T12:33:02
  Requirement  : at least 64 random bits per value
========================================================================================
Part 1: structural analysis
  ...
    samples 200,000   string length 14..20   max bit length 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    varying bits 64   linearly independent 64   biased 0   correlated bit pairs 0   non-uniform bytes 0   collisions 0
  Effective random bits observed: 64 (required: 64)
  ...
  Part 1 result: PASS

Part 2: SP 800-22 Rev. 1a statistical tests (all 15) on the claimed 64-bit random field
  ...
  Sample 1: 1,638,400 returned values
  ...
  Missed in this sample: CumulativeSums [forward], NonOverlappingTemplate [101101000], NonOverlappingTemplate [110011000]
  Sample 2 (fresh data, 1,638,400 returned values), repeating the tests that missed:
  ...
  No test missed in every sample: the earlier misses were chance.
  Part 2 result: PASS

Additional checks: is the output predictable? (not part of SP 800-22)
  ...
            identical 0 / 1,000
  ...
            repeated 0 (expected by chance 2.4e-15)
  ...
    java.util.Random   nextBytes           from byte 0  predictable 400 / 400  <- java.util.Random
    java.util.Random   nextInt / nextLong  from byte 0  predictable 0 / 400
    ThreadLocalRandom  nextLong            from byte 0  predictable 0 / 400
    SplittableRandom   nextLong            from byte 0  predictable 0 / 400
    SplittableRandom   nextBytes           from byte 0  predictable 0 / 400
    ThreadLocalRandom  nextBytes           from byte 0  predictable 0 / 799
    ThreadLocalRandom  nextInt             from byte 0  predictable 0 / 799
  SHA1PRNG seed search: every seed in [start time, start time + 2^31) and below 2^24 is tried
  ...
            skipped: not needed, already predictable
  MD5 search: MD5 of the decimal text of every number below 2^31, compared with the low 64 bits
  ...
            skipped: not needed, already predictable
  Result : FAIL. Predictable: java.util.Random. It does not come from a properly seeded CSPRNG.

========================================================================================
CONCLUSION: FAIL. The output is predictable (additional check): java.util.Random.
            Use a cryptographically secure generator such as java.security.SecureRandom or an HSM,
            and do not give it a fixed seed.
            SP 800-22 result: PASS (statistical tests cannot see this)
            Warning: statistical tests can only show that output is non-random; they cannot prove
            that it is unpredictable. A PASS is not proof that the generator is cryptographically secure;
            the additional checks only catch java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based
            seeds, SHA1PRNG seeded with a small number and MD5 of a number below 2^31. Other predictable generators
            can still pass.
========================================================================================
```

Lines marked `...` are left out here; the full report also contains the SP 800-22 result table of every
test in the layout of the NIST reference program.

### selftest

Verifies the implementation of the 15 tests: reproduces the P-values of the examples in chapter 2 and
appendix B of SP 800-22 to 6 decimal places.

```shell
java -cp out rndtest.Main selftest
```

### demo

Runs part 1 and the additional checks on deliberately broken 64-bit generators and shows that each one is
detected.

```shell
java -cp out rndtest.Main demo
```

### file

Runs SP 800-22 on any binary file (8 bits per byte, MSB first), e.g. random data exported from an HSM or
produced by a program in another language. Only SP 800-22 is run: no structural analysis and no
additional checks.

```shell
java -cp out rndtest.Main file random.bin
```

### version

```shell
java -cp out rndtest.Main version
```

The commands above use the compiled tool in `out` (run `build.bat` once, or any `check.bat`) and the
`java` on the `PATH`; with another JDK, replace `java` by its full path. Run `java -cp out rndtest.Main`
without arguments to list all options.

## Security notice

**Statistical tests can only show that output is non-random; they cannot prove that it is unpredictable.**

- A PASS means that no statistical defect was found in the output. It does **not** mean the
  generator is cryptographically secure, unpredictable, or suitable for keys, serial numbers,
  tokens or any other security purpose.
- The tool only sees the returned values. It cannot see how large the generator's internal state
  is, how it is seeded, or whether its output can be reconstructed. For example
  `java.util.Random` (48-bit internal state, output predictable from a few values) **passes**
  the SP 800-22 tests exactly like `java.security.SecureRandom`. The tool therefore adds separate
  checks for `java.util.Random`, `ThreadLocalRandom`, `SplittableRandom`, fixed seeds and seeds taken
  from the clock (see [Additional checks](#additional-checks-predictable-generators-not-part-of-sp-800-22)), but other predictable generators can still pass.
- Choosing a cryptographically secure source (e.g. `SecureRandom`, an HSM, a DRBG per
  SP 800-90A) remains your responsibility. Entropy assessment of a noise source is covered by
  SP 800-90B, which this tool does not implement.

## How it works

**Whether there is enough randomness is decided by SP 800-22 in part 2; part 1 prepares it.**
A returned value may contain fixed parts (prefixes, constant bits), so it cannot be tested as a
whole. Part 1 locates the random bits; part 2 runs SP 800-22 on the claimed N-bit random field
(N = the required number of bits).

The claimed field is the set of bits observed to vary. If fewer than N bits vary, neighbouring
bits are added up to N (first gaps inside the field, then upwards). For example, if 64 bits are
required but only bits 62..0 vary, bits 63..0 are tested; the constant bit 63 makes Frequency and
other tests fail, so the shortfall is detected by SP 800-22 itself. Part 1 also reports structural
defects that SP 800-22 does not easily catch (table below); any such defect is a FAIL as well.

### Part 1: structure

`genRandom()` is called 200,000 times. A bit that varies can only come from the random source.

| Check | Problems it catches |
| --- | --- |
| Number of varying bits (locates the field; a shortfall is judged by part 2) | random value truncated, overwritten by constants, sign bit lost in a signed conversion |
| 0/1 ratio of each bit | bits biased towards 0 or 1 (e.g. modulo a non-power of two) |
| Pairwise correlation, GF(2) rank | duplicated bits, linear relations between bits |
| Chi-square of each byte over 256 values | incomplete byte range (e.g. 0x00 never occurs) |
| Collisions | far less randomness than expected, e.g. a hash of a small random number (MD5 of a 31-bit integer, as in [Bugzilla 2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)); with 200,000 samples it catches up to about 35 bits |
| Format | malformed or negative values |

### Additional checks: predictable generators (not part of SP 800-22)

These generators pass SP 800-22 but are predictable. If any check finds one, the conclusion is FAIL,
whatever SP 800-22 says.

| Check | What it catches | How |
| --- | --- | --- |
| Restart | a fixed seed in **any** generator: `SHA1PRNG` with `setSeed(constant)` before first use, Bouncy Castle `DigestRandomGenerator` / SP 800-90A DRBG with a fixed seed, `FixedSecureRandom`, `new Random(42)` | the `.java` file is loaded twice from scratch (new class loader, static fields start over), as if the program were started twice; the first 1,000 values of both runs must differ |
| Seed entropy | a seed from a small source in **any** generator, e.g. `setSeed(System.currentTimeMillis())` | 300 starts one after another, first value of each; starts in the same millisecond repeat a value, a good generator repeats only by chance |
| `java.util.Random` | `nextBytes`, `nextInt`, `nextLong` | 48-bit state, and each 32-bit output reveals 32 bits of it; for each pair of consecutive 32-bit pieces the remaining 2^16 states are tried (chance match 1/65,536) |
| `SplittableRandom` | `nextLong`, `nextBytes` | output = mix(seed), seed += gamma; the 64-bit mix is inverted and consecutive seeds must differ by one constant |
| `ThreadLocalRandom` | `nextLong`, `nextInt`, `nextBytes` | as above; for 32-bit outputs (`nextInt`, `nextBytes`) the missing 32 bits of the seed are searched (2^32 candidates, a few seconds) |
| SHA1PRNG seed search | `SHA1PRNG` given a number as its whole seed before first use, e.g. EJBCA before 2016: `setSeed(Math.abs(time + this.hashCode()))` ([Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)); the hash code keeps starts from repeating, so the seed-entropy check misses it | every seed in [start time − 60 s, end time + 2^31) and below 2^24 is tried; its first output (as is, top bit cleared, `abs()` of a signed number, or after a prefix) is compared with the first value of each of the 300 starts; FAIL when 2 starts are explained |
| MD5 search | MD5 of the decimal text of a number below 2^31, e.g. SHECA's counter ([Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)) or a 31-bit random number ([2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)) | all 2^31 digests are compared with the low 64 bits of the consecutive values (digest bytes 8..15, or 0..7 for a digest cut to 8 bytes); FAIL when 2 values are explained, and the report says whether the numbers are a counter |

The two searches are exhaustive and use every processor (on 8 cores / 16 threads about 1.5 minutes in all); they run
only when nothing else has found the generator, and `--no-seed-search` turns them off.

The 1,000 consecutive values are cut into 32/64-bit pieces in the order each generator produces them,
starting at every byte offset, so the random part need not be aligned (e.g. a prefix byte before it).
A layout counts as predictable when at least half of its pairs are predicted.

Not covered:
- `Math.random()` and `SplittableRandom.nextInt`
- the JDK 17 `RandomGenerator` algorithms (`L64X128MixRandom`, `Xoshiro256PlusPlus`, ...)
- a seed that is guessable but differs on every start and is not a `SHA1PRNG` seed in the searched range, e.g. `System.nanoTime()`, or a clock-seeded DRBG of another kind
- a DRBG seeded once with good entropy but repeated by a VM snapshot, or never reseeded (Bugzilla 2085752 on `BCSP800Hybrid`): not visible from the output

### Part 2: SP 800-22 Rev. 1a

| Item | Setting | Reference |
| --- | --- | --- |
| Bit stream | the claimed N-bit field of each value (MSB first), concatenated in order of generation | |
| Tests | all 15, 188 P-values | chapter 2 |
| Sequence length n | 2^20 = 1,048,576 bits (≥ 10^6) | input size recommendation of each test |
| Number of sequences m | 100 (≥ 55, needed for the uniformity assessment) | 4.2.2 |
| Significance level α | 0.01 | chapter 4 |
| Parameters | BlockFrequency M=128, Template m=9, ApproximateEntropy m=10, Serial m=16, LinearComplexity M=500 | NIST reference program defaults |
| Criterion 1 | proportion passing ≥ (1-α) - 3√(α(1-α)/m), i.e. 97/100 for m=100 | 4.2.1 |
| Criterion 2 | uniformity of P-values, P-value_T ≥ 0.0001 | 4.2.2 |
| On a miss | the test is repeated on fresh samples, at most 3 samples; FAIL only if every sample misses | 4.2: distinguish chance from non-randomness |

The table follows the layout of `finalAnalysisReport` of the NIST reference program
(C1–C10, P-VALUE, PROPORTION). Out of 188 rows even a perfect source misses about 3 in a single
sample, so repeated tests are normal. `java -cp out rndtest.Main selftest` verifies the
implementation: it reproduces the P-values of the examples in chapter 2 and appendix B (first
million bits of e) to 6 decimal places.

## Test cases

The folder `test_case` holds one method-only `.java` file per case; run one with
`check.bat test_case\<file>` (N = 64).
Only `test_secure_random.java` is correct; the tool reports every other one as FAIL.

| File | How the value is made | Problem | Caught by |
| --- | --- | --- | --- |
| `test_secure_random.java` | `SecureRandom`, 8 bytes | none (correct) | PASS |
| `test_secure_random_abs.java` | `SecureRandom`, 8 bytes, `new BigInteger(bytes).abs()` (TWCA, [Bugzilla 2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918)) | sign conversion: bit 63 always 0, only 63 bits | SP 800-22 (part 2) |
| `test_secure_random_4bytes.java` | `SecureRandom`, only 4 bytes | only 32 bits | part 1 (only 32 varying bits, collisions) and SP 800-22 |
| `test_secure_random_dup.java` | 4 random bytes repeated twice | only 32 bits, though every bit looks balanced | part 1 (correlated bits, GF(2) rank, collisions) and SP 800-22 |
| `test_secure_random_nozero.java` | each byte redrawn while it is 0x00 | byte value 0x00 never occurs | part 1 (byte chi-square) and SP 800-22 |
| `test_secure_random_mod10.java` | `nextLong()` modulo 10^18 | range not a power of two, top bits biased | part 1 (biased bits) and SP 800-22 |
| `test_java_random.java` | `java.util.Random.nextBytes`, 8 bytes | predictable (48-bit state) | additional check: `java.util.Random` |
| `test_java_random_nextlong.java` | `java.util.Random.nextLong()` | predictable (48-bit state) | additional check: `java.util.Random` |
| `test_thread_local_random.java` | `ThreadLocalRandom.nextBytes`, 8 bytes | predictable | additional check: `ThreadLocalRandom` |
| `test_thread_local_random_nextlong.java` | `ThreadLocalRandom.nextLong()` | predictable | additional check: `ThreadLocalRandom` |
| `test_splittable_random.java` | `SplittableRandom.nextBytes`, 8 bytes | predictable | additional check: `SplittableRandom` |
| `test_splittable_random_nextlong.java` | `SplittableRandom.nextLong()` | predictable | additional check: `SplittableRandom` |
| `test_sha1prng_fixed_seed.java` | `SHA1PRNG` with `setSeed(12345L)` before first use | same values after every restart | additional check: restart |

Cases taken from Bugzilla incidents about certificate serial numbers:

| File | Incident | How the value is made | Caught by |
| --- | --- | --- | --- |
| `test_md5_31bit.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA | MD5 of a 31-bit random integer, first byte modified | part 1 (collisions) and additional check: MD5 search |
| `test_md5_counter.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) SHECA | MD5 of the decimal text of a counter, first byte modified | additional check: MD5 search |
| `test_sha1prng_time_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA | `SHA1PRNG` seeded with seed material of little entropy (here the clock) | additional check: seed entropy |
| `test_sha1prng_time_hash_seed.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) BJCA, GDCA, SECOM, SSL.com, TunTrust and others | EJBCA before 2016: `SHA1PRNG` with `setSeed(Math.abs(time + this.hashCode()))`, 16 octets, `abs()` layout | additional check: SHA1PRNG seed search |
| `test_java_random_biginteger.java` | [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) Certigna | one `java.util.Random`: first byte `1 + nextInt(127)`, then `new BigInteger(152, random)` | additional check: `java.util.Random` (from byte 1) |
| `test_snowflake_random.java` | [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) CFCA | fixed prefix + Snowflake ID (time, worker, sequence) + 52 bits of `SecureRandom` | part 1 (biased and correlated bits) and SP 800-22 |
| `test_secure_random_abs.java` | [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918) TWCA | 64-bit `SecureRandom` value treated as a signed integer and passed through `abs()`: bit 63 always 0, 63 bits | SP 800-22 |
| `test_date_counter_24bit.java` | [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) TWCA | `0x40` + date (YYYYMMDD) + zero bytes + 16-bit counter + 24 bits of `SecureRandom` | part 1 (only 40 varying bits, biased and correlated bits) and SP 800-22 |
| `test_sequential_40bit.java` | [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) SECOM | 32-bit sequential number + 40 bits of `SecureRandom` | part 1 (only 56 random bits, biased bits) and SP 800-22 |

[2093236](https://bugzilla.mozilla.org/show_bug.cgi?id=2093236) (BJCA, OCSP responder rejects 32-byte nonces) is about OCSP request
handling, not about generating random values, so it has no case here.

The predictable generators (`java.util.Random`, `ThreadLocalRandom`, `SplittableRandom`, fixed or
clock-based seed) and the MD5 case pass SP 800-22: statistical tests alone cannot see these problems.

`demo` runs the structural analysis and the additional checks on deliberately broken 64-bit
generators:
- 4 bytes only, no zero bytes, repeated bytes
- `new BigInteger(bytes).abs()`, modulo 10^18
- `nextBytes` / `nextLong` of `java.util.Random`, `ThreadLocalRandom` and `SplittableRandom`
- `SHA1PRNG` with a fixed seed
- MD5 of a 31-bit integer, as in Bugzilla 2090881

## Limitations

- **JDK 17 or later only.** See [Requirements](#requirements) for how the JDK is chosen
  (`JAVA_HOME`, or `JDK_PATH` in `check.bat`).
- **Java only.** `check` runs a Java `String genRandom()` method. Code in another language (C#,
  Python, C, JavaScript, ...) has to be rewritten in Java first, or its output written to a binary
  file and tested with `file` (SP 800-22 only: no structural analysis, no additional checks).
- **When you rewrite in Java, keep the original random source.** The additional checks recognise
  Java generators (`java.util.Random`, `ThreadLocalRandom`, `SplittableRandom`). If the original
  uses C# `System.Random`, Python `random` (Mersenne Twister), C `rand()` or JavaScript
  `Math.random()`, replacing it with a Java generator tests the Java one, not the original, and
  those non-Java generators are not recognised by the additional checks. The structural analysis,
  collisions and SP 800-22 do not depend on the language.
- Statistical tests can only reject, never prove. "Carries N random bits" rests on: N bits vary,
  each is unbiased, no pair is correlated, they are linearly independent, and the bit stream passes
  SP 800-22. Zero collisions in 200,000 values alone prove only about 32 bits, so a hash of a small
  random number is caught only up to about 35 bits.
- The additional checks catch only the generators and seeding mistakes listed under
  [Additional checks](#additional-checks-predictable-generators-not-part-of-sp-800-22); any other predictable generator can still PASS
  (see [Security notice](#security-notice)).
- The seed-entropy check needs starts that are fast and repeatable within one process; a generator
  that is slow to initialise (e.g. one that logs in to an HSM) or seeded from `System.nanoTime()`
  is not caught.
- SP 800-22 is a statistical test suite; entropy assessment (SP 800-90B) is out of scope.

## Bugs?

If you find a bug or other issue, please create an issue. In particular, if a generator or construction
that is predictable, or carries fewer random bits than required, gets a PASS and is not listed under
[Limitations](#limitations), please report it with the `.java` file and the report.

## Contributing

Issues and pull requests are welcome. When you add a check, please add a matching file under
`test_case/` and a row to [Test cases](#test-cases), and make sure `selftest` and `demo` still pass.
Contributions are accepted under the MIT License. Changes are recorded in [CHANGELOG.md](CHANGELOG.md).

## Disclaimer

This is a self-check tool and nothing more.

- **No warranty.** The tool is provided "as is", without warranty of any kind, express or implied,
  including fitness for a particular purpose, accuracy of results and absence of errors.
- **No liability.** TAIWAN-CA Inc. and the contributors accept no responsibility or liability for any
  decision made, or any loss or damage arising, directly or indirectly, from the use of this tool or
  its results, including a PASS for a generator that later proves to be insecure.
- **Not a certification.** Results are statistical indications for self-checking only. They are not a
  certification, an audit, or a conformity assessment against SP 800-22, FIPS 140, Common Criteria,
  the CA/Browser Forum requirements or any other standard, and do not replace code review, a
  security assessment or an audit.
- **Think twice before relying on it in production.** Do not use a PASS as the only basis for
  deploying a random-number generator or any system that issues keys, certificate serial numbers,
  tokens or other security-relevant values. A PASS cannot prove that a generator is unpredictable
  (see [Security notice](#security-notice) and [Limitations](#limitations)).
- **It runs the code you give it.** The tool compiles and executes the `.java` file under test with
  the permissions of the current user. Only test code you trust, and do not run it on production
  systems or with production keys or HSMs.

By using this tool you accept these terms. See also the [license](LICENSE).

## License

Copyright (c) 2026 TAIWAN-CA Inc. Released under the [MIT License](LICENSE).

Anyone may use, copy, modify, merge, publish, distribute, sublicense and sell copies of this tool, for
any purpose, as long as the copyright notice and the license text are kept in all copies. The tool is
provided "as is", without warranty of any kind, and TAIWAN-CA Inc. accepts no liability (see
[Disclaimer](#disclaimer)).

`nistspecialpublication800-22r1a.pdf` is a NIST publication included for reference; it is not covered
by this license.
