# random_test

English | [繁體中文](README.zh-TW.md)

random_test is a self-check tool for functions that generate random values, such as certificate serial
numbers, tokens or identifiers. It runs a Java `String genRandom()` method and tells you whether every value
meets the one sentence the Baseline Requirements set for serial numbers: *"MUST be a non-sequential number
greater than zero (0) and less than 2¹⁵⁹ containing at least 64 bits of output from a CSPRNG"*. The method
comes from NIST: SP 800-22 Rev. 1a for the statistical tests, SP 800-90A Rev. 1 and SP 800-90B for what a
properly seeded generator is (see [Basis and methodology](#basis-and-methodology)).

It is meant for developers who write code such as "take 8 random bytes and turn them into a number or
a string" and want to know whether the assembly (byte-to-number conversion, sign handling, truncation,
modulo, encoding, ...) loses randomness along the way. Besides the 15 statistical tests of SP 800-22,
it runs a structural analysis and additional checks for predictable generators (`java.util.Random`,
`ThreadLocalRandom`, `SplittableRandom`, fixed seeds and seeds taken from the clock, the SHA1PRNG seed of
EJBCA before 2016, MD5/SHA-1/SHA-256 of a counter or of the clock), and lists source code notes for
constructs that caused CA incidents.

> **Scope:** the tool tests the **source code of a generator** (`String genRandom()`), not issued certificates.
> You need the code that makes the serial numbers (or other random values); if you run a vendor product and
> cannot see its code, ask the vendor how the values are generated. What the tool does and does not catch is
> listed under [Additional checks](#additional-checks-predictable-generators-not-part-of-sp-800-22) and [Limitations](#limitations).

> **Disclaimer:** this is a self-check tool provided "as is". TAIWAN-CA Inc. accepts no liability for its
> use or results. A PASS does not prove that a generator is secure; think twice before relying on it
> in production. See [Disclaimer](#disclaimer).

## Quick start

### Step 1. Install JDK 17 or later and get the tool

```shell
git clone https://github.com/TWCA-official/random_test.git
cd random_test
```

A JDK is available from https://adoptium.net/; `check.bat` finds it (see [Choosing the JDK](#choosing-the-jdk)).

### Step 2. Paste your code into the template

Create `MySerial.java` in the `random_test` folder and put the code that makes your serial numbers in
production into `genRandom()`. Return a string (decimal, hexadecimal or Base64):

```java
// Fields are allowed, e.g. a shared SecureRandom
SecureRandom rnd = new SecureRandom();

String genRandom() {
    // ↓ replace with your code
    byte[] b = new byte[8];
    rnd.nextBytes(b);
    return new BigInteger(1, b).toString();
}
```

- `java.math`, `java.util`, `java.security`, `java.nio`, `java.text` and `java.time` are imported for you.
- **Paste the production code as it is**, including how the `SecureRandom` is created, any `setSeed()` and how
  the bytes become a number. A "cleaned up" version tests something other than your production code.
- A complete class works too (see [Input file format](#input-file-format)).

### Step 3. Copy the command for your kind of code

| Your code | Compare with | Command |
| --- | --- | --- |
| `SecureRandom` bytes turned into a number or hex | `test_case/test_secure_random.java` | `check.bat MySerial.java` |
| `new BigInteger(159, SecureRandom)` (e.g. EJBCA with 20-octet serials) | `test_case/test_ok_ejbca_159bit.java` | `check.bat MySerial.java` |
| a fixed prefix (date, CA code) + random | `test_case/test_ok_date_prefix_64bit.java` | `check.bat MySerial.java` |
| claims more than 64 random bits (e.g. 128) | `test_case/test_ok_uuid.java` (a UUID has 122) | `check.bat MySerial.java 128` |
| calls an HSM, Bouncy Castle or other jars | — | `check.bat MySerial.java --classpath "C:\lib\bcprov.jar;C:\lib\hsm.jar"` |
| not a certificate serial (token, nonce, DCV random value) | — | `check.bat MyToken.java 128 --no-range-check` |

Not sure? Use the first one: `check.bat MySerial.java`. Add `--lang zh` for a report in Traditional Chinese.

**Linux / macOS** (no `check.bat`; same options, `--classpath` entries separated by `:`):

```shell
cd random_test
javac -encoding UTF-8 -d out src/rndtest/*.java
java -cp out rndtest.Main check MySerial.java
```

### Step 4. Read the result

- A correct generator takes about 4–5 minutes. Most broken ones are caught within a minute; those only the
  seed searches catch take 4–5 minutes as well.
- Look for **`CONCLUSION: PASS`** or **`CONCLUSION: FAIL`** near the end of the report. A FAIL states why
  (e.g. `Predictable: java.util.Random`, a recovered seed), and the source code notes list the lines involved
  and the Bugzilla incidents.
- The report is also saved to `reports\MySerial-report.txt`.
- A PASS means no known flaw was found, not that the generator is secure; have the code reviewed as well
  (see [Security notice](#security-notice)).

More options and examples: [Which options do I need? Examples](#which-options-do-i-need-examples).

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
    git clone https://github.com/TWCA-official/random_test.git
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
or no suitable JDK. When no check finds anything (as with a correct generator) a run takes about 4–5 minutes, about 3.5 of them
for the exhaustive searches at the end (measured with 16 threads; the clock seed search adds a few seconds);
with `--no-seed-search` about 20–60 s.
A program caught by a quick check takes about 20–60 s.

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
| `--no-seed-search` | skip the searches of the additional checks (clock seed, SHA1PRNG seed, MD5/SHA-1/SHA-256 number) |
| `--no-range-check` | the values are not certificate serial numbers: do not require 0 < value < 2^159 |
| `--threads <n>` | use at most n threads (default: every processor); see [CPU use](#cpu-use) |

#### CPU use

SP 800-22 and the searches of the additional checks use every processor (with 16 threads the searches take
about 3.5 minutes). The tool always runs at the lowest thread priority: other programs such as a browser get the
processors first when they need them, and the tool uses whatever is left, so an idle computer is not slowed
down. To keep processors free all the time, limit the threads, e.g. `--threads 4`; the run then takes longer.
`--no-seed-search` skips the searches altogether (see the warning below before you use it).

#### Which options do I need? Examples

Write the file first, then N, then the options: `check.bat <File.java> [N] [options]`. The `Under test` line
at the top of the report shows which file was tested.

The examples use the files in `test_case/`; times were measured with 16 threads.

**1. Check a serial-number generator (most of the time, no option is needed).** The final check of your code
should always be a run without options.

```
check.bat test_case\test_secure_random.java
```

PASS after about 4–5 minutes; the report is printed and saved to `reports\test_secure_random-report.txt`.

**2. A report in Traditional Chinese, saved where you want it.**

```
check.bat test_case\test_secure_random.java --lang zh --report D:\audit\serial-check-2026-11.txt
```

**3. Your values are longer than 64 bits and you want to know how many random bits they really carry: give N.**
A version 4 UUID has 122 random bits:

```
check.bat test_case\test_ok_uuid.java 122
check.bat test_case\test_ok_uuid.java 128
```

The first PASSes; the second FAILs: only 122 bits vary, so the claimed 128-bit field contains 6 fixed bits and
fails SP 800-22 (about 3.5 minutes).

**4. A quick first look while you are still writing the code: `--skip-nist --no-seed-search`.**

```
check.bat test_case\test_java_random.java --skip-nist --no-seed-search
```

FAIL (`java.util.Random`) in about 8 seconds. **A PASS in this mode is not a result.** The searches are exactly
what catches a seed taken from the clock:

```
check.bat test_case\test_sha1prng_time_hash_seed_top.java --no-seed-search
```

This PASSes in about 30 seconds, although the generator is the predictable one of BJCA, GDCA and SECOM
(Bugzilla 2096163, 2087677, 2096366); without `--no-seed-search` it FAILs (SHA1PRNG seed search). Before you
rely on a result, run the file without these options (example 1).

**5. Keep the computer responsive during a long run: `--threads`.**

```
check.bat test_case\test_secure_random.java --threads 4
```

**6. The `Value format` line of the report is wrong: `--format`.** The format is detected from the first 1,000
values; force it when, for example, hexadecimal values could be read as decimal.

```
check.bat test_case\test_ok_ejbca_159bit.java --format hex
```

**7. Your code needs other jars (an HSM library, Bouncy Castle, ...) or is a complete class: `--classpath`.**
Put the list in quotes, because `;` separates the entries.

```
check.bat C:\work\MySerialGenerator.java --classpath "C:\work\lib\bcprov.jar;C:\work\lib\hsm.jar"
```

**8. The values are not certificate serial numbers (tokens, nonces, DCV random values): `--no-range-check`.**
A serial number must be greater than 0 and less than 2¹⁵⁹; a 256-bit token is not, so without this option it
FAILs. Give N as well if the value must carry more than 64 bits:

```
check.bat C:\work\MyToken.java 128 --no-range-check
```

**9. Experiments with fewer samples: `--samples`, `--sequences`, `--bits`, `--rounds`.** Smaller numbers make a
run shorter and detect less; SP 800-22 needs at least 55 sequences (4.2.2). Keep the defaults for a real check.

```
check.bat test_case\test_secure_random_abs.java --samples 50000 --sequences 55 --rounds 1
```

FAIL (SP 800-22) in about 3 minutes.

**10. Check many files in a script: the exit code.** `check.bat` returns 0 for PASS, 1 for FAIL and 2 for a
problem with the input (e.g. the file does not exist). In a `.bat` file use `call`, and `%%f` for the loop
variable:

``` bat
@echo off
for %%f in (test_case\test_java_random*.java test_case\test_sha1prng_fixed_seed.java) do (
  call check.bat %%f > nul
  if errorlevel 2 (echo %%f ERROR) else if errorlevel 1 (echo %%f FAIL) else (echo %%f PASS)
)
```

Each report is still saved under `reports\`. The four files above print FAIL.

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
  Tool version : 1.3.1
  Under test   : test_case\test_secure_random.java
             method only, wrapped in the built-in class (imports java.math, java.util, java.text, java.security, java.nio, java.time)
  Value format : decimal (detected)
  Test time    : 2026-11-23T12:31:55
  Requirement  : at least 64 random bits per value
  Basis        : TLS BR 7.1.2 serialNumber: "MUST be a non-sequential number greater than zero (0)
                 and less than 2^159 containing at least 64 bits of output from a CSPRNG"
  Method       : NIST SP 800-22 Rev. 1a (statistical tests; 1.1.2: the seed must not be derivable
                 from the output), SP 800-90A Rev. 1 8.6 (seeding a DRBG), SP 800-90B 3.1.4 (restarts)
========================================================================================
Part 1: structural analysis
  ...
    samples 200,000   string length 14..20   max bit length 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    varying bits 64   linearly independent 64   biased 0   correlated bit pairs 0   non-uniform bytes 0   collisions 0
  Varying bits observed: 64 (required: 64)
  This is an upper bound: counter and clock bits vary too. SP 800-22 in part 2 decides how many are random.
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
  Clock seed search: the clock read while each start ran (ms, s, us, nanoTime; as a number, decimal
            text or yyyyMMddHHmmss[SSS]) is tried as the SHA1PRNG seed and as MD5/SHA-1/SHA-256 input,
            against the first value of that start (the 8 starts with the narrowest windows).
            0 / 8 starts explained
  SHA1PRNG seed search: every seed in [start time, start time + 2^31) and below 2^24 is tried
  ...
            0 / 300 starts explained
  MD5 search: MD5 of the decimal text of every number below 2^31, compared with the low 64 bits
  ...
            0 / 400 values explained
  SHA-1 / SHA-256 search: the same with SHA-1 and SHA-256 (whole digest or cut to 8..32 bytes),
            run when MD5 explains nothing.
            0 / 400 SHA-1 values explained
            0 / 400 SHA-256 values explained
  Result : not detected (covers java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based seeds, a seed or hash input read from the clock at start-up, SHA1PRNG seeded with a small number and MD5/SHA-1/SHA-256 of a number below 2^31 only; other non-cryptographic generators may still go unnoticed).

Source code notes (hints for the reviewer from reading the code; they do not change the result)
  none

========================================================================================
CONCLUSION: PASS. Each value carries 64 random bits (required >= 64), and passes SP 800-22.
            Warning: statistical tests can only show that output is non-random; they cannot prove
            that it is unpredictable. A PASS is not proof that the generator is cryptographically secure;
            the additional checks only catch java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based
            seeds, SHA1PRNG seeded with a small number and MD5/SHA-1/SHA-256 of a number below 2^31, and a seed or
            hash input read from the clock at start-up. Other predictable generators, a DRBG seeded once
            and never reseeded, or a state repeated by a restored virtual machine snapshot can still pass
            (see the source code notes above). Use SecureRandom or an HSM (SP 800-90A Rev. 1 8.6.3, 8.6.5:
            the seed must come from an approved randomness source with at least the security strength).
========================================================================================
```

`java.util.Random` passes SP 800-22 but is caught by the additional checks
(`test_case/test_java_random.java`):

```
> check.bat test_case\test_java_random.java
========================================================================================
Randomness Test Report
  Tool version : 1.3.1
  Under test   : test_case\test_java_random.java
             method only, wrapped in the built-in class (imports java.math, java.util, java.text, java.security, java.nio, java.time)
  Value format : decimal (detected)
  Test time    : 2026-11-23T12:33:02
  Requirement  : at least 64 random bits per value
  Basis        : TLS BR 7.1.2 serialNumber: "MUST be a non-sequential number greater than zero (0)
                 and less than 2^159 containing at least 64 bits of output from a CSPRNG"
  Method       : NIST SP 800-22 Rev. 1a (statistical tests; 1.1.2: the seed must not be derivable
                 from the output), SP 800-90A Rev. 1 8.6 (seeding a DRBG), SP 800-90B 3.1.4 (restarts)
========================================================================================
Part 1: structural analysis
  ...
    samples 200,000   string length 14..20   max bit length 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    varying bits 64   linearly independent 64   biased 0   correlated bit pairs 0   non-uniform bytes 0   collisions 0
  Varying bits observed: 64 (required: 64)
  This is an upper bound: counter and clock bits vary too. SP 800-22 in part 2 decides how many are random.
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
  Clock seed search: the clock read while each start ran (ms, s, us, nanoTime; as a number, decimal
            text or yyyyMMddHHmmss[SSS]) is tried as the SHA1PRNG seed and as MD5/SHA-1/SHA-256 input,
            against the first value of that start (the 8 starts with the narrowest windows).
            skipped: not needed, already predictable
  SHA1PRNG seed search: every seed in [start time, start time + 2^31) and below 2^24 is tried
  ...
            skipped: not needed, already predictable
  MD5 search: MD5 of the decimal text of every number below 2^31, compared with the low 64 bits
  ...
            skipped: not needed, already predictable
  SHA-1 / SHA-256 search: the same with SHA-1 and SHA-256 (whole digest or cut to 8..32 bytes),
            run when MD5 explains nothing.
            skipped: not needed, already predictable
  Result : FAIL. Predictable: java.util.Random. It does not come from a properly seeded CSPRNG.

Source code notes (hints for the reviewer from reading the code; they do not change the result)
  line 4: java.util.Random, Math.random(), ThreadLocalRandom, SplittableRandom or a commons-lang random helper
        is not a CSPRNG; TLS BR 7.1.2 requires 64 bits of output from a CSPRNG (Bugzilla 2085769:
        java.util.Random).

========================================================================================
CONCLUSION: FAIL. The output is predictable (additional check): java.util.Random.
            Use a cryptographically secure generator such as java.security.SecureRandom or an HSM,
            and do not give it a fixed seed.
            SP 800-22 result: PASS (statistical tests cannot see this)
            Warning: statistical tests can only show that output is non-random; they cannot prove
            that it is unpredictable. A PASS is not proof that the generator is cryptographically secure;
            the additional checks only catch java.util.Random, ThreadLocalRandom, SplittableRandom, fixed and clock-based
            seeds, SHA1PRNG seeded with a small number and MD5/SHA-1/SHA-256 of a number below 2^31, and a seed or
            hash input read from the clock at start-up. Other predictable generators, a DRBG seeded once
            and never reseeded, or a state repeated by a restored virtual machine snapshot can still pass
            (see the source code notes above). Use SecureRandom or an HSM (SP 800-90A Rev. 1 8.6.3, 8.6.5:
            the seed must come from an approved randomness source with at least the security strength).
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
  SP 800-90B, which this tool does not implement (it borrows only the idea of the restart tests, 3.1.4).

## Basis and methodology

**The requirement.** For serial numbers the Baseline Requirements say one thing, in every certificate profile
of TLS BR 7.1.2 (and S/MIME BR 7.1; the Code Signing BR 7.1 has the same text without the 2¹⁵⁹ bound):

> `serialNumber`: MUST be a non-sequential number greater than zero (0) and less than 2¹⁵⁹ containing at least
> 64 bits of output from a CSPRNG.

TLS BR 1.6.1 defines a CSPRNG only as "a random number generator intended for use in a cryptographic system".
The BR do not say how to show that a generator meets this, so the tool takes its method from NIST:

| Part of the requirement | How the tool checks it | Basis |
| --- | --- | --- |
| greater than zero (0) and less than 2¹⁵⁹ | part 1: every value must be in 1 .. 2¹⁵⁹ − 1 (`--no-range-check` for values that are not serial numbers) | the BR text itself |
| non-sequential | part 1 (varying bits, bias, correlation, collisions), SP 800-22 (a counter fails Frequency, Runs and others), the restart check; source code notes point at counters | SP 800-22 Rev. 1a, chapter 2 |
| at least 64 bits | part 1 locates the bits that vary (an upper bound); SP 800-22 is run on the claimed 64-bit field and must pass | SP 800-22 Rev. 1a, 4.2.1 and 4.2.2 (proportion and uniformity of P-values) |
| output from a CSPRNG | (a) the output must look random: SP 800-22; (b) it must be unpredictable: the additional checks recognise non-cryptographic generators and search for seeds a CSPRNG must not have (fixed, the clock, a hash code, a small number) | SP 800-22 Rev. 1a 1.1.2 (the seed must be unpredictable and must not be derivable from the values) and 1.1.4 (a PRNG takes its seed from an RNG); SP 800-90A Rev. 1 8.6.3 (entropy input of at least the security strength), 8.6.5 (approved randomness source), 8.6.7 (a timestamp may be a nonce, not the entropy); SP 800-90B 3.1.4 (restart tests: outputs after a restart must not be related) |

SP 800-22 itself warns that "statistical testing cannot serve as a substitute for cryptanalysis" (abstract): a
time-seeded SHA1PRNG passes all 15 tests. That is why the additional checks exist, and why a PASS remains a
self-check, not a proof.

The NIST publications are in `nist/`:

| File | Publication | Used for | NIST page |
| --- | --- | --- | --- |
| [`NIST.SP.800-22r1a.pdf`](nist/NIST.SP.800-22r1a.pdf) | SP 800-22 Rev. 1a, A Statistical Test Suite for Random and Pseudorandom Number Generators (2010) | part 2; 1.1.2, 1.1.4 | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/22/r1/upd1/final) |
| [`NIST.SP.800-90Ar1.pdf`](nist/NIST.SP.800-90Ar1.pdf) | SP 800-90A Rev. 1, Deterministic Random Bit Generators (2015) | seeding rules (8.6) quoted in the report and the source code notes | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/a/r1/final) |
| [`NIST.SP.800-90B.pdf`](nist/NIST.SP.800-90B.pdf) | SP 800-90B, Entropy Sources (2018) | restart tests (3.1.4) behind the restart and seed-entropy checks | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/b/final) |
| [`NIST.SP.800-90C.pdf`](nist/NIST.SP.800-90C.pdf) | SP 800-90C, RBG Constructions (2025) | background: how a DRBG is built on an entropy source | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/c/final) |

The copies in `nist/` are the versions the tool is based on; the NIST pages show the current status of each
publication.

SP 800-90A Rev. 2 is at the pre-draft stage (call for comments, 2025-09-04); there is no text to apply yet.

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
| Range | a value of 0, or of 2¹⁵⁹ or more (TLS BR 7.1.2); off with `--no-range-check` |

### Additional checks: predictable generators (not part of SP 800-22)

These generators pass SP 800-22 but are predictable. If any check finds one, the conclusion is FAIL,
whatever SP 800-22 says.

| Check | What it catches | How |
| --- | --- | --- |
| Restart | a fixed seed in **any** generator: `SHA1PRNG` with `setSeed(constant)` before first use, Bouncy Castle `DigestRandomGenerator` / SP 800-90A DRBG with a fixed seed, `FixedSecureRandom`, `new Random(42)`; also a counter that starts at a fixed value, and the clock in seconds | the `.java` file is loaded twice from scratch (new class loader, static fields start over), as if the program were started twice; the first 1,000 values of both runs must differ |
| Seed entropy | a seed from a small source in **any** generator, e.g. `setSeed(System.currentTimeMillis())` | 300 starts one after another, first value of each; starts in the same millisecond repeat a value, a good generator repeats only by chance |
| `java.util.Random` | `nextBytes`, `nextInt`, `nextLong` | 48-bit state, and each 32-bit output reveals 32 bits of it; for each pair of consecutive 32-bit pieces the remaining 2^16 states are tried (chance match 1/65,536) |
| `SplittableRandom` | `nextLong`, `nextBytes` | output = mix(seed), seed += gamma; the 64-bit mix is inverted and consecutive seeds must differ by one constant |
| `ThreadLocalRandom` | `nextLong`, `nextInt`, `nextBytes` | as above; for 32-bit outputs (`nextInt`, `nextBytes`) the missing 32 bits of the seed are searched (2^32 candidates, a few seconds) |
| Clock seed search | a seed or hash input read from the clock while the generator starts, in any form the tool can recompute: `setSeed(System.nanoTime())`, `setSeed(currentTimeMillis())`, the time as text (`yyyyMMddHHmmss[SSS]`, local time or UTC), or `SHA-256(nanoTime)`. BJCA and SECOM seeded SHA1PRNG with a value derived from the start-up time ([2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163), [2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366)) | the tool runs every start itself and reads `currentTimeMillis()` and `nanoTime()` before it and after its first value; every reading in that window (ms, s, µs, ns) is written as a number (8 bytes, either byte order), decimal text or date text, and fed to `SHA1PRNG` and to MD5/SHA-1/SHA-256; the output is compared with the first value of that start as in the SHA1PRNG seed search; the 8 starts with the narrowest windows are searched and FAIL needs 2 |
| SHA1PRNG seed search | `SHA1PRNG` given a number as its whole seed before first use, e.g. EJBCA before 2016: `setSeed(Math.abs(time + this.hashCode()))` ([Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)); the hash code keeps starts from repeating, so the seed-entropy check misses it | every seed in [start time − 60 s, end time + 2^31) and below 2^24 is tried; its first output (as is, top bit cleared, `abs()` of a signed number, or after a prefix) is compared with the first value of each of the 300 starts; FAIL when 2 starts are explained |
| MD5 search | MD5 of the decimal text of a number below 2^31, e.g. SHECA's counter ([Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)) or a 31-bit random number ([2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)) | all 2^31 digests are compared with the low 64 bits of the consecutive values (digest bytes 8..15, or 0..7 for a digest cut to 8 bytes); FAIL when 2 values are explained, and the report says whether the numbers are a counter |
| SHA-1 / SHA-256 search | the same with SHA-1 or SHA-256, e.g. the first 16 bytes of `SHA-256(counter)`: the output looks random and never repeats, so no other check sees it | when MD5 explains nothing, the same 2^31 numbers are hashed with SHA-1 and SHA-256; the last 8 bytes of the whole digest and of the digest cut to 8, 16, 20, 24 or 32 bytes are compared; FAIL as in the MD5 search |

The searches use every processor; they run only when nothing else has found the generator (so a correct
generator always runs all of them). The clock seed search takes a few seconds, the others about 3.5 minutes
together with 16 threads; `--no-seed-search` turns them all off.

The 1,000 consecutive values are cut into 32/64-bit pieces in the order each generator produces them,
starting at every byte offset, so the random part need not be aligned (e.g. a prefix byte before it).
A layout counts as predictable when at least half of its pairs are predicted.

Not covered:
- `Math.random()` and `SplittableRandom.nextInt`
- the JDK 17 `RandomGenerator` algorithms (`L64X128MixRandom`, `Xoshiro256PlusPlus`, ...)
- a seed that is guessable but differs on every start and is neither a `SHA1PRNG` seed in the searched ranges nor a clock reading in one of the forms above, e.g. the clock mixed with a process id, or a clock-seeded DRBG of another kind (Bouncy Castle, the JDK `DRBG` given a seed)
- a seed read long before the generator is created and different on every start (e.g. a timestamp kept in a file); a seed read once per process (e.g. the JVM start time) is caught by the restart check
- a DRBG seeded once with good entropy but repeated by a VM snapshot, or never reseeded (Bugzilla 2085752 on `BCSP800Hybrid`, [2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438)): not visible from the output; the source code notes point at such code
- a hash of a number of 2^31 or more, of a number in binary rather than decimal text, or of text with a prefix or suffix; hash functions other than MD5, SHA-1 and SHA-256
- a counter or clock that fills only part of the field still counts as "varying bits" in part 1 (the report calls the count an upper bound) and is left to SP 800-22;
  an 8-byte value whose last byte is a counter fails SP 800-22 in our runs (`test_counter_byte.java`), but not every arrangement is guaranteed to be caught

### Source code notes

After the checks the report lists constructs in the `.java` file that caused CA incidents or that no output
test can see, with the line numbers, the Bugzilla incidents and the SP 800-90A sections: `setSeed()` with the
clock, a hash code or a process id; any `setSeed()`; `java.util.Random` and other non-cryptographic generators;
a DRBG built in the application (`BCSP800Hybrid`, `SP800SecureRandomBuilder`, ...); hashes; the clock in a value;
`abs()` and signed `new BigInteger(bytes)`; counters; modulo; byte arrays shorter than 8. They are hints for the
reviewer: they do not change the result, and a correct generator that uses one of these constructs (e.g. a date
prefix before 64 random bits) is judged by the checks alone.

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
`test_secure_random.java` and `test_ok_*.java` are correct and PASS (they show the tool does not raise false
alarms); the tool reports every other one as FAIL.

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
| `test_counter_byte.java` | `SecureRandom`, 8 bytes, the last byte replaced by a counter | only 56 bits, though every bit varies and looks balanced | SP 800-22 (BlockFrequency, FFT) |
| `test_sha256_counter.java` | SHA-256 of the decimal text of a counter, first 16 bytes | follows from the counter, looks random | additional check: SHA-1 / SHA-256 search |
| `test_ok_ejbca_159bit.java` | `new BigInteger(159, SecureRandom)`, 20 octets | none (correct) | PASS |
| `test_ok_drbg.java` | the JDK's SP 800-90A DRBG (`SecureRandom.getInstance("DRBG")`), 8 bytes | none (correct) | PASS |
| `test_ok_date_prefix_64bit.java` | `0x40` + date (YYYYMMDD) + 8 bytes of `SecureRandom` | none (a structured prefix is fine when 64 full random bits follow) | PASS |
| `test_ok_uuid.java` | version 4 UUID (122 random bits, 6 fixed bits) | none (correct) | PASS |

Cases taken from Bugzilla incidents about certificate serial numbers:

| File | Incident | How the value is made | Caught by |
| --- | --- | --- | --- |
| `test_md5_31bit.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA | MD5 of a 31-bit random integer, first byte modified | part 1 (collisions) and additional check: MD5 search |
| `test_md5_counter.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) SHECA | MD5 of the decimal text of a counter, first byte modified | additional check: MD5 search |
| `test_sha1prng_time_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA | `SHA1PRNG` seeded with seed material of little entropy (here the clock) | additional check: seed entropy (starts in the same millisecond repeat a value); the clock seed search when the starts are slower and do not repeat |
| `test_sha1prng_time_hash_seed.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) BJCA, GDCA, SECOM, SSL.com, TunTrust and others; [2096692](https://bugzilla.mozilla.org/show_bug.cgi?id=2096692) SSL.com, [2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438) TunTrust | EJBCA before 2016: `SHA1PRNG` with `setSeed(Math.abs(time + this.hashCode()))`, 16 octets, `abs()` layout | additional check: SHA1PRNG seed search |
| `test_java_random_biginteger.java` | [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) Certigna | one `java.util.Random`: first byte `1 + nextInt(127)`, then `new BigInteger(152, random)` | additional check: `java.util.Random` (from byte 1) |
| `test_snowflake_random.java` | [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) CFCA | fixed prefix + Snowflake ID (time, worker, sequence) + 52 bits of `SecureRandom` | part 1 (biased and correlated bits) and SP 800-22 |
| `test_secure_random_abs.java` | [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918) TWCA | 64-bit `SecureRandom` value treated as a signed integer and passed through `abs()`: bit 63 always 0, 63 bits | SP 800-22 |
| `test_date_counter_24bit.java` | [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) TWCA | `0x40` + date (YYYYMMDD) + zero bytes + 16-bit counter + 24 bits of `SecureRandom` | part 1 (only 40 varying bits, biased and correlated bits) and SP 800-22 |
| `test_sequential_40bit.java` | [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) SECOM | 32-bit sequential number + 40 bits of `SecureRandom` | part 1 (only 56 random bits, biased bits) and SP 800-22 |
| `test_sha1prng_time_hash_seed_8octets.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) EJBCA before 2016 | the EJBCA seed above, 8 octets taken as is (unsigned) | additional check: SHA1PRNG seed search |
| `test_counter_27bit.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) I.CA; D-Trust's 20-bit serials ([2097595](https://bugzilla.mozilla.org/show_bug.cgi?id=2097595)) are the same kind | a counter starting at 100,000,000 (27 bits) | part 1 and additional check: restart |
| `test_increment_128bit.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) Certum | one random 128-bit value, plus one for every certificate | part 1 (only the low bits vary) and SP 800-22 |
| `test_sha1prng_time_hash_seed_top.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) comment 4, [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA, [2087677](https://bugzilla.mozilla.org/show_bug.cgi?id=2087677) GDCA, [2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) SECOM | the EJBCA clock + hash code seed with EJBCA's serial code since 2019, `new BigInteger(127, random)` (top bit cleared) | additional check: SHA1PRNG seed search |
| `test_sha1prng_nanotime_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA, [2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) SECOM (a seed derived from the start-up time; the reports do not say how) | `SHA1PRNG` with `setSeed(System.nanoTime())` | additional check: clock seed search |
| `test_sha1prng_time_text_seed.java` | as above | `SHA1PRNG` seeded with the start time as text, `yyyyMMddHHmmssSSS` | additional check: seed entropy (the text has millisecond resolution, so starts in the same millisecond repeat); the clock seed search when they do not |
| `test_sha1prng_jvm_start_seed.java` | as above | `SHA1PRNG` seeded with the start time of the Java process | additional check: restart |
| `test_sha256_nanotime.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA (a hash adds no entropy) | first 16 bytes of `SHA-256` of `System.nanoTime()` as text | additional check: clock seed search |

The same incidents by Bugzilla number (causes as stated in each report; what a report does not disclose is said so):

| Incident | CA | Cause | Cases | Caught by |
| --- | --- | --- | --- | --- |
| [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) | many (the researcher's overview) | EJBCA before 2016: `SHA1PRNG` seeded with clock + hash code (the `abs()` layout and the layout since 2019); SHECA: MD5 of a counter; short counters at I.CA, D-TRUST, LAWtrust, Halcom; Certum: incremented per certificate; SECOM: fixed prefix; CFCA: clock fields; TWCA: date and counter | `test_sha1prng_time_hash_seed`, `_8octets`, `_top`, `test_md5_counter`, `test_counter_27bit`, `test_increment_128bit` | SHA1PRNG seed search, MD5 search, part 1, restart, SP 800-22 |
| [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) | BJCA | `SHA1PRNG` explicitly seeded with seed material of insufficient entropy; all 16 bytes of the serial from it; the seed source is not disclosed | `test_sha1prng_time_seed`, `test_sha1prng_time_hash_seed_top`, `test_sha1prng_nanotime_seed`, `test_sha1prng_time_text_seed`, `test_sha1prng_jvm_start_seed` | seed entropy, SHA1PRNG seed search, clock seed search, restart |
| [2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) | SECOM | `SHA1PRNG` seeded with a value derived from the CA system start-up time; 16-byte serials; the formula is not disclosed | as above | as above |
| [2087677](https://bugzilla.mozilla.org/show_bug.cgi?id=2087677) | GDCA | customised EJBCA Community Edition, `SHA1PRNG` with a timestamp among the seed inputs, 16 octets since 2017; the formula is not disclosed | `test_sha1prng_time_hash_seed_top` | SHA1PRNG seed search |
| [2096692](https://bugzilla.mozilla.org/show_bug.cgi?id=2096692) | SSL.com | EJBCA before 6.6.0: seeded once per start with the time in ms plus a 31-bit hash code, at most about 31 bits of entropy | `test_sha1prng_time_hash_seed` | SHA1PRNG seed search |
| [2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438) | TunTrust | application-level `SHA1PRNG` without assurance of its initial entropy (20 octets, `abs()` layout per 2085752); now `BCSP800Hybrid` | `test_sha1prng_time_hash_seed` | SHA1PRNG seed search; a `BCSP800Hybrid` seeded once is not visible in the output and is pointed at by the source code notes |
| [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) | SHECA | .NET `System.Random` 31-bit integer, MD5 of its decimal text, first byte set to `(b & 0x7F) \| 0x40` | `test_md5_31bit` | part 1 (collisions) and MD5 search |
| [2097595](https://bugzilla.mozilla.org/show_bug.cgi?id=2097595) | D-Trust | CA certificates of 2016 with 3-octet (20-bit) serials on a counter; root cause still under investigation | `test_counter_27bit` (same kind) | part 1 and restart |
| [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) | TWCA | CA certificates: `0x40` + date + zero bytes + 16-bit counter + 24 random bits; subscribers: a 64-bit value taken as signed and passed through `abs()`, 63 bits (consolidated from [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918)) | `test_date_counter_24bit`, `test_secure_random_abs` | part 1 and SP 800-22; SP 800-22 |
| [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) | SECOM | 32-bit sequential number + 40 bits of CSPRNG output | `test_sequential_40bit` | part 1 and SP 800-22 |
| [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) | Certigna | `java.util.Random` | `test_java_random_biginteger` | additional check: `java.util.Random` |
| [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) | CFCA | clock fields and BCD digits, fewer than 64 random bits | `test_snowflake_random` | part 1 and SP 800-22 |

[2093236](https://bugzilla.mozilla.org/show_bug.cgi?id=2093236) (BJCA, OCSP responder rejects 32-byte nonces) is about OCSP request
handling, not about generating random values, so it has no case here.

The predictable generators (`java.util.Random`, `ThreadLocalRandom`, `SplittableRandom`, fixed or
clock-based seed) and the MD5 and SHA-256 cases pass SP 800-22: statistical tests alone cannot see these problems.

`demo` runs the structural analysis and the additional checks on deliberately broken 64-bit
generators:
- 4 bytes only, no zero bytes, repeated bytes
- `new BigInteger(bytes).abs()`, modulo 10^18
- `nextBytes` / `nextLong` of `java.util.Random`, `ThreadLocalRandom` and `SplittableRandom`
- `SHA1PRNG` with a fixed seed
- MD5 of a 31-bit integer, as in Bugzilla 2090881

## Limitations

- **It tests source code, not issued certificates.** The tool calls `genRandom()` for new values; it cannot
  read certificates or a list of serial numbers and judge them afterwards (the `file` command runs SP 800-22
  only and cannot see a weak seed).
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
- The seed-entropy and clock seed checks need starts that are fast and repeatable within one process; a
  generator that is slow to initialise (e.g. one that logs in to an HSM, more than 8 ms per start) is not
  searched for a clock seed.
- SP 800-22 is a statistical test suite; entropy assessment (SP 800-90B) is out of scope.

## Bugs?

If you find a bug or other issue, please [create an issue](https://github.com/TWCA-official/random_test/issues).
In particular, if a generator or construction that is predictable, or carries fewer random bits than required,
gets a PASS and is not listed under [Limitations](#limitations), please report it with the `.java` file and the
report.

This repository is not a channel for Certificate Problem Reports. To report a suspected key compromise or
mis-issued certificate, contact ca@twca.com.tw as described in Section 1.5.2 and Section 4.9.3 of the
applicable TWCA CP/CPS.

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

The files in `nist/` are NIST publications included for reference; they are not covered by this license.
