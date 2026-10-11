package sourcetutor.core.definitions;

import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageKeyword;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Java SE の API 文書（Javadoc）の索引を読む。
 *
 * <ul>
 *   <li>element-list … 「module:java.base」の行の後にそのモジュールのパッケージが並ぶテキスト。</li>
 *   <li>type-search-index.js … 検索窓が使う全型の索引（typeSearchIndex = [{"p":"java.util","l":"Map.Entry"}, …]）。</li>
 * </ul>
 * どちらも Javadoc の検索機能が読むための機械向けファイルなので、画面の HTML より構成が安定している。
 * 型の説明ページの URL は「{API}/{モジュール}/{パッケージを / 区切り}/{型名}.html」になる（入れ子の型は Outer.Inner.html）。
 */
public final class JavadocIndexParser {
    private JavadocIndexParser() { }

    private static final Pattern OBJECT = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern FIELD = Pattern.compile("\"(\\w+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** API 文書の置き場所（末尾の / あり）。 */
    public static String apiBase(String version) {
        return "https://docs.oracle.com/en/java/javase/" + version + "/docs/api/";
    }

    /** element-list からモジュールとパッケージ。 */
    public static List<LanguageKeyword> parseElementList(String text, String version, String sourceKey) {
        var list = new ArrayList<LanguageKeyword>();
        if (text == null) return list;
        var base = apiBase(version);
        String module = null;
        for (var raw : text.split("\\R")) {
            var line = raw.strip();
            if (line.isEmpty()) continue;
            if (line.startsWith("module:")) {
                module = line.substring(7).strip();
                list.add(new LanguageKeyword(DefinitionTech.JAVA_API, KeywordCategory.MODULE, module,
                        "Java SE " + version, base + module + "/module-summary.html", sourceKey));
                continue;
            }
            if (!line.matches("[A-Za-z_][\\w.]*")) continue;
            var url = module == null ? base + line.replace('.', '/') + "/package-summary.html"
                    : base + module + "/" + line.replace('.', '/') + "/package-summary.html";
            list.add(new LanguageKeyword(DefinitionTech.JAVA_API, KeywordCategory.PACKAGE, line,
                    module == null ? "" : module, url, sourceKey));
        }
        return list;
    }

    /** element-list の結果から「パッケージ → モジュール」。 */
    public static Map<String, String> packageModules(List<LanguageKeyword> elementList) {
        var map = new HashMap<String, String>();
        for (var k : elementList) if (k.category == KeywordCategory.PACKAGE) map.put(k.keyword, k.detail);
        return map;
    }

    /**
     * type-search-index.js から全型。
     *
     * @param packageModules パッケージ → モジュール（element-list から。索引に "m" が無い版のため）
     */
    public static List<LanguageKeyword> parseTypeIndex(String js, String version, Map<String, String> packageModules, String sourceKey) {
        var list = new ArrayList<LanguageKeyword>();
        if (js == null) return list;
        var base = apiBase(version);
        var unique = new LinkedHashMap<String, LanguageKeyword>();
        var m = OBJECT.matcher(js);
        while (m.find()) {
            var fields = new HashMap<String, String>();
            var f = FIELD.matcher(m.group(1));
            while (f.find()) fields.put(f.group(1), f.group(2));
            var pkg = fields.get("p");
            var label = fields.get("l");
            if (pkg == null || label == null || label.isEmpty()) continue;
            var module = fields.getOrDefault("m", packageModules == null ? null : packageModules.get(pkg));
            if (module == null) module = "";
            var url = base + (module.isEmpty() ? "" : module + "/") + pkg.replace('.', '/') + "/" + label + ".html";
            var k = new LanguageKeyword(DefinitionTech.JAVA_API, KeywordCategory.TYPE, pkg + "." + label, module, url, sourceKey);
            unique.putIfAbsent(k.key(), k);
        }
        list.addAll(unique.values());
        return list;
    }
}
