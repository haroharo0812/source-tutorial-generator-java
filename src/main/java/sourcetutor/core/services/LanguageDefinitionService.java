package sourcetutor.core.services;

import sourcetutor.core.analysis.JavaParser;
import sourcetutor.core.analysis.SourceScanner;
import sourcetutor.core.definitions.DefinitionDownloader;
import sourcetutor.core.definitions.JavaSpecParser;
import sourcetutor.core.definitions.JavadocIndexParser;
import sourcetutor.core.definitions.MavenMetadataParser;
import sourcetutor.core.definitions.OpenJdkParser;
import sourcetutor.core.models.DefinitionSource;
import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.DefinitionUpdatePlan;
import sourcetutor.core.models.DefinitionUpdatePlan.Change;
import sourcetutor.core.models.DefinitionUpdatePlan.ChangeKind;
import sourcetutor.core.models.DefinitionUpdatePlan.FetchResult;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;
import sourcetutor.core.repositories.DefinitionRepository;
import sourcetutor.core.repositories.MasterRepository;
import sourcetutor.core.repositories.ProjectRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * ⑦ 定義の更新: Java の言語仕様・JEP・標準 API・Maven の最新版を公式から取り込む。
 *
 * 流れは「取得 → 解析 → 差分の提示（STEP 1）→ ボタンで反映（STEP 2）」の 2 段階。
 * いきなり書き換えないのは、公式のページの構成が変わったときに、おかしな内容で上書きしないため。
 * 歯止めは 3 つ。
 * <ul>
 *   <li>取得できたのに解析結果が 0 件なら「失敗」として扱う（構成が変わった可能性が高い）。</li>
 *   <li>取得に失敗した取得元の定義は触らない（通信できないときに定義が消えないようにする）。</li>
 *   <li>本文の SHA-256 を持っておき、前回と同じなら「変更なし」と分かるようにする。</li>
 * </ul>
 * 取得元どうしには順番がある。版一覧で最新の JLS を、リリース一覧で GA した JDK を見つけ、
 * その値で JLS・JEP・API の URL の {JLS} {JDK} {API} を置き換える。
 */
public final class LanguageDefinitionService {
    private final DefinitionRepository definitions;
    private final MasterRepository master;
    private final ProjectRepository projects;
    private final BiFunction<Integer, String, DefinitionDownloader> downloaderFactory;

    public LanguageDefinitionService(DefinitionRepository definitions, MasterRepository master, ProjectRepository projects,
                                     BiFunction<Integer, String, DefinitionDownloader> downloaderFactory) {
        this.definitions = definitions;
        this.master = master;
        this.projects = projects;
        this.downloaderFactory = downloaderFactory == null ? DefinitionDownloader::http : downloaderFactory;
    }

    public List<DefinitionSource> getSources() throws SQLException {
        return definitions.getSources(false);
    }

    public List<LanguageKeyword> getKeywords() throws SQLException {
        return definitions.getKeywords();
    }

    public List<LanguageFeature> getFeatures() throws SQLException {
        return definitions.getFeatures();
    }

    public List<DefinitionRepository.UpdateLog> getUpdateLogs() throws SQLException {
        return definitions.getUpdateLogs(200);
    }

    /** 取得の間に共有する値（版一覧の結果で後の URL を決める）。 */
    private static final class FetchState {
        String latestJls;
        List<Integer> gaVersions = new ArrayList<>();
        String apiVersion;
        Map<String, String> packageModules;
    }

