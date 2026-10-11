package sourcetutor.core.analysis;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import sourcetutor.core.models.MavenDependency;
import sourcetutor.core.models.MavenPlugin;
import sourcetutor.core.models.PomInfo;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * pom.xml を読む（JDK 標準の DOM のみ使用）。
 *
 * ${mssql.version} のような properties の参照は解決して {@link MavenDependency#version} に入れ、
 * 書かれたままの値は {@link MavenDependency#rawVersion} に残す（手順書では両方を見せる）。
 * XML として壊れていても、正規表現で依存だけは拾い直す。
 */
public final class PomParser {
    private PomParser() { }

    /** よく使う依存の用途（groupId:artifactId → 説明）。groupId だけで引けるものは groupId をキーにする。 */
    private static final Map<String, String> PURPOSES = Map.ofEntries(
            Map.entry("com.microsoft.sqlserver:mssql-jdbc", "SQL Server へ接続する JDBC ドライバー"),
            Map.entry("com.microsoft.sqlserver:mssql-jdbc_auth", "Windows 統合認証で SQL Server へ接続するための DLL（x64）"),
            Map.entry("com.zaxxer:HikariCP", "データベース接続を使い回す接続プール"),
            Map.entry("com.fasterxml.jackson.core:jackson-databind", "JSON の読み書き（オブジェクトと JSON の相互変換）"),
            Map.entry("com.microsoft.azure:msal4j", "Microsoft Entra ID（旧 Azure AD）でサインインするためのライブラリ"),
            Map.entry("org.eclipse.angus:angus-mail", "メール送信（Jakarta Mail の実装）"),
            Map.entry("org.slf4j:slf4j-nop", "ログ出力の受け皿（何も出力しない実装。ライブラリの警告を消す）"),
            Map.entry("org.slf4j:slf4j-api", "ログ出力の共通窓口"),
            Map.entry("org.junit.jupiter:junit-jupiter", "単体テスト（JUnit 5）。@Test を付けたメソッドを mvn test で実行する"),
            Map.entry("org.junit.jupiter:junit-jupiter-api", "単体テスト（JUnit 5）の書き方の部品"),
            Map.entry("junit:junit", "単体テスト（JUnit 4）"),
            Map.entry("org.mockito:mockito-core", "テスト用の偽物（モック）を作る"),
            Map.entry("org.assertj:assertj-core", "テストの確認を読みやすく書く"),
            Map.entry("com.google.code.gson:gson", "JSON の読み書き"),
            Map.entry("org.postgresql:postgresql", "PostgreSQL へ接続する JDBC ドライバー"),
            Map.entry("com.mysql:mysql-connector-j", "MySQL へ接続する JDBC ドライバー"),
            Map.entry("org.xerial:sqlite-jdbc", "SQLite へ接続する JDBC ドライバー"),
            Map.entry("org.apache.poi:poi-ooxml", "Excel / Word のファイルを読み書きする"),
            Map.entry("com.formdev:flatlaf", "Swing の見た目（ルック＆フィール）を今風にする"));

    private static final Map<String, String> PLUGIN_PURPOSES = Map.of(
            "maven-compiler-plugin", "Java のソースをコンパイルする（javac を呼ぶ）",
            "maven-surefire-plugin", "mvn test で JUnit のテストを実行する",
            "maven-jar-plugin", "コンパイルしたクラスを JAR にまとめる（起動クラスをマニフェストに書く）",
            "maven-dependency-plugin", "依存ライブラリや DLL を指定のフォルダーへコピーする",
            "maven-resources-plugin", "src/main/resources を出力フォルダーへコピーする",
            "maven-shade-plugin", "依存ライブラリを 1 つの JAR にまとめる",
            "maven-assembly-plugin", "配布用のまとめ（zip や依存込み JAR）を作る",
            "exec-maven-plugin", "mvn exec:java でアプリを起動する",
            "maven-failsafe-plugin", "結合テストを実行する");

    /** 依存の用途の説明（分からなければ空）。 */
    public static String purposeOf(String groupId, String artifactId) {
        var p = PURPOSES.get(groupId + ":" + artifactId);
        if (p != null) return p;
        if (groupId.startsWith("org.junit")) return "単体テスト（JUnit）";
        if (artifactId.contains("jdbc")) return "データベースへ接続する JDBC ドライバー";
        return "";
    }

    /** プラグインの用途の説明。 */
    public static String pluginPurposeOf(String artifactId) {
        return PLUGIN_PURPOSES.getOrDefault(artifactId, "");
    }

    public static PomInfo parse(String xml, String path) {
        var info = new PomInfo();
        info.path = path == null ? "pom.xml" : path;
        if (xml == null || xml.isBlank()) {
            info.parseWarning = "中身が空です。";
            return info;
        }
        try {
            var f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.strip().getBytes(StandardCharsets.UTF_8)));
            var root = doc.getDocumentElement();
            info.groupId = text(child(root, "groupId"));
            info.artifactId = text(child(root, "artifactId"));
            info.version = text(child(root, "version"));
            var packaging = text(child(root, "packaging"));
            if (!packaging.isEmpty()) info.packaging = packaging;
            info.name = text(child(root, "name"));
            info.description = text(child(root, "description"));
            var parent = child(root, "parent");
            if (parent != null) {
                info.parentCoordinates = text(child(parent, "groupId")) + ":" + text(child(parent, "artifactId")) + ":" + text(child(parent, "version"));
                if (info.groupId.isEmpty()) info.groupId = text(child(parent, "groupId"));
                if (info.version.isEmpty()) info.version = text(child(parent, "version"));
            }
            var props = child(root, "properties");
            if (props != null) {
                for (var p : children(props)) info.properties.put(p.getTagName(), text(p));
            }
            info.properties.putIfAbsent("project.version", info.version);
            info.properties.putIfAbsent("project.groupId", info.groupId);
            info.properties.putIfAbsent("project.artifactId", info.artifactId);

            var deps = child(root, "dependencies");
            if (deps != null) {
                for (var d : children(deps)) {
                    if (!d.getTagName().equals("dependency")) continue;
                    var dep = new MavenDependency();
                    dep.groupId = text(child(d, "groupId"));
                    dep.artifactId = text(child(d, "artifactId"));
                    dep.rawVersion = text(child(d, "version"));
                    dep.version = resolve(dep.rawVersion, info.properties);
                    var scope = text(child(d, "scope"));
                    if (!scope.isEmpty()) dep.scope = scope;
                    var type = text(child(d, "type"));
                    if (!type.isEmpty()) dep.type = type;
                    var classifier = text(child(d, "classifier"));
                    if (!classifier.isEmpty()) dep.classifier = classifier;
                    dep.purpose = purposeOf(dep.groupId, dep.artifactId);
                    info.dependencies.add(dep);
                }
            }

            var modules = child(root, "modules");
            if (modules != null) for (var m : children(modules)) info.modules.add(text(m));

            var build = child(root, "build");
            if (build != null) {
                var fn = text(child(build, "finalName"));
                if (!fn.isEmpty()) info.finalName = resolve(fn, info.properties);
                var plugins = child(build, "plugins");
                if (plugins != null) {
                    for (var p : children(plugins)) {
                        if (!p.getTagName().equals("plugin")) continue;
                        info.plugins.add(readPlugin(p, info));
                    }
                }
            }
            info.javaRelease = firstNonEmpty(info.properties.get("maven.compiler.release"),
                    info.properties.get("maven.compiler.source"), info.properties.get("java.version"));
            var compiler = info.plugin("maven-compiler-plugin");
            if (info.javaRelease == null && compiler != null) info.javaRelease = compiler.notableConfig.get("release");
            info.sourceEncoding = info.properties.get("project.build.sourceEncoding");
            for (var p : info.plugins) {
                var main = p.notableConfig.get("mainClass");
                if (main != null && !main.isEmpty()) {
                    info.mainClass = main;
                    break;
                }
            }
        } catch (Exception ex) {
            info.parseWarning = "XML として読めなかったため、正規表現で拾い直しました（" + ex.getMessage() + "）";
            fallback(xml, info);
        }
        return info;
    }

    private static MavenPlugin readPlugin(Element p, PomInfo info) {
        var plugin = new MavenPlugin();
        var g = text(child(p, "groupId"));
        if (!g.isEmpty()) plugin.groupId = g;
        plugin.artifactId = text(child(p, "artifactId"));
        plugin.version = resolve(text(child(p, "version")), info.properties);
        collectConfig(child(p, "configuration"), plugin, info);
        var execs = child(p, "executions");
        if (execs != null) {
            for (var e : children(execs)) {
                var id = text(child(e, "id"));
                var phase = text(child(e, "phase"));
                plugin.executions.put(id.isEmpty() ? "default" : id, phase);
                var goals = child(e, "goals");
                if (goals != null) for (var goal : children(goals)) plugin.goals.add(text(goal));
                collectConfig(child(e, "configuration"), plugin, info);
            }
        }
        return plugin;
    }

    private static final List<String> NOTABLE = List.of("mainClass", "release", "argLine", "outputDirectory",
            "destFileName", "includeScope", "classpathPrefix", "addClasspath", "workingDirectory", "source", "target");

    private static void collectConfig(Element config, MavenPlugin plugin, PomInfo info) {
        if (config == null) return;
        var all = config.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            var e = (Element) all.item(i);
            if (NOTABLE.contains(e.getTagName()) && children(e).isEmpty()) {
                var value = resolve(text(e), info.properties);
                // execution ごとに出力先が違うことがある（lib と native など）。; でつないで全部残す
                plugin.notableConfig.merge(e.getTagName(), value, (a, b) -> a.equals(b) || a.contains(b) ? a : a + ";" + b);
            }
        }
    }

    /** ${name} を properties の値に置き換える（見つからないものはそのまま）。 */
    public static String resolve(String value, Map<String, String> properties) {
        if (value == null) return "";
        var current = value;
        for (int round = 0; round < 5 && current.contains("${"); round++) {
            var m = Pattern.compile("\\$\\{([^}]+)}").matcher(current);
            var sb = new StringBuilder();
            while (m.find()) {
                var v = properties.get(m.group(1));
                m.appendReplacement(sb, Matcher.quoteReplacement(v == null ? m.group(0) : v));
            }
            m.appendTail(sb);
            if (sb.toString().equals(current)) break;
            current = sb.toString();
        }
        return current;
    }

    private static void fallback(String xml, PomInfo info) {
        var g = Pattern.compile("<artifactId>\\s*([^<]+?)\\s*</artifactId>").matcher(xml);
        if (g.find()) info.artifactId = g.group(1);
        var props = Pattern.compile("<(maven\\.compiler\\.release|project\\.build\\.sourceEncoding)>\\s*([^<]+?)\\s*</").matcher(xml);
        while (props.find()) info.properties.put(props.group(1), props.group(2));
        info.javaRelease = info.properties.get("maven.compiler.release");
        info.sourceEncoding = info.properties.get("project.build.sourceEncoding");
        var dep = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL).matcher(xml);
        while (dep.find()) {
            var body = dep.group(1);
            var d = new MavenDependency();
            d.groupId = tag(body, "groupId");
            d.artifactId = tag(body, "artifactId");
            d.rawVersion = tag(body, "version");
            d.version = resolve(d.rawVersion, info.properties);
            var scope = tag(body, "scope");
            if (!scope.isEmpty()) d.scope = scope;
            d.purpose = purposeOf(d.groupId, d.artifactId);
            if (!d.artifactId.isEmpty()) info.dependencies.add(d);
        }
    }

    private static String tag(String body, String name) {
        var m = Pattern.compile("<" + name + ">\\s*([^<]*?)\\s*</" + name + ">").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    private static String firstNonEmpty(String... values) {
        for (var v : values) if (v != null && !v.isBlank()) return v.strip();
        return null;
    }

    private static Element child(Element parent, String name) {
        if (parent == null) return null;
        for (var n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE && ((Element) n).getTagName().equals(name)) return (Element) n;
        }
        return null;
    }

    private static List<Element> children(Element parent) {
        var list = new ArrayList<Element>();
        if (parent == null) return list;
        for (var n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE) list.add((Element) n);
        }
        return list;
    }

    private static String text(Element e) {
        return e == null ? "" : e.getTextContent().strip();
    }
}
