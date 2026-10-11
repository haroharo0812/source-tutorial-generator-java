package sourcetutor.core.definitions;

import java.util.regex.Pattern;

/** HTML を文字列として扱う小さな道具（タグの除去・実体参照の復元）。 */
public final class Html {
    private Html() { }

    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NUMERIC = Pattern.compile("&#(x?)([0-9A-Fa-f]+);");

    /** タグを外し、実体参照を戻し、空白を 1 つにまとめる。 */
    public static String text(String html) {
        if (html == null) return "";
        return collapse(unescape(TAG.matcher(html).replaceAll(" ")));
    }

    /** &amp;lt; &amp;#160; などを文字に戻す。 */
    public static String unescape(String s) {
        if (s == null || s.indexOf('&') < 0) return s;
        var m = NUMERIC.matcher(s);
        var sb = new StringBuilder();
        while (m.find()) {
            int code = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
            var ch = code == 160 ? " " : new String(Character.toChars(code));
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(ch));
        }
        m.appendTail(sb);
        return sb.toString()
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&nbsp;", " ").replace("&sect;", "§").replace("&amp;", "&");
    }

    public static String collapse(String s) {
        return s.replaceAll("[\\s\\u00A0]+", " ").strip();
    }

    /** 相対 URL を絶対 URL にする。 */
    public static String absolute(String base, String href) {
        if (href == null) return null;
        if (href.startsWith("http://") || href.startsWith("https://")) return href;
        try {
            return java.net.URI.create(base).resolve(href).toString();
        } catch (IllegalArgumentException ex) {
            return href;
        }
    }
}