    /** STEP 1: 公式から取得して、いまの定義との差分を作る。DB はまだ書き換えない。 */
    public DefinitionUpdatePlan fetch(Consumer<String> progress, AtomicBoolean cancel) throws SQLException {
        var plan = new DefinitionUpdatePlan();
        var sources = definitions.getSources(true);
        sources.sort(Comparator.comparingInt(s -> s.fetchOrder));
        if (sources.isEmpty()) return plan;
        var settings = master.getSettings();
        int timeout = MasterRepository.getInt(settings, "definition.timeout_seconds", 60);
        var downloader = downloaderFactory.apply(timeout, settings.get("definition.user_agent"));
        var state = new FetchState();
        var current = currentState();

        for (var source : sources) {
            if (cancel != null && cancel.get()) throw new CancellationException("中止しました。");
            report(progress, plan, "取得中: " + source.title);
            var result = fetchOne(downloader, source, state, current, settings, progress, plan, cancel);
            plan.results.add(result);
            if (result.succeeded) {
                plan.keywords.addAll(result.keywords);
                plan.features.addAll(result.features);
            }
            report(progress, plan, source.title + " … " + result.statusText());
        }
        plan.latestJls = state.latestJls;
        plan.latestJdk = state.gaVersions.isEmpty() ? null : String.valueOf(state.gaVersions.getLast());

        report(progress, plan, "いまの定義と突き合わせています…");
        buildChanges(plan);
        buildUnknownToParser(plan);
        report(progress, plan, plan.hasChanges() ? "差分あり: " + plan.summary() : "差分はありません。");
        return plan;
    }

    /** DB にある定義から、取得に失敗したときの代わりの値を作る。 */
    private FetchState currentState() throws SQLException {
        var s = new FetchState();
        var features = definitions.getFeatures();
        s.latestJls = JavaSpecParser.latestJls(features.stream().filter(f -> f.tech == DefinitionTech.JAVA_SPEC).toList());
        s.gaVersions = OpenJdkParser.gaVersions(features.stream().filter(f -> f.tech == DefinitionTech.JDK).toList());
        return s;
    }

