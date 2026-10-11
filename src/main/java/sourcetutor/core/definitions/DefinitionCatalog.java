package sourcetutor.core.definitions;

import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ⑦ で取り込んだ公式の定義を、手順書を作るときに引きやすい形にまとめたもの。
 *
 * 何も取り込んでいない（{@link #isEmpty()}）ときは、手順書に公式の補足を載せず、
 * 代わりに「⑦ で取り込むと載る」と案内する。公式から取れない値を推測で埋めることはしない。
 */
public final class DefinitionCatalog {
    private final Map<String, LanguageKeyword> keywords = new LinkedHashMap<>();
    private final Map<String, LanguageKeyword> operators = new LinkedHashMap<>();
    private final Map<String, LanguageKeyword> apiTypes = new HashMap<>();
    private final Map<String, LanguageKeyword> apiPackages = new HashMap<>();
    private final Map<String, LanguageKeyword> apiModules = new HashMap<>();
    private final Map<JavaFeature, List<LanguageFeature>> jepsByFeature = new EnumMap<>(JavaFeature.class);
    private final List<LanguageFeature> jeps = new ArrayList<>();
    private final Map<String, LanguageFeature> mavenLatest = new HashMap<>();
    private final List<LanguageFeature> releases = new ArrayList<>();
    private final List<LanguageFeature> specs = new ArrayList<>();
    private int keywordCount;
    private int featureCount;

    public static DefinitionCatalog empty() {
        return new DefinitionCatalog(List.of(), List.of());
    }

    public DefinitionCatalog(List<LanguageKeyword> keywordList, List<LanguageFeature> featureList) {
        keywordCount = keywordList.size();
        featureCount = featureList.size();
        for (var k : keywordList) {
            switch (k.tech) {
                case JAVA -> {
                    if (k.category == KeywordCategory.OPERATOR || k.category == KeywordCategory.SEPARATOR) operators.putIfAbsent(k.keyword, k);
                    else keywords.putIfAbsent(k.keyword, k);
                }
                case JAVA_API -> {
                    switch (k.category) {
                        case TYPE -> apiTypes.put(k.keyword, k);
                        case PACKAGE -> apiPackages.put(k.keyword, k);
                        case MODULE -> apiModules.put(k.keyword, k);
                        default -> { }
                    }
                }
                default -> { }
            }
        }
        for (var f : featureList) {
            switch (f.tech) {
                case JEP -> {
                    jeps.add(f);
                    if (f.keywords != null && !f.keywords.isBlank()) {
                        for (var name : f.keywords.split(";")) {
                            try {
                                jepsByFeature.computeIfAbsent(JavaFeature.valueOf(name.strip()), x -> new ArrayList<>()).add(f);
                            } catch (IllegalArgumentException ignored) {
                                // 古い版のアプリで保存した名前は無視
                            }
                        }
                    }
                }
                case MAVEN -> mavenLatest.put(f.featureName, f);
                case JDK -> releases.add(f);
                case JAVA_SPEC -> specs.add(f);
                default -> { }
            }
        }
        Comparator<LanguageFeature> byVersion = Comparator.comparingInt(f -> parseInt(f.version));
        for (var list : jepsByFeature.values()) list.sort(byVersion);
        jeps.sort(byVersion);
        releases.sort(byVersion.reversed());
        specs.sort(byVersion.reversed());
    }

    public boolean isEmpty() {
        return keywordCount == 0 && featureCount == 0;
    }

    public boolean hasKeywords() {
        return !keywords.isEmpty();
    }

    public boolean hasJeps() {
        return !jeps.isEmpty();
    }

    public boolean hasApi() {
        return !apiTypes.isEmpty() || !apiPackages.isEmpty();
    }

    public boolean hasMaven() {
        return !mavenLatest.isEmpty();
    }

    public int keywordCount() {
        return keywordCount;
    }

    public int featureCount() {
        return featureCount;
    }

    /** JLS のキーワード・リテラル（語 → 定義）。 */
    public LanguageKeyword keyword(String word) {
        return keywords.get(word);
    }

    public LanguageKeyword operator(String token) {
        return operators.get(token);
    }

    public List<LanguageKeyword> keywords() {
        return new ArrayList<>(keywords.values());
    }

    /** 完全修飾名の型（java.util.List）。 */
    public LanguageKeyword apiType(String qualifiedName) {
        return apiTypes.get(qualifiedName);
    }

    public LanguageKeyword apiPackage(String name) {
        return apiPackages.get(name);
    }

    public LanguageKeyword apiModule(String name) {
        return apiModules.get(name);
    }

    public int apiTypeCount() {
        return apiTypes.size();
    }

    /** その書き方が正式になった JEP（プレビューでない最初のもの。無ければ null）。 */
    public LanguageFeature finalizedJep(JavaFeature feature) {
        for (var f : jepsByFeature.getOrDefault(feature, List.of())) {
            if (!OpenJdkParser.isPreview(titleOf(f))) return f;
        }
        return null;
    }

    /** その書き方のプレビュー版の JEP（古い順）。 */
    public List<LanguageFeature> previewJeps(JavaFeature feature) {
        var list = new ArrayList<LanguageFeature>();
        for (var f : jepsByFeature.getOrDefault(feature, List.of())) {
            if (OpenJdkParser.isPreview(titleOf(f))) list.add(f);
        }
        return list;
    }

    /** 題名で JEP を探す（正式のもの。例: "Packaging Tool"、"UTF-8 by Default"）。 */
    public LanguageFeature jepByTitle(String title) {
        var target = OpenJdkParser.normalizeTitle(title);
        for (var f : jeps) {
            var t = titleOf(f);
            if (!OpenJdkParser.isPreview(t) && OpenJdkParser.normalizeTitle(t).equals(target)) return f;
        }
        return null;
    }

    /** 「JEP 395: Records」から「Records」を取り出す。 */
    public static String titleOf(LanguageFeature jep) {
        int colon = jep.featureName.indexOf(": ");
        return colon < 0 ? jep.featureName : jep.featureName.substring(colon + 2);
    }

    /** 「JEP 395」の部分。 */
    public static String numberOf(LanguageFeature jep) {
        int colon = jep.featureName.indexOf(':');
        return colon < 0 ? jep.featureName : jep.featureName.substring(0, colon);
    }

    /** Maven の最新版（groupId:artifactId）。 */
    public LanguageFeature maven(String coordinates) {
        return mavenLatest.get(coordinates);
    }

    /** GA した最新の JDK（無ければ null）。 */
    public LanguageFeature latestGaJdk() {
        for (var r : releases) if (r.description != null && r.description.startsWith("GA")) return r;
        return null;
    }

    /** 開発中の JDK（無ければ null）。 */
    public LanguageFeature developmentJdk() {
        for (var r : releases) if ("開発中".equals(r.description)) return r;
        return null;
    }

    /** 指定の版の JDK のリリース情報。 */
    public LanguageFeature jdk(int version) {
        for (var r : releases) if (parseInt(r.version) == version) return r;
        return null;
    }

    /** 最新の JLS（無ければ null）。 */
    public LanguageFeature latestJls() {
        for (var s : specs) if ("JLS".equals(s.keywords)) return s;
        return null;
    }

    /** JLS のキーワードを取り込んだときの版（説明の「JLS §3.9（Java SE 27）」から）。 */
    public String keywordSpecVersion() {
        for (var k : keywords.values()) {
            if (k.detail == null) continue;
            var m = java.util.regex.Pattern.compile("Java SE (\\d+)").matcher(k.detail);
            if (m.find()) return m.group(1);
        }
        return null;
    }

    /** API 文書の版（型の URL から）。 */
    public String apiVersion() {
        for (var k : apiTypes.values()) {
            var m = java.util.regex.Pattern.compile("/javase/(\\d+)/").matcher(k.docUrl == null ? "" : k.docUrl);
            if (m.find()) return m.group(1);
        }
        for (var k : apiPackages.values()) {
            var m = java.util.regex.Pattern.compile("/javase/(\\d+)/").matcher(k.docUrl == null ? "" : k.docUrl);
            if (m.find()) return m.group(1);
        }
        return null;
    }

    static int parseInt(String s) {
        try {
            return Integer.parseInt(s.strip());
        } catch (Exception ex) {
            return 0;
        }
    }

    /** 技術ごとの件数（画面の帯に出す）。 */
    public Map<DefinitionTech, Integer> countsByTech(List<LanguageKeyword> keywordList, List<LanguageFeature> featureList) {
        var map = new EnumMap<DefinitionTech, Integer>(DefinitionTech.class);
        for (var k : keywordList) map.merge(k.tech, 1, Integer::sum);
        for (var f : featureList) map.merge(f.tech, 1, Integer::sum);
        return map;
    }
}
