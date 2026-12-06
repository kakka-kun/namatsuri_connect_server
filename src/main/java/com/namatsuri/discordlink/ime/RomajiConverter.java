package com.namatsuri.discordlink.ime;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 標準的な日本語IMEローマ字入力規則（chi/ti, shi/si, tsu/tu, nn, 促音, 拗音, 小文字等）を
 * ひらがなへ変換するユーティリティ。
 */
public final class RomajiConverter {
    private static final Pattern CONTAINS_JAPANESE = Pattern.compile("[\\u3040-\\u309F\\u30A0-\\u30FF\\u4E00-\\u9FFF\\u3000-\\u303F]");
    private static final Pattern CONTAINS_ASCII_LETTER = Pattern.compile("[a-zA-Z]");
    private static final Pattern ONLY_W = Pattern.compile("^[wW]+$");
    private static final Map<String, String> TABLE = new HashMap<>();

    static {
        // 母音
        put("a", "あ"); put("i", "い"); put("u", "う"); put("e", "え"); put("o", "お");
        put("yi", "い"); put("wu", "う"); put("whu", "う");

        // 小文字母音・促音・拗音
        put("xa", "ぁ"); put("xi", "ぃ"); put("xu", "ぅ"); put("xe", "ぇ"); put("xo", "ぉ");
        put("la", "ぁ"); put("li", "ぃ"); put("lu", "ぅ"); put("le", "ぇ"); put("lo", "ぉ");
        put("lya", "ゃ"); put("lyi", "ぃ"); put("lyu", "ゅ"); put("lye", "ぇ"); put("lyo", "ょ");
        put("xya", "ゃ"); put("xyi", "ぃ"); put("xyu", "ゅ"); put("xye", "ぇ"); put("xyo", "ょ");
        put("xtu", "っ"); put("xtsu", "っ"); put("ltu", "っ"); put("ltsu", "っ");
        put("xwa", "ゎ"); put("lwa", "ゎ");
        put("xka", "ヵ"); put("lka", "ヵ"); put("xke", "ヶ"); put("lke", "ヶ");

        // か行
        put("ka", "か"); put("ki", "き"); put("ku", "く"); put("ke", "け"); put("ko", "こ");
        put("ca", "か"); put("cu", "く"); put("co", "こ"); put("qu", "く");
        put("kya", "きゃ"); put("kyi", "きぃ"); put("kyu", "きゅ"); put("kye", "きぇ"); put("kyo", "きょ");
        put("qya", "くゃ"); put("qyu", "くゅ"); put("qyo", "くょ");
        put("qwa", "くぁ"); put("qwi", "くぃ"); put("qwu", "くぅ"); put("qwe", "くぇ"); put("qwo", "くぉ");
        put("qa", "くぁ"); put("qi", "くぃ"); put("qe", "くぇ"); put("qo", "くぉ");
        put("kwa", "くぁ");

        // が行
        put("ga", "が"); put("gi", "ぎ"); put("gu", "ぐ"); put("ge", "げ"); put("go", "ご");
        put("gya", "ぎゃ"); put("gyi", "ぎぃ"); put("gyu", "ぎゅ"); put("gye", "ぎぇ"); put("gyo", "ぎょ");
        put("gwa", "ぐぁ"); put("gwi", "ぐぃ"); put("gwu", "ぐぅ"); put("gwe", "ぐぇ"); put("gwo", "ぐぉ");

        // さ行
        put("sa", "さ"); put("si", "し"); put("shi", "し"); put("ci", "し");
        put("su", "す"); put("se", "せ"); put("ce", "せ"); put("so", "そ");
        put("sya", "しゃ"); put("syi", "しぃ"); put("syu", "しゅ"); put("sye", "しぇ"); put("syo", "しょ");
        put("sha", "しゃ"); put("shi", "し"); put("shu", "しゅ"); put("she", "しぇ"); put("sho", "しょ");
        put("swa", "すぁ"); put("swi", "すぃ"); put("swu", "すぅ"); put("swe", "すぇ"); put("swo", "すぉ");

        // ざ行
        put("za", "ざ"); put("zi", "じ"); put("ji", "じ"); put("zu", "ず"); put("ze", "ぜ"); put("zo", "ぞ");
        put("zya", "じゃ"); put("zyi", "じぃ"); put("zyu", "じゅ"); put("zye", "じぇ"); put("zyo", "じょ");
        put("ja", "じゃ"); put("jya", "じゃ"); put("jyi", "じぃ"); put("ju", "じゅ"); put("jyu", "じゅ");
        put("je", "じぇ"); put("jye", "じぇ"); put("jo", "じょ"); put("jyo", "じょ");

        // た行
        put("ta", "た"); put("ti", "ち"); put("chi", "ち");
        put("tu", "つ"); put("tsu", "つ");
        put("te", "て"); put("to", "と");
        put("tya", "ちゃ"); put("tyi", "ちぃ"); put("tyu", "ちゅ"); put("tye", "ちぇ"); put("tyo", "ちょ");
        put("cha", "ちゃ"); put("chu", "ちゅ"); put("che", "ちぇ"); put("cho", "ちょ");
        put("cya", "ちゃ"); put("cyi", "ちぃ"); put("cyu", "ちゅ"); put("cye", "ちぇ"); put("cyo", "ちょ");
        put("tsa", "つぁ"); put("tsi", "つぃ"); put("tse", "つぇ"); put("tso", "つぉ");
        put("tha", "てゃ"); put("thi", "てぃ"); put("thu", "てゅ"); put("the", "てぇ"); put("tho", "てょ");
        put("twa", "とぁ"); put("twi", "とぃ"); put("twu", "とぅ"); put("twe", "とぇ"); put("two", "とぉ");

        // だ行
        put("da", "だ"); put("di", "ぢ"); put("du", "づ"); put("de", "で"); put("do", "ど");
        put("dya", "ぢゃ"); put("dyi", "ぢぃ"); put("dyu", "ぢゅ"); put("dye", "ぢぇ"); put("dyo", "ぢょ");
        put("dha", "でゃ"); put("dhi", "でぃ"); put("dhu", "でゅ"); put("dhe", "でぇ"); put("dho", "でょ");
        put("dwa", "どぁ"); put("dwi", "どぃ"); put("dwu", "どぅ"); put("dwe", "どぇ"); put("dwo", "どぉ");

        // な行
        put("na", "な"); put("ni", "に"); put("nu", "ぬ"); put("ne", "ね"); put("no", "の");
        put("nya", "にゃ"); put("nyi", "にぃ"); put("nyu", "にゅ"); put("nye", "にぇ"); put("nyo", "にょ");

        // は行
        put("ha", "は"); put("hi", "ひ"); put("hu", "ふ"); put("fu", "ふ"); put("he", "へ"); put("ho", "ほ");
        put("hya", "ひゃ"); put("hyi", "ひぃ"); put("hyu", "ひゅ"); put("hye", "ひぇ"); put("hyo", "ひょ");
        put("fya", "ふゃ"); put("fyu", "ふゅ"); put("fyo", "ふょ");
        put("fa", "ふぁ"); put("fi", "ふぃ"); put("fe", "ふぇ"); put("fo", "ふぉ");
        put("fwa", "ふぁ"); put("fwi", "ふぃ"); put("fwu", "ふぅ"); put("fwe", "ふぇ"); put("fwo", "ふぉ");

        // ば行
        put("ba", "ば"); put("bi", "び"); put("bu", "ぶ"); put("be", "べ"); put("bo", "ぼ");
        put("bya", "びゃ"); put("byi", "びぃ"); put("byu", "びゅ"); put("bye", "びぇ"); put("byo", "びょ");

        // ぱ行
        put("pa", "ぱ"); put("pi", "ぴ"); put("pu", "ぷ"); put("pe", "ぺ"); put("po", "ぽ");
        put("pya", "ぴゃ"); put("pyi", "ぴぃ"); put("pyu", "ぴゅ"); put("pye", "ぴぇ"); put("pyo", "ぴょ");

        // ま行
        put("ma", "ま"); put("mi", "み"); put("mu", "む"); put("me", "め"); put("mo", "も");
        put("mya", "みゃ"); put("myi", "みぃ"); put("myu", "みゅ"); put("mye", "みぇ"); put("myo", "みょ");

        // や行
        put("ya", "や"); put("yu", "ゆ"); put("yo", "よ");

        // ら行
        put("ra", "ら"); put("ri", "り"); put("ru", "る"); put("re", "れ"); put("ro", "ろ");
        put("rya", "りゃ"); put("ryi", "りぃ"); put("ryu", "りゅ"); put("rye", "りぇ"); put("ryo", "りょ");

        // わ行・を・ん
        put("wa", "わ"); put("wi", "うぃ"); put("we", "うぇ"); put("wo", "を");
        put("wha", "うぁ"); put("whi", "うぃ"); put("whe", "うぇ"); put("who", "うぉ");
        put("nn", "ん"); put("n'", "ん"); put("xn", "ん");

        // ヴ行
        put("va", "ヴぁ"); put("vi", "ヴぃ"); put("vu", "ヴ"); put("ve", "ヴぇ"); put("vo", "ヴぉ");
        put("vya", "ヴゃ"); put("vyi", "ヴぃ"); put("vyu", "ヴゅ"); put("vye", "ヴぇ"); put("vyo", "ヴょ");
    }