    private FetchResult fetchOne(DefinitionDownloader downloader, DefinitionSource source, FetchState state, FetchState current,
                                 Map<String, String> settings, Consumer<String> progress, DefinitionUpdatePlan plan, AtomicBoolean cancel) {
        var r = new FetchResult();
        r.source = source;
        try {
            var contents = new StringBuilder();
            switch (source.kind) {
                case SPEC_INDEX -> {
                    var html = get(downloader, source.url, r, contents);
                    r.resolvedUrl = source.url;
                    r.features.addAll(JavaSpecParser.parseSpecIndex(html, source.sourceKey));
                    state.latestJls = JavaSpecParser.latestJls(r.features);
                }
                case JDK_RELEASES -> {
                    var html = get(downloader, source.url, r, contents);
                    r.resolvedUrl = source.url;
                    r.features.addAll(OpenJdkParser.parseReleases(html, source.sourceKey));
                    state.gaVersions = OpenJdkParser.gaVersions(r.features);
                }
                case JLS_LEXICAL -> {
                    var version = firstNonNull(state.latestJls, current.latestJls, settings.getOrDefault("definition.default_jls", "25"));
                    var url = source.url.replace("{JLS}", version);
                    r.resolvedUrl = url;
                    var html = get(downloader, url, r, contents);
                    r.keywords.addAll(JavaSpecParser.parseLexical(html, url, version, source.sourceKey));
                }
                case JEP_LIST -> {
                    var versions = !state.gaVersions.isEmpty() ? state.gaVersions : current.gaVersions;
                    if (versions.isEmpty()) throw new IOException("JDK の版が分かりません（リリース一覧を先に取得してください）。");
                    int from = MasterRepository.getInt(settings, "definition.jep_from", 10);
                    var failed = new ArrayList<String>();
                    for (var v : versions) {
                        if (v < from) continue;
                        if (cancel != null && cancel.get()) throw new CancellationException("中止しました。");
                        var url = source.url.replace("{JDK}", String.valueOf(v));
                        report(progress, plan, "取得中: JDK " + v + " の JEP 一覧");
                        try {
                            var html = get(downloader, url, r, contents);
                            var jeps = OpenJdkParser.parseJeps(html, String.valueOf(v), url, source.sourceKey);
                            if (jeps.isEmpty()) failed.add("JDK " + v + "（0 件）");
                            r.features.addAll(jeps);
                        } catch (IOException ex) {
                            failed.add("JDK " + v + "（" + ex.getMessage() + "）");
                        }
                    }
                    r.resolvedUrl = source.url.replace("{JDK}", from + "〜" + versions.getLast());
                    // 1 版でも取れなければ、この取得元は失敗にする（一部だけで置き換えると、取れなかった版の JEP が消えるため）
                    if (!failed.isEmpty()) throw new IOException("取得できなかった版があります: " + String.join("、", failed));
                }
                case API_PACKAGES -> {
                    var candidates = apiVersionCandidates(state, current, settings);
                    IOException last = null;
                    for (var v : candidates) {
                        var url = source.url.replace("{API}", v);
                        try {
                            var text = get(downloader, url, r, contents);
                            r.resolvedUrl = url;
                            state.apiVersion = v;
                            r.keywords.addAll(JavadocIndexParser.parseElementList(text, v, source.sourceKey));
                            state.packageModules = JavadocIndexParser.packageModules(r.keywords);
                            last = null;
                            break;
                        } catch (IOException ex) {
                            last = ex;
                            plan.logs.add("API 文書 Java SE " + v + " は取れませんでした（" + ex.getMessage() + "）。1 つ前の版を試します。");
                        }
                    }
                    if (last != null) throw last;
                }
                case API_TYPES -> {
                    if (state.apiVersion == null || state.packageModules == null) {
                        throw new IOException("パッケージ一覧（element-list）が取れなかったため、型の URL を作れません。");
                    }
                    var url = source.url.replace("{API}", state.apiVersion);
                    r.resolvedUrl = url;
                    var js = get(downloader, url, r, contents);
                    r.keywords.addAll(JavadocIndexParser.parseTypeIndex(js, state.apiVersion, state.packageModules, source.sourceKey));
                }
                case MAVEN_METADATA -> fetchMaven(downloader, source, r, contents, settings, progress, plan, cancel);
            }
            if (r.itemCount() == 0) {
                r.succeeded = false;
                r.error = "取得できましたが、解析結果が 0 件でした。公式のページの構成が変わった可能性があります。";
                r.keywords.clear();
                r.features.clear();
                return r;
            }
            r.contentHash = SourceScanner.sha256(contents.toString());
            r.unchanged = r.contentHash.equalsIgnoreCase(source.lastContentHash == null ? "" : source.lastContentHash);
            r.succeeded = true;
        } catch (CancellationException ex) {
            throw ex;
        } catch (Exception ex) {
            r.succeeded = false;
            r.error = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            r.keywords.clear();
            r.features.clear();
        }
        return r;
    }

