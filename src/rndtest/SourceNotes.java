package rndtest;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Source code notes: constructs in the source file that caused CA incidents, or that the output alone cannot
 * show. They are hints for the reviewer and do not change the result. Comments are ignored.
 *
 * Some weaknesses never show in the output: a DRBG seeded once at start-up from a good source but never
 * reseeded, the same state after a virtual machine snapshot is restored, or a seed taken from a clock the
 * tool cannot see. These notes point at the code to look at.
 */
final class SourceNotes {
    private SourceNotes() {}

    /** One note: the text and the source lines it refers to. */
    record Note(String text, List<Integer> lines) {}

    private record Rule(Pattern pattern, String en, String zh) {}

    private static Rule rule(String regex, String en, String zh) {
        return new Rule(Pattern.compile(regex), en, zh);
    }

    private static final Rule SEED_WEAK = rule(
            "\\.setSeed\\s*\\([^;]*?(currentTimeMillis|nanoTime|new\\s+Date|getTime\\s*\\(|Instant\\s*\\.\\s*now|LocalDateTime|"
                    + "LocalDate|Calendar|SimpleDateFormat|hashCode|identityHashCode|getStartTime|ProcessHandle|pid\\s*\\(|getpid|"
                    + "Thread\\s*\\.\\s*currentThread|freeMemory|totalMemory)",
            "setSeed() with the clock, a hash code, a process or thread id or memory figures: before the first use of"
                    + " SHA1PRNG (and of any DRBG given only this seed) the seed is the whole state and can be searched"
                    + " (Bugzilla 2085752, 2096163, 2096366, 2096692). SP 800-90A Rev. 1 allows a timestamp only as a nonce"
                    + " (8.6.7); the entropy input must carry at least the security strength (8.6.3) and come from an"
                    + " approved randomness source (8.6.5).",
            "setSeed() 用了時間、hashCode、process／thread id 或記憶體數值：SHA1PRNG（以及只拿到這個種子的 DRBG）"
                    + "第一次取值前，種子就是全部狀態，可以被搜尋出來（Bugzilla 2085752、2096163、2096366、2096692）。"
                    + "SP 800-90A Rev. 1 只允許時間戳當 nonce（8.6.7）；熵輸入至少要有安全強度的熵（8.6.3），"
                    + "且必須來自核可的亂數源（8.6.5）。");
    private static final Rule SEED = rule("\\.setSeed\\s*\\(",
            "setSeed(): called before the first use of SHA1PRNG, the seed replaces the generator's own seeding and"
                    + " becomes its whole state; it must come from an approved randomness source with at least the"
                    + " security strength (SP 800-90A Rev. 1 8.6.3, 8.6.5). Called after the first use it only adds to"
                    + " the state. A fixed seed is caught by the restart check; a seed from a source the tool cannot see"
                    + " is not.",
            "setSeed()：在 SHA1PRNG 第一次取值前呼叫，種子會取代產生器自己的取種子，成為全部狀態；"
                    + "種子必須來自核可的亂數源，且熵至少等於安全強度（SP 800-90A Rev. 1 8.6.3、8.6.5）。"
                    + "第一次取值後才呼叫則只是加入狀態。固定的種子會被重新啟動檢查抓到；"
                    + "工具看不到的來源（例如外部檔案、網路）則抓不到。");
    private static final Rule NON_CRYPTO = rule(
            "\\bnew\\s+(java\\.util\\.)?Random\\s*\\(|\\bMath\\s*\\.\\s*random\\s*\\(|\\bThreadLocalRandom\\b|\\bSplittableRandom\\b|"
                    + "\\bRandomGenerator\\b|\\bRandomStringUtils\\b|\\bRandomUtils\\b",
            "java.util.Random, Math.random(), ThreadLocalRandom, SplittableRandom or a commons-lang random helper is not"
                    + " a CSPRNG; TLS BR 7.1.2 requires 64 bits of output from a CSPRNG (Bugzilla 2085769: java.util.Random).",
            "java.util.Random、Math.random()、ThreadLocalRandom、SplittableRandom 或 commons-lang 的亂數工具都不是 CSPRNG；"
                    + "TLS BR 7.1.2 要求 64 bits 的 CSPRNG 輸出（Bugzilla 2085769：java.util.Random）。");
    private static final Rule HASH = rule(
            "MessageDigest\\s*\\.\\s*getInstance|\\bDigestUtils\\b|\\bMD5Digest\\b|\\bSHA1Digest\\b|\\bSHA256Digest\\b",
            "a hash: its output carries no more entropy than its input. A hashed counter, clock or small number passes"
                    + " statistical tests (Bugzilla 2090881: MD5 of a 31-bit number; 2085752: MD5 of a counter).",
            "雜湊：輸出的熵不會多於輸入。對計數器、時間或小範圍數字取雜湊，統計檢定會通過"
                    + "（Bugzilla 2090881：對 31-bit 數字取 MD5；2085752：對計數器取 MD5）。");
    private static final Rule CLOCK = rule(
            "currentTimeMillis|nanoTime|new\\s+Date\\s*\\(|Instant\\s*\\.\\s*now|LocalDate(Time)?\\s*\\.\\s*now|"
                    + "Calendar\\s*\\.\\s*getInstance|SimpleDateFormat|DateTimeFormatter",
            "the clock: date or time fields in a value are not CSPRNG output and do not count toward the 64 bits"
                    + " (Bugzilla 2087236: date and counter; 2090925: clock fields).",
            "時間：值裡的日期或時間欄位不是 CSPRNG 輸出，不能算進 64 bits（Bugzilla 2087236：日期加計數器；2090925：時間欄位）。");
    private static final Rule ABS = rule(
            "\\.\\s*abs\\s*\\(\\s*\\)|Math\\s*\\.\\s*abs\\s*\\(",
            "abs() of a signed number: the top bit is always 0, so 8 random bytes give only 63 bits"
                    + " (Bugzilla 2087918). Use new BigInteger(1, bytes) or a longer value.",
            "對有號數取 abs()：最高位元永遠是 0，8 個亂數 byte 只剩 63 bits（Bugzilla 2087918）。"
                    + "請用 new BigInteger(1, bytes) 或加長回傳值。");
    private static final Rule SIGNED = rule(
            "new\\s+BigInteger\\s*\\(\\s*[A-Za-z_][\\w.]*\\s*\\)",
            "new BigInteger(bytes) reads the bytes as a signed number: negative values, or one bit lost when they are"
                    + " made positive. new BigInteger(1, bytes) reads them as unsigned.",
            "new BigInteger(bytes) 會把 bytes 當有號數：可能是負數，轉正時會少 1 bit。new BigInteger(1, bytes) 才是無號。");
    private static final Rule COUNTER = rule(
            "\\.\\s*add\\s*\\(\\s*BigInteger\\s*\\.\\s*ONE|\\bincrementAndGet\\s*\\(|\\bgetAndIncrement\\s*\\(|\\baddAndGet\\s*\\(|\\bgetAndAdd\\s*\\(|"
                    + "\\b(?<v>[A-Za-z_]\\w*)\\s*\\+\\+|\\+\\+\\s*(?<w>[A-Za-z_]\\w*)\\b|\\b(?<x>[A-Za-z_]\\w*)\\s*\\+=\\s*1\\b",
            "a counter: sequential bits are not random and do not count toward the 64 bits; a serial number must be"
                    + " non-sequential (Bugzilla 2087990: 32-bit sequence + 40 random bits; 2097595 and 2085752: short"
                    + " counters; Certum: a value incremented per certificate).",
            "計數器：流水號的 bit 不是亂數，不能算進 64 bits；序號也必須是非連續的（Bugzilla 2087990：32-bit 流水號 + 40 bits 亂數；"
                    + "2097595、2085752：短計數器；Certum：每張憑證加 1）。");
    private static final Rule MODULO = rule(
            "next(Long|Int)\\s*\\(\\s*\\)\\s*%|floorMod\\s*\\([^;]*next(Long|Int)\\s*\\(|%\\s*\\(?\\s*\\w+\\s*\\.\\s*next(Long|Int)\\s*\\(",
            "modulo of a random number: biased unless the range is a power of two; nextInt(bound) or"
                    + " new BigInteger(bits, random) avoid the bias.",
            "對亂數取餘數：範圍不是 2 的次方時會偏差；請用 nextInt(bound) 或 new BigInteger(bits, random)。");
    private static final Rule SHORT = rule(
            "new\\s+byte\\s*\\[\\s*[1-7]\\s*\\]",
            "a byte array shorter than 8 bytes: cannot hold 64 random bits on its own.",
            "byte 陣列短於 8 bytes：本身裝不下 64 bits 亂數。");
    private static final Rule DRBG = rule(
            "BCSP800Hybrid|SP800SecureRandomBuilder|\\bbuildHash\\s*\\(|\\bbuildHMAC\\s*\\(|\\bbuildCTR\\s*\\(|HashSP800DRBG|"
                    + "\\bDigestRandomGenerator\\b|\\bVMPCRandomGenerator\\b|FixedSecureRandom",
            "a DRBG or random generator built in the application: its output shows nothing about its seed. Check the"
                    + " seed source and its entropy, the nonce, reseeding and prediction resistance (SP 800-90A Rev. 1"
                    + " 8.6.3, 8.6.5, 8.6.7, 8.6.8), whether one instance serves many CAs, and what happens when a virtual"
                    + " machine snapshot is restored (Bugzilla 2085752 comment 1; 2097438). FixedSecureRandom is fixed.",
            "應用程式自己建立的 DRBG 或亂數產生器：從輸出看不出種子品質。請檢查種子來源與熵、nonce、重新取種子"
                    + "與預測抵抗（SP 800-90A Rev. 1 8.6.3、8.6.5、8.6.7、8.6.8）、是否一個實例服務多個 CA，"
                    + "以及還原虛擬機快照時的行為（Bugzilla 2085752 留言 1；2097438）。FixedSecureRandom 是固定值。");
    private static final Rule SHA1PRNG = rule(
            "\"SHA1PRNG\"",
            "SHA1PRNG: unpredictable only when it seeds itself, i.e. no setSeed() before the first nextBytes(). EJBCA"
                    + " seeded it from the clock until 2016 (Bugzilla 2085752); BJCA, SECOM, SSL.com and TunTrust"
                    + " reported serials from such streams (2096163, 2096366, 2096692, 2097438).",
            "SHA1PRNG：只有讓它自己取種子（第一次 nextBytes() 前沒有 setSeed()）才不可預測。"
                    + "EJBCA 在 2016 年前用時間當種子（Bugzilla 2085752）；BJCA、SECOM、SSL.com、TunTrust 都通報過這類序號"
                    + "（2096163、2096366、2096692、2097438）。");