    private RomajiConverter() {
    }

    private static void put(String romaji, String kana) {
        TABLE.put(romaji, kana);
    }

    public static boolean shouldConvert(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String lower = raw.toLowerCase();
        if (lower.contains("http://") || lower.contains("https://") || lower.contains("www.")) {
            return false;
        }
        if (CONTAINS_JAPANESE.matcher(raw).find()) {
            return false;
        }
        if (ONLY_W.matcher(raw.trim()).matches()) {
            return false;
        }
        return CONTAINS_ASCII_LETTER.matcher(raw).find();
    }

    public static boolean containsJapaneseKana(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u3041' && c <= '\u3096') {
                return true;
            }
        }
        return false;
    }

    public static String toHiragana(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length());
        String lower = input.toLowerCase();
        int len = lower.length();
        int i = 0;
        boolean lastWasKana = false;

        while (i < len) {
            char c = lower.charAt(i);

            // 1. nn / n' / xn -> ん
            if (i + 1 < len) {
                String two = lower.substring(i, i + 2);
                if (two.equals("nn") || two.equals("n'") || two.equals("xn")) {
                    out.append('ん');
                    i += 2;
                    lastWasKana = true;
                    continue;
                }
            }

            // 2. tch -> っ + ch...
            if (i + 2 < len && c == 't' && lower.charAt(i + 1) == 'c' && lower.charAt(i + 2) == 'h') {
                out.append('っ');
                i += 1;
                lastWasKana = true;
                continue;
            }

            // 3. 促音 (同じ子音が2連続)
            if (i + 1 < len && isSokuonConsonant(c) && lower.charAt(i + 1) == c) {
                if (c == 'w' && isStandaloneWRun(lower, i)) {
                    out.append(input.charAt(i));
                    i++;
                    lastWasKana = false;
                    continue;
                }
                out.append('っ');
                i += 1;
                lastWasKana = true;
                continue;
            }

            // 4. 最長一致 (4 -> 3 -> 2 -> 1)
            String matched = null;
            int matchedLen = 0;
            for (int l = Math.min(4, len - i); l >= 1; l--) {
                String sub = lower.substring(i, i + l);
                String kana = TABLE.get(sub);
                if (kana != null) {
                    matched = kana;
                    matchedLen = l;
                    break;
                }
            }
            if (matched != null) {
                out.append(matched);
                i += matchedLen;
                lastWasKana = true;
                continue;
            }

            // 5. 単独 n + 子音/記号/末尾 -> ん
            if (c == 'n') {
                if (i + 1 >= len) {
                    out.append('ん');
                    i++;
                    lastWasKana = true;
                    continue;
                }
                char next = lower.charAt(i + 1);
                if (!isVowel(next) && next != 'y' && next != 'n') {
                    out.append('ん');
                    i++;
                    lastWasKana = true;
                    continue;
                }
            }

            // 6. 長音記号 '-'
            if (c == '-' && lastWasKana) {
                out.append('ー');
                i++;
                continue;
            }

            out.append(input.charAt(i));
            i++;
            lastWasKana = false;
        }
        return out.toString();
    }

    private static boolean isVowel(char c) {
        return c == 'a' || c == 'i' || c == 'u' || c == 'e' || c == 'o';
    }

    private static boolean isSokuonConsonant(char c) {
        return c >= 'a' && c <= 'z' && !isVowel(c) && c != 'n';
    }

    private static boolean isStandaloneWRun(String lower, int start) {
        int j = start;
        while (j < lower.length() && lower.charAt(j) == 'w') {
            j++;
        }
        return j >= lower.length() || !isVowel(lower.charAt(j));
    }
}
