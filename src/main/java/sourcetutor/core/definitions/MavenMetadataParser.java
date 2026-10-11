package sourcetutor.core.definitions;

import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.LanguageFeature;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Maven Central の maven-metadata.xml（repo.maven.apache.org/maven2/{group}/{artifact}/maven-metadata.xml）を読む。
 *
 * &lt;latest&gt; / &lt;release&gt; はプレリリース（4.0.0-beta-5 など）を指すことがあるので、
 * 手順書には &lt;versions&gt; から「最新の安定版」を選び直して載せる。
 * mssql-jdbc のように「13.6.0.jre11」「13.6.0.jre8」と同じ版に印違いが並ぶものは、
 * 今使っている版と同じ印（jre11）のものから選ぶ。
 */
public final class MavenMetadataParser {
    private MavenMetadataParser() { }

    public static final String REPO = "https://repo.maven.apache.org/maven2/";

    private static final Pattern VERSION = Pattern.compile("<version>\\s*([^<\\s]+)\\s*</version>");
    private static final Pattern PRE_RELEASE = Pattern.compile("(?i)(alpha|beta|\\brc\\d*|-rc|\\.rc|cr\\d|-m\\d+|\\.m\\d+|milestone|snapshot|preview|-ea\\b|\\bea\\d)");

    /** 読んだ結果。 */
    public record Metadata(String groupId, String artifactId, String latest, String release, List<String> versions, String lastUpdated) {
        /** 安定版の中で一番新しいもの（qualifierHint と同じ印のものを優先）。 */
        public String latestStable(String qualifierHint) {
            String best = null;
            var hint = qualifierOf(qualifierHint);
            for (var v : versions) {
                if (isPreRelease(v)) continue;
                if (!hint.isEmpty() && !qualifierOf(v).equals(hint)) continue;
                if (best == null || compareVersions(v, best) > 0) best = v;
            }
            if (best == null && !hint.isEmpty()) return latestStable(null);
            return best;
        }

        /** 「2026-09-10 更新」の形（読めなければ空）。 */
        public String lastUpdatedText() {
            if (lastUpdated == null || lastUpdated.length() < 8) return "";
            return lastUpdated.substring(0, 4) + "-" + lastUpdated.substring(4, 6) + "-" + lastUpdated.substring(6, 8);
        }
    }

    public static Metadata parse(String xml) {
        if (xml == null || !xml.contains("<metadata")) return null;
        var versions = new ArrayList<String>();
        var m = VERSION.matcher(section(xml, "<versions>", "</versions>"));
        while (m.find()) versions.add(m.group(1));
        return new Metadata(tag(xml, "groupId"), tag(xml, "artifactId"), tag(xml, "latest"), tag(xml, "release"), versions, tag(xml, "lastUpdated"));
    }

    /** 手順書用の 1 件にする。 */
    public static LanguageFeature toFeature(Metadata md, String currentVersion, String sourceKey) {
        var stable = md.latestStable(currentVersion);
        var ga = md.groupId() + ":" + md.artifactId();
        var sb = new StringBuilder();
        sb.append("最新の安定版 ").append(stable == null ? "（なし）" : stable);
        if (md.release() != null && !md.release().isEmpty() && !md.release().equals(stable)) {
            sb.append("／最新の公開版 ").append(md.release());
            if (isPreRelease(md.release())) sb.append("（プレリリース）");
        }
        if (!md.lastUpdatedText().isEmpty()) sb.append("／").append(md.lastUpdatedText()).append(" 更新");
        return new LanguageFeature(DefinitionTech.MAVEN, "latest", md.release(), ga, sb.toString(),
                "https://central.sonatype.com/artifact/" + md.groupId() + "/" + md.artifactId(),
                stable == null ? "" : stable, sourceKey);
    }

    /** maven-metadata.xml の URL。 */
    public static String metadataUrl(String template, String groupId, String artifactId) {
        return template.replace("{GROUP}", groupId.replace('.', '/')).replace("{ARTIFACT}", artifactId);
    }

    public static boolean isPreRelease(String version) {
        return version != null && PRE_RELEASE.matcher(version).find();
    }

    /** 版の末尾の印（13.6.0.jre11 → jre11、5.13.4 → 空）。 */
    static String qualifierOf(String version) {
        if (version == null) return "";
        var parts = version.split("[.-]");
        var sb = new StringBuilder();
        for (var p : parts) {
            if (!p.isEmpty() && !Character.isDigit(p.charAt(0)) && !isPreRelease(p)) sb.append(p.toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    /** 版の大小（数字は数として比べ、文字はプレリリースを小さく扱う）。 */
    public static int compareVersions(String a, String b) {
        var pa = a.split("[.-]");
        var pb = b.split("[.-]");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            var x = i < pa.length ? pa[i] : "";
            var y = i < pb.length ? pb[i] : "";
            boolean nx = x.matches("\\d+");
            boolean ny = y.matches("\\d+");
            int c;
            if (nx && ny) c = Long.compare(Long.parseLong(x), Long.parseLong(y));
            else if (nx) c = y.isEmpty() || isPreRelease(y) ? 1 : 1;
            else if (ny) c = x.isEmpty() || isPreRelease(x) ? -1 : -1;
            else if (x.isEmpty()) c = isPreRelease(y) ? 1 : -1;
            else if (y.isEmpty()) c = isPreRelease(x) ? -1 : 1;
            else c = x.compareToIgnoreCase(y);
            if (c != 0) return c;
        }
        return 0;
    }

    private static String tag(String xml, String name) {
        var m = Pattern.compile("<" + name + ">\\s*([^<]*?)\\s*</" + name + ">").matcher(xml);
        return m.find() ? m.group(1) : "";
    }

    private static String section(String xml, String start, String end) {
        int s = xml.indexOf(start);
        if (s < 0) return "";
        int e = xml.indexOf(end, s);
        return e < 0 ? xml.substring(s) : xml.substring(s, e);
    }
}