    /** Reads the file and returns the notes, most important first; an empty list when nothing applies. */
    static List<Note> scan(Path source) throws IOException {
        String code = stripComments(Files.readString(source, StandardCharsets.UTF_8));
        List<Note> notes = new ArrayList<>();
        Set<Integer> weakSeed = lines(code, SEED_WEAK.pattern(), null);
        add(notes, SEED_WEAK, weakSeed);
        Set<Integer> seed = lines(code, SEED.pattern(), null);
        seed.removeAll(weakSeed);
        add(notes, SEED, seed);
        add(notes, NON_CRYPTO, lines(code, NON_CRYPTO.pattern(), null));
        add(notes, DRBG, lines(code, DRBG.pattern(), null));
        if (!seed.isEmpty() || !weakSeed.isEmpty()) {
            add(notes, SHA1PRNG, lines(code, SHA1PRNG.pattern(), null));
        }
        add(notes, HASH, lines(code, HASH.pattern(), null));
        Set<Integer> clock = lines(code, CLOCK.pattern(), null);
        clock.removeAll(weakSeed);
        add(notes, CLOCK, clock);
        Set<Integer> abs = lines(code, ABS.pattern(), null);
        abs.removeAll(weakSeed);
        abs.removeAll(seed);
        add(notes, ABS, abs);
        add(notes, SIGNED, lines(code, SIGNED.pattern(), null));
        add(notes, COUNTER, lines(code, COUNTER.pattern(), loopVariables(code)));
        add(notes, MODULO, lines(code, MODULO.pattern(), null));
        add(notes, SHORT, lines(code, SHORT.pattern(), null));
        return notes;
    }

