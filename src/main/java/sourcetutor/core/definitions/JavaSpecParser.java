package sourcetutor.core.definitions;

import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Oracle が公開している Java SE の仕様書（docs.oracle.com/javase/specs/）を読む。
 *
 * <ul>
 *   <li>{@link #parseSpecIndex} … 版一覧のページから「Java SE 27 / 26 / 25 …」と JLS・JVMS の URL を取る（最新版の発見）。</li>
 *   <li>{@link #parseLexical} … JLS 第 3 章（字句構造）から §3.9 のキーワード（予約語・文脈キーワード）、
 *       §3.11 の区切り子、§3.12 の演算子を取る。</li>
 * </ul>
 * どちらもブラウザーで見る HTML だが、構成は docbook の生成物で版をまたいで同じ（SE 8〜27 で確認）。
 * 目印（a name="jls-ReservedKeyword" など）が見つからなければ 0 件を返し、呼び出し側で「失敗」とする。
 */
public final class JavaSpecParser {
    private JavaSpecParser() { }

    public static final String SPEC_BASE = "https://docs.oracle.com/javase/specs/";

    private static final Pattern VERSION_HEADING = Pattern.compile("<h2[^>]*>\\s*Java SE (\\d+)\\s*</h2>(.*?)(?=<h2|$)", Pattern.DOTALL);
    private static final Pattern JLS_LINK = Pattern.compile("href=\"(jls/se(\\d+)/html/index\\.html)\"");
    private static final Pattern JVMS_LINK = Pattern.compile("href=\"(jvms/se(\\d+)/html/index\\.html)\"");
    private static final Pattern JSR_LINK = Pattern.compile("<a href=\"(https://jcp\\.org/[^\"]+)\">\\s*(JSR\\s*\\d+)");
    private static final Pattern CODE_LITERAL = Pattern.compile("<code class=\"literal\">([^<]*)");

    /** 版一覧から、Java SE の版ごとの JLS / JVMS を取る。新しい版が先頭。 */
    public static List<LanguageFeature> parseSpecIndex(String html, String sourceKey) {
        var list = new ArrayList<LanguageFeature>();
        if (html == null) return list;
        var m = VERSION_HEADING.matcher(html);
        while (m.find()) {
            var version = m.group(1);
            var body = m.group(2);
            var jls = JLS_LINK.matcher(body);
            if (jls.find()) {
                var jsr = JSR_LINK.matcher(body);
                var jsrText = jsr.find() ? "（" + jsr.group(2).replaceAll("\\s+", " ") + "）" : "";
                list.add(new LanguageFeature(DefinitionTech.JAVA_SPEC, version, "Java SE " + version,
                        "Java 言語仕様（JLS）Java SE " + version,
                        "The Java Language Specification, Java SE " + version + " Edition" + jsrText,
                        SPEC_BASE + jls.group(1), "JLS", sourceKey));
            }
            var jvms = JVMS_LINK.matcher(body);
            if (jvms.find()) {
                list.add(new LanguageFeature(DefinitionTech.JAVA_SPEC, version, "Java SE " + version,
                        "Java 仮想マシン仕様（JVMS）Java SE " + version,
                        "The Java Virtual Machine Specification, Java SE " + version + " Edition",
                        SPEC_BASE + jvms.group(1), "JVMS", sourceKey));
            }
        }
        return list;
    }

    /** 版一覧の中の最新の JLS の版（無ければ null）。 */
    public static String latestJls(List<LanguageFeature> specs) {
        int best = -1;
        for (var f : specs) {
            if (!"JLS".equals(f.keywords)) continue;
            try {
                best = Math.max(best, Integer.parseInt(f.version));
            } catch (NumberFormatException ignored) {
                // 数字でない版は無視
            }
        }
        return best < 0 ? null : String.valueOf(best);
    }

    /**
     * JLS 第 3 章からキーワード・区切り子・演算子を取る。
     *
     * @param url     取得した URL（各語の説明ページの URL を作るのに使う）
     * @param version JLS の版（説明に添える）
     */
    public static List<LanguageKeyword> parseLexical(String html, String url, String version, String sourceKey) {
        var list = new ArrayList<LanguageKeyword>();
        if (html == null) return list;
        var label = "JLS §%s（Java SE " + version + "）";
        var reserved = anchoredSection(html, "jls-ReservedKeyword", "jls-ContextualKeyword");
        for (var w : literalTokens(reserved)) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.RESERVED, w, label.formatted("3.9"), url + "#jls-3.9", sourceKey));
        }
        var contextual = anchoredSection(html, "jls-ContextualKeyword", null);
        for (var w : literalTokens(contextual)) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.CONTEXTUAL, w, label.formatted("3.9"), url + "#jls-3.9", sourceKey));
        }
        var separators = anchoredSection(html, "jls-Separator", null);
        for (var w : literalTokens(separators)) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.SEPARATOR, w, label.formatted("3.11"), url + "#jls-3.11", sourceKey));
        }
        var operators = anchoredSection(html, "jls-Operator", null);
        for (var w : literalTokens(operators)) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.OPERATOR, w, label.formatted("3.12"), url + "#jls-3.12", sourceKey));
        }
        // true / false / null はキーワードではなくリテラル（§3.9 の注記にそう書かれている）
        var keywordSection = section(html, ">3.9.&nbsp;Keywords", ">3.10.&nbsp;Literals");
        if (keywordSection.contains("boolean literals")) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.LITERAL, "true", label.formatted("3.10.3"), url + "#jls-3.10.3", sourceKey));
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.LITERAL, "false", label.formatted("3.10.3"), url + "#jls-3.10.3", sourceKey));
        }
        if (keywordSection.contains("null literal")) {
            list.add(new LanguageKeyword(DefinitionTech.JAVA, KeywordCategory.LITERAL, "null", label.formatted("3.10.8"), url + "#jls-3.10.8", sourceKey));
        }
        // 同じ語が 2 回出ることはないはずだが、念のため一意キーで落とす
        var unique = new LinkedHashMap<String, LanguageKeyword>();
        for (var k : list) unique.putIfAbsent(k.key(), k);
        return new ArrayList<>(unique.values());
    }

    /**
     * 生成規則（ReservedKeyword など）の目印から切り出す。目印の書き方は版で違う
     * （SE 25 までは &lt;a name="jls-ReservedKeyword"&gt;、SE 27 は &lt;div id="jls-ReservedKeyword"&gt;）ので両方を探す。
     * 終わりは nextKey の目印か、最初の &lt;/pre&gt;（nextKey が null のとき）。
     */
    static String anchoredSection(String html, String key, String nextKey) {
        int s = indexOfAnchor(html, key, 0);
        if (s < 0) return "";
        int e = nextKey == null ? html.indexOf("</pre>", s) : indexOfAnchor(html, nextKey, s + 1);
        return e < 0 ? html.substring(s) : html.substring(s, e);
    }

    /** name="key" か id="key" の位置（早い方。無ければ -1）。 */
    static int indexOfAnchor(String html, String key, int from) {
        int a = html.indexOf("name=\"" + key + "\"", from);
        int b = html.indexOf("id=\"" + key + "\"", from);
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    /** start の目印から end の目印までを切り出す（無ければ空）。 */
    static String section(String html, String startMark, String endMark) {
        int s = html.indexOf(startMark);
        if (s < 0) return "";
        int e = html.indexOf(endMark, s + startMark.length());
        return e < 0 ? html.substring(s) : html.substring(s, e);
    }

    /** &lt;code class="literal"&gt; の中の語を空白で区切って取り出す。 */
    static List<String> literalTokens(String fragment) {
        var list = new ArrayList<String>();
        var m = CODE_LITERAL.matcher(fragment);
        while (m.find()) {
            for (var t : Html.unescape(m.group(1)).split("[\\s\\u00A0]+")) {
                if (!t.isEmpty() && !list.contains(t)) list.add(t);
            }
        }
        return list;
    }
}
