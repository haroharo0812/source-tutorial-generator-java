package sourcetutor.core.services;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sourcetutor.FakeDownloader;
import sourcetutor.TestDb;
import sourcetutor.core.data.Database;
import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.DefinitionUpdatePlan;
import sourcetutor.core.models.KeywordCategory;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ⑦ 定義の更新（取得 → 差分 → 反映）。通信は控えのページに差し替え、DB はテスト用を使う。 */
class LanguageDefinitionServiceTest {
    private static AppServices app;
    private FakeDownloader fake;
    private LanguageDefinitionService service;

    @BeforeAll
    static void createDb() {
        app = TestDb.recreate();
    }

    @BeforeEach
    void setUp() throws Exception {
        try (var con = app.db.open()) {
            Database.execute(con, "DELETE FROM dbo.m_language_keyword");
            Database.execute(con, "DELETE FROM dbo.m_language_feature");
            Database.execute(con, "DELETE FROM dbo.t_definition_update_log");
            Database.execute(con, "UPDATE dbo.m_definition_source SET last_fetched_at = NULL, last_status = NULL, last_content_hash = NULL");
        }
        fake = FakeDownloader.official();
        service = new LanguageDefinitionService(app.definitions, app.master, app.projects, (t, ua) -> fake);
    }

    private DefinitionUpdatePlan.FetchResult result(DefinitionUpdatePlan plan, String key) {
        return plan.results.stream().filter(r -> r.source.sourceKey.equals(key)).findFirst().orElseThrow();
    }

    @Test
    void fetchAllSourcesFromOfficialPages() throws Exception {
        var plan = service.fetch(null, null);
        assertEquals(7, plan.results.size());
        for (var r : plan.results) assertTrue(r.succeeded, r.source.sourceKey + ": " + r.error);
        assertEquals("27", plan.latestJls);
        assertEquals("27", plan.latestJdk);
        assertEquals(121, result(plan, "jls-lexical").keywords.size());
        assertEquals(19, result(plan, "openjdk-releases").features.size());
        assertTrue(result(plan, "openjdk-jeps").features.size() > 200);
        assertEquals(18, result(plan, "openjdk-jeps").requestCount);
        assertTrue(result(plan, "javase-api-types").keywords.size() > 4000);
        assertTrue(fake.requested.contains("https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html"), "版一覧で見つけた版で URL を作る");
    }

    @Test
    void fetchDoesNotWriteUntilApply() throws Exception {
        var plan = service.fetch(null, null);
        assertTrue(plan.hasChanges());
        assertEquals(0, app.definitions.counts()[0]);
        int n = service.apply(plan);
        assertEquals(plan.changes.size(), n);
        assertTrue(app.definitions.counts()[0] > 4000);
        assertNotNull(app.definitions.lastFetchedAt());
        assertEquals(7, app.definitions.getUpdateLogs(50).size());
    }

    @Test
    void secondFetchHasNoChangesAndIsUnchanged() throws Exception {
        service.apply(service.fetch(null, null));
        var again = service.fetch(null, null);
        assertFalse(again.hasChanges(), again.summary());
        assertTrue(again.results.stream().allMatch(r -> r.unchanged));
    }

    @Test
    void changedPageShowsChangedAndRemoved() throws Exception {
        service.apply(service.fetch(null, null));
        var releases = sourcetutor.TestSupport.official("openjdk-jdk-releases.html").replace("<li><a href=\"27/\">27</a> (GA 2026/09/15)</li>", "");
        fake.putText("https://openjdk.org/projects/jdk/", releases);
        var plan = service.fetch(null, null);
        // JDK 27 がリリース一覧から消えると、JDK 27 のリリースと JEP が「削除」として出る
        assertTrue(plan.changes.stream().anyMatch(c -> c.kind == DefinitionUpdatePlan.ChangeKind.REMOVED && c.name.contains("JDK 27")), plan.summary());
        assertTrue(plan.count(DefinitionUpdatePlan.ChangeKind.REMOVED) >= 2, plan.summary());
    }