    private static void add(List<Note> notes, Rule r, Set<Integer> lines) {
        if (!lines.isEmpty()) {
            notes.add(new Note(I18n.t(r.en(), r.zh()), new ArrayList<>(lines)));
        }
    }

    /** Line numbers (1-based) of the matches; a counter match whose variable is in skip is ignored. */
    private static Set<Integer> lines(String code, Pattern p, Set<String> skip) {
        Set<Integer> out = new LinkedHashSet<>();
        Matcher m = p.matcher(code);
        while (m.find()) {
            if (skip != null) {
                String v = null;
                for (String g : new String[] {"v", "w", "x"}) {
                    try {
                        if (m.group(g) != null) {
                            v = m.group(g);
                        }
                    } catch (IllegalArgumentException e) {
                        // no such group in this pattern
                    }
                }
                if (v != null && skip.contains(v)) {
                    continue;
                }
            }
            int line = 1;
            for (int i = 0; i < m.start(); i++) {
                if (code.charAt(i) == '\n') {
                    line++;
                }
            }
            out.add(line);
        }
        return out;
    }

    /** Variables stepped by a for loop (for (...; ...; i++)), which are not counters across calls. */
    private static Set<String> loopVariables(String code) {
        Set<String> vars = new java.util.HashSet<>();
        Matcher m = Pattern.compile("for\\s*\\([^;]*;[^;]*;\\s*(\\+\\+\\s*)?([A-Za-z_]\\w*)").matcher(code);
        while (m.find()) {
            vars.add(m.group(2));
        }
        return vars;
    }

