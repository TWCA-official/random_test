package rndtest;

import java.math.BigInteger;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/**
 * How the string returned by genRandom() is turned into a number whose bits are analysed.
 * Bit 0 is the least significant bit of that number.
 */
public enum OutputFormat {
    /** Decimal integer, e.g. "12345678901234567890". Leading zeros are allowed; a "-" sign is a defect. */
    DEC("decimal", "十進位整數", Pattern.compile("-?[0-9]+")),
    /** Hexadecimal, upper or lower case, optional "0x" prefix, e.g. "9f3a...". */
    HEX("hexadecimal", "十六進位", Pattern.compile("(0[xX])?[0-9a-fA-F]+")),
    /** Base64 or Base64url, padding optional; the decoded bytes are read as an unsigned big-endian number. */
    BASE64("Base64 (incl. Base64url)", "Base64（含 Base64url）", Pattern.compile("[A-Za-z0-9+/_-]+={0,2}"));

    private final String en;
    private final String zh;
    private final Pattern pattern;

    OutputFormat(String en, String zh, Pattern pattern) {
        this.en = en;
        this.zh = zh;
        this.pattern = pattern;
    }

    String label() {
        return I18n.t(en, zh);
    }

    boolean matches(String s) {
        return s != null && pattern.matcher(s).matches();
    }

    /** Parses one value. Throws IllegalArgumentException when the string is not in this format. */
    BigInteger parse(String s) {
        if (!matches(s)) {
            throw new IllegalArgumentException(I18n.t("not " + en, "不是" + zh + "格式"));
        }
        return switch (this) {
            case DEC -> new BigInteger(s);
            case HEX -> new BigInteger(s.startsWith("0x") || s.startsWith("0X") ? s.substring(2) : s, 16);
            // java.util.Base64 accepts input with or without '=' padding.
            case BASE64 -> new BigInteger(1, Base64.getDecoder().decode(s.replace('-', '+').replace('_', '/')));
        };
    }

    /**
     * The first format that every sample matches, in the order DEC, HEX, BASE64; null when none does.
     * Deciding over many samples avoids mistaking a hex value that happens to contain only digits.
     */
    static OutputFormat detect(List<String> samples) {
        for (OutputFormat f : values()) {
            boolean all = !samples.isEmpty();
            for (String s : samples) {
                if (!f.matches(s)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return f;
            }
        }
        return null;
    }
}