    /** Maven Central は座標ごとに取る。取れなかった座標は、いまの定義を引き継ぐ（消さない）。 */
    private void fetchMaven(DefinitionDownloader downloader, DefinitionSource source, FetchResult r, StringBuilder contents,
                            Map<String, String> settings, Consumer<String> progress, DefinitionUpdatePlan plan, AtomicBoolean cancel) throws Exception {
        var coordinates = new LinkedHashMap<String, String>();
        var base = settings.getOrDefault("definition.maven_base", "");
        for (var c : base.split(";")) if (c.contains(":")) coordinates.putIfAbsent(c.strip(), "");
        if (projects != null) coordinates.putAll(projects.allMavenCoordinates());
        var existing = new HashMap<String, LanguageFeature>();
        for (var f : definitions.getFeatures()) if (f.tech == DefinitionTech.MAVEN) existing.put(f.featureName, f);
        int ok = 0;
        var failed = new ArrayList<String>();
        for (var e : coordinates.entrySet()) {
            if (cancel != null && cancel.get()) throw new CancellationException("中止しました。");
            var parts = e.getKey().split(":");
            if (parts.length < 2) continue;
            var url = MavenMetadataParser.metadataUrl(source.url, parts[0], parts[1]);
            report(progress, plan, "取得中: Maven Central " + e.getKey());
            try {
                var xml = get(downloader, url, r, contents);
                var md = MavenMetadataParser.parse(xml);
                if (md == null || md.versions().isEmpty()) throw new IOException("版の一覧がありません");
                r.features.add(MavenMetadataParser.toFeature(md, e.getValue(), source.sourceKey));
                ok++;
            } catch (IOException ex) {
                failed.add(e.getKey());
                var keep = existing.get(e.getKey());
                if (keep != null) r.features.add(keep);
            }
        }
        r.resolvedUrl = source.url;
        if (!failed.isEmpty()) {
            plan.logs.add("Maven Central で見つからなかった座標 " + failed.size() + " 件（前回の値があれば引き継ぎます）: " + String.join("、", failed));
        }
        if (ok == 0 && !coordinates.isEmpty()) throw new IOException("Maven Central から 1 件も取得できませんでした。");
    }

    private static List<String> apiVersionCandidates(FetchState state, FetchState current, Map<String, String> settings) {
        var list = new ArrayList<String>();
        var versions = !state.gaVersions.isEmpty() ? state.gaVersions : current.gaVersions;
        if (!versions.isEmpty()) {
            list.add(String.valueOf(versions.getLast()));
            if (versions.size() > 1) list.add(String.valueOf(versions.get(versions.size() - 2)));
        } else {
            list.add(settings.getOrDefault("definition.default_jls", "25"));
        }
        return list;
    }

    private static String get(DefinitionDownloader downloader, String url, FetchResult r, StringBuilder contents) throws IOException {
        try {
            var text = downloader.download(url);
            if (text == null || text.isBlank()) throw new IOException("中身が空でした（" + url + "）");
            r.requestCount++;
            r.byteCount += text.length();
            contents.append(text);
            return text;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("中断しました。", ex);
        }
    }