    /** Replaces comments with spaces, keeping line breaks and string literals. */
    static String stripComments(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                char q = c;
                b.append(c);
                i++;
                while (i < n && s.charAt(i) != q && s.charAt(i) != '\n') {
                    if (s.charAt(i) == '\\' && i + 1 < n) {
                        b.append(s.charAt(i++));
                    }
                    b.append(s.charAt(i++));
                }
                if (i < n) {
                    b.append(s.charAt(i++));
                }
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') {
                    b.append(' ');
                    i++;
                }
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                b.append("  ");
                i += 2;
                while (i < n && !(s.charAt(i) == '*' && i + 1 < n && s.charAt(i + 1) == '/')) {
                    b.append(s.charAt(i) == '\n' ? '\n' : ' ');
                    i++;
                }
                if (i < n) {
                    b.append("  ");
                    i += 2;
                }
            } else {
                b.append(c);
                i++;
            }
        }
        return b.toString();
    }

    /** Prints the notes; nothing when there are none. */
    static void print(List<Note> notes, PrintStream out) {
        out.println(I18n.t("Source code notes (hints for the reviewer from reading the code; they do not change the result)",
                "原始碼提示（從程式碼找出、供審查者參考；不影響判定結果）"));
        if (notes.isEmpty()) {
            out.println(I18n.t("  none", "  無"));
        }
        for (Note n : notes) {
            String where = I18n.t("  line ", "  第 ") + joinLines(n.lines()) + I18n.t(": ", " 行：");
            wrap(out, where + n.text(), "        ", 110);
        }
        out.println();
    }

    private static String joinLines(List<Integer> lines) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < lines.size() && i < 6; i++) {
            b.append(i == 0 ? "" : ", ").append(lines.get(i));
        }
        if (lines.size() > 6) {
            b.append(", ...");
        }
        return b.toString();
    }

    private static boolean isWordChar(char c) {
        return c < 128 && (Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '(' || c == ')');
    }

    /** Wraps text at spaces (English) or at width characters (Chinese has no spaces). */
    private static void wrap(PrintStream out, String text, String indent, int width) {
        String line = text;
        boolean first = true;
        while (!line.isEmpty()) {
            String prefix = first ? "" : indent;
            int room = width - prefix.length();
            if (I18n.zh) {
                room = room * 2 / 3;
            }
            if (line.length() <= room) {
                out.println(prefix + line);
                break;
            }
            int cut = I18n.zh ? room : line.lastIndexOf(' ', room);
            if (cut <= 0) {
                cut = room;
            }
            // do not split a number or an English word
            int keep = cut;
            while (cut > room / 2 && isWordChar(line.charAt(cut - 1)) && isWordChar(line.charAt(cut))) {
                cut--;
            }
            if (cut <= room / 2) {
                cut = keep;
            }
            // an opening bracket stays with what it opens
            while (cut > 1 && "（(「".indexOf(line.charAt(cut - 1)) >= 0) {
                cut--;
            }
            out.println(prefix + line.substring(0, cut));
            line = line.substring(cut).stripLeading();
            first = false;
        }
    }
}
