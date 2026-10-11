package sourcetutor.core.services;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.FakeDownloader;
import sourcetutor.TestDb;
import sourcetutor.TestSupport;
import sourcetutor.core.models.BulkModels.CandidateKind;
import sourcetutor.core.models.BulkModels.Progress;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.models.TutorialOptions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 全消去と一括登録（テスト用の DB）。 */
class MaintenanceAndBulkTest {
    private static AppServices app;
    @TempDir
    Path dir;

    @BeforeAll
    static void createDb() {
        app = TestDb.recreate();
    }

    private void makeTree() {
        TestSupport.writeProject(dir.resolve("projA"), TestSupport.sampleProject());
        TestSupport.writeProject(dir.resolve("projB"), Map.of("pom.xml", "<project><artifactId>b</artifactId></project>",
                "src/main/java/b/B.java", "package b; public class B { }"));
        TestSupport.writeProject(dir.resolve("client/sub1"), Map.of("pom.xml", "<project><artifactId>s1</artifactId></project>"));
        TestSupport.writeProject(dir.resolve("client/sub2"), Map.of("pom.xml", "<project><artifactId>s2</artifactId></project>"));
        TestSupport.writeProject(dir.resolve("loose"), Map.of("src/X.java", "class X { }"));
        TestSupport.writeProject(dir.resolve("docs"), Map.of("readme.md", "# docs"));
    }

    @Test
    void candidatesAtDepthOne() throws Exception {
        makeTree();
        var list = app.bulk.findCandidates(dir, 1, ScanOptions.defaults());
        var names = list.stream().map(c -> c.projectName).toList();
        assertTrue(names.containsAll(java.util.List.of("projA", "projB", "loose")), names.toString());
        assertFalse(names.contains("docs"));
        assertEquals(CandidateKind.SOURCE_ONLY, list.stream().filter(c -> c.projectName.equals("loose")).findFirst().orElseThrow().kind);
        // 深さ 1 では client の中は掘らない（client には .java が無いので候補にもならない）
        assertFalse(names.contains("client"));
    }

    @Test
    void childrenFirstAtDepthTwo() throws Exception {
        makeTree();
        var names = app.bulk.findCandidates(dir, 2, ScanOptions.defaults()).stream().map(c -> c.projectName).toList();
        assertTrue(names.contains("client\\sub1"));
        assertTrue(names.contains("client\\sub2"));
        assertFalse(names.contains("client"), "子が候補なら親は候補にしない");
    }

    @Test
    void parentItselfWithPom() throws Exception {
        makeTree();
        var list = app.bulk.findCandidates(dir.resolve("projA"), 3, ScanOptions.defaults());
        assertEquals(1, list.size());
        assertEquals(CandidateKind.MAVEN, list.get(0).kind);
    }

    @Test
    void registerAllContinuesAfterFailureAndMarksRegistered() throws Exception {
        makeTree();
        var list = app.bulk.findCandidates(dir, 1, ScanOptions.defaults());
        var bogus = new sourcetutor.core.models.BulkModels.Candidate();
        bogus.projectName = "消えたフォルダー";
        bogus.path = dir.resolve("nope").toString();
        list.add(0, bogus);
        var progress = new ArrayList<Progress>();
        var results = app.bulk.registerAll(list, ScanOptions.defaults(), progress::add, null);
        assertFalse(results.get(0).succeeded);
        assertTrue(results.stream().filter(r -> r.succeeded).count() >= 3);
        assertTrue(progress.stream().anyMatch(p -> p.status().equals("完了")));
        var again = app.bulk.findCandidates(dir, 1, ScanOptions.defaults());
        assertTrue(again.stream().filter(c -> c.projectName.equals("projA")).findFirst().orElseThrow().alreadyRegistered);
        assertFalse(again.stream().filter(c -> c.projectName.equals("projA")).findFirst().orElseThrow().selected);
    }

    @Test
    void cancelledRegistrationSkipsTheRest() throws Exception {
        makeTree();
        var list = app.bulk.findCandidates(dir, 1, ScanOptions.defaults());
        var results = app.bulk.registerAll(list, ScanOptions.defaults(), null, new AtomicBoolean(true));
        assertTrue(results.stream().allMatch(r -> r.skipped));
    }

    @Test
    void containsJavaSkipsExcludedFolders() throws Exception {
        TestSupport.writeProject(dir.resolve("only-target"), Map.of("target/X.java", "class X {}"));
        assertFalse(BulkRegistrationService.containsJava(dir.resolve("only-target"), ScanOptions.defaults()));
        Files.createDirectories(dir.resolve("only-target/src"));
        Files.writeString(dir.resolve("only-target/src/Y.java"), "class Y {}");
        assertTrue(BulkRegistrationService.containsJava(dir.resolve("only-target"), ScanOptions.defaults()));
    }

    @Test
    void resetKeepsMasterAndOptionallyDefinitions() throws Exception {
        TestSupport.writeProject(dir.resolve("p"), TestSupport.sampleProject());
        var a = app.registration.scanAndAnalyze(dir.resolve("p"), "P", ScanOptions.defaults(), null, null);
        int id = app.registration.register(a, "P", null, null);
        app.tutorialService.generate(id, TutorialOptions.defaults(), null);
        var defs = new LanguageDefinitionService(app.definitions, app.master, app.projects, (t, ua) -> FakeDownloader.official());
        defs.apply(defs.fetch(null, null));
        int keywords = app.definitions.counts()[0];
        assertTrue(keywords > 0);

        app.maintenance.resetAll(false);
        var counts = app.maintenance.counts();
        assertEquals(0, counts.get("t_project"));
        assertEquals(0, counts.get("t_tutorial_step"));
        assertEquals(0, counts.get("t_code_element"));
        assertEquals(keywords, counts.get("m_language_keyword"), "定義は残す");
        assertTrue(counts.get("m_glossary") > 0, "マスタは残る");

        // 採番が 1 に戻る
        var b = app.registration.scanAndAnalyze(dir.resolve("p"), "P2", ScanOptions.defaults(), null, null);
        assertEquals(1, app.registration.register(b, "P2", null, null));

        app.maintenance.resetAll(true);
        counts = app.maintenance.counts();
        assertEquals(0, counts.get("m_language_keyword"));
        assertEquals(0, counts.get("t_definition_update_log"));
        assertTrue(app.definitions.getSources(false).stream().allMatch(s -> s.lastFetchedAt == null));
        assertEquals(7, counts.get("m_definition_source"));
    }

    @Test
    void resetOnEmptyDatabaseDoesNotFail() throws Exception {
        app.maintenance.resetAll(true);
        assertEquals(0, app.maintenance.resetAll(false));
    }

    @Test
    void describeTables() {
        assertEquals("登録したプロジェクト", MaintenanceService.describe("t_project"));
        assertEquals("x", MaintenanceService.describe("x"));
    }
}