    @Test
    void zeroItemsIsFailureAndKeepsOldData() throws Exception {
        service.apply(service.fetch(null, null));
        int before = app.definitions.getKeywords().stream().filter(k -> k.tech == DefinitionTech.JAVA).toList().size();
        fake.putText("https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html", "<html><body>構成が変わったページ</body></html>");
        var plan = service.fetch(null, null);
        var jls = result(plan, "jls-lexical");
        assertFalse(jls.succeeded);
        assertTrue(jls.error.contains("0 件"));
        service.apply(plan);
        int after = app.definitions.getKeywords().stream().filter(k -> k.tech == DefinitionTech.JAVA).toList().size();
        assertEquals(before, after, "失敗した取得元の定義は消さない");
        var source = app.definitions.getSources(false).stream().filter(s -> s.sourceKey.equals("jls-lexical")).findFirst().orElseThrow();
        assertTrue(source.lastStatus.startsWith("失敗"));
    }

    @Test
    void networkFailureKeepsOldData() throws Exception {
        service.apply(service.fetch(null, null));
        int jeps = (int) app.definitions.getFeatures().stream().filter(f -> f.tech == DefinitionTech.JEP).count();
        fake.remove("https://openjdk.org/projects/jdk/16/");
        var plan = service.fetch(null, null);
        assertFalse(result(plan, "openjdk-jeps").succeeded);
        assertTrue(result(plan, "openjdk-jeps").error.contains("JDK 16"));
        service.apply(plan);
        assertEquals(jeps, app.definitions.getFeatures().stream().filter(f -> f.tech == DefinitionTech.JEP).count());
    }

    @Test
    void apiFallsBackToPreviousVersion() throws Exception {
        fake.remove("https://docs.oracle.com/en/java/javase/27/docs/api/element-list");
        fake.remove("https://docs.oracle.com/en/java/javase/27/docs/api/type-search-index.js");
        fake.put("https://docs.oracle.com/en/java/javase/26/docs/api/element-list", "javase-25-element-list.txt");
        fake.put("https://docs.oracle.com/en/java/javase/26/docs/api/type-search-index.js", "javase-25-type-search-index.js");
        var plan = service.fetch(null, null);
        assertTrue(result(plan, "javase-api-packages").succeeded);
        assertTrue(result(plan, "javase-api-types").succeeded);
        assertTrue(result(plan, "javase-api-types").resolvedUrl.contains("/26/"));
    }

    @Test
    void typesFailWhenPackagesFail() throws Exception {
        fake.remove("https://docs.oracle.com/en/java/javase/27/docs/api/element-list");
        var plan = service.fetch(null, null);
        assertFalse(result(plan, "javase-api-packages").succeeded);
        assertFalse(result(plan, "javase-api-types").succeeded);
        assertTrue(result(plan, "javase-api-types").error.contains("element-list"));
    }

    @Test
    void unknownKeywordIsReportedForParserFollowUp() throws Exception {
        fake.rewrite = page -> page.contains("jls-ContextualKeyword")
                ? page.replace("<code class=\"literal\">exports      opens", "<code class=\"literal\">exports  newkeyword  opens") : page;
        var plan = service.fetch(null, null);
        assertEquals(1, plan.unknownToParser.size());
        assertEquals("newkeyword", plan.unknownToParser.get(0).keyword);
        assertEquals(KeywordCategory.CONTEXTUAL, plan.unknownToParser.get(0).category);
    }

    @Test
    void mavenMissingCoordinatesAreToleratedAndCarriedOver() throws Exception {
        var plan = service.fetch(null, null);
        var maven = result(plan, "maven-central");
        assertTrue(maven.succeeded);
        assertEquals(2, maven.features.size(), "控えのある 2 座標だけ取れる");
        assertTrue(plan.logs.stream().anyMatch(l -> l.contains("Maven Central で見つからなかった座標")));
        service.apply(plan);
        fake.remove("https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/maven-metadata.xml");
        var again = service.fetch(null, null);
        assertTrue(result(again, "maven-central").features.stream().anyMatch(f -> f.featureName.equals("org.junit.jupiter:junit-jupiter")),
                "取れなかった座標は前回の値を引き継ぐ");
    }

    @Test
    void applyWithoutSuccessDoesNothing() throws Exception {
        assertEquals(0, service.apply(new DefinitionUpdatePlan()));
        assertEquals(0, service.apply(null));
    }

    @Test
    void cancelStopsFetch() {
        assertThrows(java.util.concurrent.CancellationException.class, () -> service.fetch(null, new AtomicBoolean(true)));
    }

    @Test
    void progressIsReported() throws Exception {
        var messages = new java.util.ArrayList<String>();
        service.fetch(messages::add, null);
        assertTrue(messages.stream().anyMatch(m -> m.startsWith("取得中: JDK 16 の JEP 一覧")));
        assertTrue(messages.getLast().startsWith("差分あり"));
    }
}