    private static String firstNonNull(String... values) {
        for (var v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    private static void report(Consumer<String> progress, DefinitionUpdatePlan plan, String message) {
        plan.logs.add(message);
        if (progress != null) progress.accept(message);
    }

    /** いまの定義と取得した定義を突き合わせる（取得に成功した取得元の分だけ）。 */
    private void buildChanges(DefinitionUpdatePlan plan) throws SQLException {
        var succeeded = new HashSet<String>();
        for (var r : plan.results) if (r.succeeded) succeeded.add(r.source.sourceKey);
        if (succeeded.isEmpty()) return;
        var currentKeywords = new HashMap<String, LanguageKeyword>();
        for (var k : definitions.getKeywords()) if (succeeded.contains(k.sourceKey)) currentKeywords.put(k.key(), k);
        var currentFeatures = new HashMap<String, LanguageFeature>();
        for (var f : definitions.getFeatures()) if (succeeded.contains(f.sourceKey)) currentFeatures.put(f.key(), f);

        var newKeywordKeys = new HashSet<String>();
        for (var k : plan.keywords) {
            if (!newKeywordKeys.add(k.key())) continue;
            var before = currentKeywords.get(k.key());
            if (before == null) {
                plan.changes.add(change(ChangeKind.ADDED, k.tech.label() + " " + k.category.label(), k.keyword, null, describe(k), k.sourceKey));
            } else if (!describe(before).equals(describe(k))) {
                plan.changes.add(change(ChangeKind.CHANGED, k.tech.label() + " " + k.category.label(), k.keyword, describe(before), describe(k), k.sourceKey));
            }
        }
        for (var k : currentKeywords.values()) {
            if (!newKeywordKeys.contains(k.key())) plan.changes.add(change(ChangeKind.REMOVED, k.tech.label() + " " + k.category.label(), k.keyword, describe(k), null, k.sourceKey));
        }
        var newFeatureKeys = new HashSet<String>();
        for (var f : plan.features) {
            if (!newFeatureKeys.add(f.key())) continue;
            var before = currentFeatures.get(f.key());
            var name = f.tech.label() + " " + (f.tech == DefinitionTech.MAVEN ? "" : f.version + " ") + f.featureName;
            if (before == null) {
                plan.changes.add(change(ChangeKind.ADDED, f.tech.label(), name, null, nz(f.description), f.sourceKey));
            } else if (!nz(before.description).equals(nz(f.description)) || !nz(before.docUrl).equals(nz(f.docUrl))) {
                plan.changes.add(change(ChangeKind.CHANGED, f.tech.label(), name, nz(before.description), nz(f.description), f.sourceKey));
            }
        }
        for (var f : currentFeatures.values()) {
            if (!newFeatureKeys.contains(f.key())) {
                plan.changes.add(change(ChangeKind.REMOVED, f.tech.label(), f.tech.label() + " " + f.version + " " + f.featureName, nz(f.description), null, f.sourceKey));
            }
        }
    }

    private static String describe(LanguageKeyword k) {
        return nz(k.detail) + " / " + nz(k.docUrl);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static Change change(ChangeKind kind, String type, String name, String before, String after, String sourceKey) {
        var c = new Change();
        c.kind = kind;
        c.itemType = type;
        c.name = name;
        c.before = before;
        c.after = after;
        c.sourceKey = sourceKey;
        return c;
    }

    /**
     * 公式に載っているのに、このアプリの解析器（JavaParser.REVIEWED_KEYWORDS）が知らないキーワード。
     * Java に新しいキーワードが増えたことに気づくための一覧。確認して対応したら REVIEWED_KEYWORDS に足す。
     */
    static void buildUnknownToParser(DefinitionUpdatePlan plan) {
        for (var k : plan.keywords) {
            if (k.tech != DefinitionTech.JAVA) continue;
            if (k.category != KeywordCategory.RESERVED && k.category != KeywordCategory.CONTEXTUAL) continue;
            if (!JavaParser.REVIEWED_KEYWORDS.contains(k.keyword)) plan.unknownToParser.add(k);
        }
        plan.unknownToParser.sort(Comparator.comparing(k -> k.keyword));
    }

    /** STEP 2: 差分を反映する。取得に失敗した取得元の分は触らない。戻り値は反映した差分の件数。 */
    public int apply(DefinitionUpdatePlan plan) throws SQLException {
        if (plan == null || !plan.anySucceeded()) return 0;
        var succeeded = plan.results.stream().filter(r -> r.succeeded).toList();
        var keys = succeeded.stream().map(r -> r.source.sourceKey).toList();
        definitions.replace(keys, plan.keywords, plan.features);
        var now = LocalDateTime.now();
        for (var r : succeeded) {
            var s = r.source;
            s.lastFetchedAt = now;
            s.lastStatus = r.statusText();
            s.lastContentHash = r.contentHash;
            s.lastResolvedUrl = r.resolvedUrl;
            definitions.updateSourceStatus(s);
            int added = 0;
            int changed = 0;
            int removed = 0;
            for (var c : plan.changes) {
                if (!c.sourceKey.equals(s.sourceKey)) continue;
                switch (c.kind) {
                    case ADDED -> added++;
                    case CHANGED -> changed++;
                    case REMOVED -> removed++;
                }
            }
            definitions.addUpdateLog(s.sourceKey, added, changed, removed, r.statusText() + "／" + (r.resolvedUrl == null ? "" : r.resolvedUrl));
        }
        for (var r : plan.results) {
            if (r.succeeded) continue;
            var s = r.source;
            s.lastFetchedAt = now;
            s.lastStatus = r.statusText();
            definitions.updateSourceStatus(s);
        }
        return plan.changes.size();
    }
}
