package sourcetutor.core.definitions;

import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.LanguageFeature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * OpenJDK のプロジェクトページを読む。
 *
 * <ul>
 *   <li>{@link #parseReleases} … openjdk.org/projects/jdk/ の「Releases」から版と GA 日（開発中かどうか）。</li>
 *   <li>{@link #parseJeps} … openjdk.org/projects/jdk/{N}/ の「Features」から JEP 番号と題名。</li>
 * </ul>
 * JEP 一覧は版によって書き方が 2 通りある（JDK 10 は「286: &lt;a&gt;…&lt;/a&gt;&lt;br/&gt;」、JDK 11 以降は表）。
 * どちらも「番号: リンク」の並びなので、同じ正規表現で拾う。
 */
public final class OpenJdkParser {
    private OpenJdkParser() { }

    public static final String JDK_BASE = "https://openjdk.org/projects/jdk/";

    private static final Pattern RELEASE = Pattern.compile("<li>\\s*<a href=\"(\\d+)/\">\\s*(\\d+)\\s*</a>\\s*\\(([^)]*)\\)\\s*</li>");
    private static final Pattern GA_DATE = Pattern.compile("GA\\s+(\\d{4}/\\d{2}/\\d{2})");
    private static final Pattern JEP = Pattern.compile("(\\d{2,5}):\\s*(?:</td>\\s*<td>\\s*)?<a href=\"([^\"]*jeps/(\\d+))\">(.*?)</a>", Pattern.DOTALL);
    private static final Pattern STATUS = Pattern.compile("\\(([^()]*\\b(?:Preview|Incubator|Experimental|Standard)\\b[^()]*)\\)\\s*$", Pattern.CASE_INSENSITIVE);

    /** リリース一覧。GA したものは説明に「GA yyyy/mm/dd」、開発中は「開発中」。 */
    public static List<LanguageFeature> parseReleases(String html, String sourceKey) {
        var list = new ArrayList<LanguageFeature>();
        if (html == null) return list;
        var releases = html.indexOf("Releases");
        var m = RELEASE.matcher(releases < 0 ? html : html.substring(releases));
        while (m.find()) {
            var version = m.group(2);
            var note = Html.text(m.group(3));
            var ga = GA_DATE.matcher(note);
            var description = ga.find() ? "GA " + ga.group(1) : note.contains("development") ? "開発中" : note;
            list.add(new LanguageFeature(DefinitionTech.JDK, version, "JDK " + version, "JDK " + version,
                    description, JDK_BASE + version + "/", ga.find(0) ? "GA" : "DEV", sourceKey));
        }
        return list;
    }

    /** GA した版（数字の昇順）。 */
    public static List<Integer> gaVersions(List<LanguageFeature> releases) {
        var list = new ArrayList<Integer>();
        for (var r : releases) {
            if (!"GA".equals(r.keywords)) continue;
            try {
                list.add(Integer.parseInt(r.version));
            } catch (NumberFormatException ignored) {
                // 数字でない版は無視
            }
        }
        list.sort(Integer::compareTo);
        return list;
    }

    /** 1 つの版の JEP 一覧。 */
    public static List<LanguageFeature> parseJeps(String html, String version, String pageUrl, String sourceKey) {
        var list = new ArrayList<LanguageFeature>();
        if (html == null) return list;
        int start = html.indexOf("id=\"Features\"");
        if (start < 0) start = html.indexOf(">Features<");
        if (start < 0) return list;
        int end = html.indexOf("<h2", start + 10);
        var body = end < 0 ? html.substring(start) : html.substring(start, end);
        var unique = new LinkedHashMap<String, LanguageFeature>();
        var m = JEP.matcher(body);
        while (m.find()) {
            var number = m.group(3);
            var title = Html.text(m.group(4));
            var url = Html.absolute(pageUrl, m.group(2));
            var status = statusOf(title);
            var matched = matchFeatures(title);
            var f = new LanguageFeature(DefinitionTech.JEP, version, "JDK " + version,
                    "JEP " + number + ": " + title, status, url, String.join(";", matched), sourceKey);
            unique.putIfAbsent(f.key(), f);
        }
        return new ArrayList<>(unique.values());
    }

    /** 題名の末尾の（Preview）などから状態を日本語で返す。 */
    public static String statusOf(String title) {
        var lower = title.toLowerCase(Locale.ROOT);
        var m = STATUS.matcher(title);
        if (m.find()) {
            var s = m.group(1).toLowerCase(Locale.ROOT);
            if (s.contains("preview")) return "プレビュー（" + m.group(1) + "）";
            if (s.contains("incubator")) return "インキュベーター（" + m.group(1) + "）";
            if (s.contains("experimental")) return "実験的（" + m.group(1) + "）";
        }
        if (lower.startsWith("deprecate") || lower.startsWith("remove")) return "削除・非推奨";
        return "正式";
    }

    /** プレビューなど、まだ正式でない JEP か。 */
    public static boolean isPreview(String title) {
        var m = STATUS.matcher(title);
        if (!m.find()) return false;
        var s = m.group(1).toLowerCase(Locale.ROOT);
        return s.contains("preview") || s.contains("incubator") || s.contains("experimental");
    }

    /** 題名から（Preview）（Standard）などを外して、比べやすい形にする。 */
    public static String normalizeTitle(String title) {
        var t = STATUS.matcher(title.strip()).replaceAll("");
        return t.toLowerCase(Locale.ROOT).replace("&", "and").replaceAll("[\\s\\u00A0]+", " ").strip();
    }

    /** 題名に対応する書き方（JavaFeature の名前）。 */
    public static List<String> matchFeatures(String title) {
        var list = new ArrayList<String>();
        var normalized = normalizeTitle(title);
        for (var f : JavaFeature.values()) {
            for (var t : f.jepTitles()) {
                if (normalizeTitle(t).equals(normalized)) {
                    list.add(f.name());
                    break;
                }
            }
        }
        return list;
    }
}
