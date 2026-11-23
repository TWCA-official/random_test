package rndtest;

/** Output language. English by default; Traditional Chinese with --lang zh (or zh-TW). */
final class I18n {
    private I18n() {}

    static boolean zh;

    /** Returns the text in the selected language. */
    static String t(String en, String zhTw) {
        return zh ? zhTw : en;
    }
}
