package sourcetutor.core.services;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.TestDb;
import sourcetutor.TestSupport;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TutorialOptions;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 登録 → 読み戻し → 生成 → 保存 → 読み戻し → 削除 を、テスト用の DB で通す。 */
class RepositoryAndServiceTest {
    private static AppServices app;
    @TempDir
    Path dir;

    @BeforeAll
    static void createDb() {
        app = TestDb.recreate();
    }

    private int register() throws Exception {
        TestSupport.writeProject(dir, TestSupport.sampleProject());
        var a = app.registration.scanAndAnalyze(dir, "Sample", app.registration.loadScanOptions(), null, null);
        return app.registration.register(a, "Sample", "テスト", null);
    }

    @Test
    void connectionWorks() {
        assertNull(app.db.testConnection());
        assertEquals(TestDb.NAME, app.db.databaseName());
    }

    @Test
    void masterDataIsSeeded() throws Exception {
        assertEquals("1024", app.master.getSettings().get("scan.max_file_kb"));
        assertTrue(app.master.getItemTemplates().size() >= 20);
        assertTrue(app.master.getGlossary().size() >= 50);
        assertEquals(7, app.definitions.getSources(true).size());
    }

    @Test
    void settingsCanBeUpdated() throws Exception {
        app.master.setSetting("test.key", "v1");
        assertEquals("v1", app.master.getSetting("test.key", "x"));
        app.master.setSetting("test.key", "v2");
        assertEquals("v2", app.master.getSetting("test.key", "x"));
        assertEquals("fallback", app.master.getSetting("no.such", "fallback"));
    }

    @Test
    void registerAndReadBack() throws Exception {
        int id = register();
        var p = app.projects.get(id);
        assertEquals("Sample", p.projectName);
        assertEquals("テスト", p.note);
        assertTrue(p.detectedKind.contains("Swing"));
        var files = app.projects.getFiles(id, false);
        assertEquals(p.fileCount, files.size());
        assertTrue(files.stream().allMatch(f -> f.content == null), "一覧では本文を読まない");
        var withContent = app.projects.getFiles(id, true);
        assertTrue(withContent.stream().filter(f -> f.fileName.endsWith(".java")).allMatch(f -> f.content != null));
        assertEquals(1, files.get(0).teachOrder);
    }

    @Test
    void elementsAreRebuiltAsTree() throws Exception {
        int id = register();
        var file = app.projects.getFiles(id, false).stream().filter(f -> f.fileName.equals("OrderService.java")).findFirst().orElseThrow();
        var roots = app.projects.getElements(file.sourceFileId);
        assertEquals(1, roots.size());
        assertEquals(ElementKind.CLASS, roots.get(0).kind);
        assertTrue(roots.get(0).children.stream().anyMatch(c -> c.name.equals("list") && c.kind == ElementKind.METHOD));
        assertEquals("注文の業務ロジック。", roots.get(0).docComment);
        assertTrue(app.projects.countElements(id) > 10);
    }

    @Test
    void dependenciesAndPackages() throws Exception {
        int id = register();
        var deps = app.projects.getDependencies(id);
        assertTrue(deps.stream().anyMatch(d -> d.fromPath().endsWith("MainForm.java") && d.toPath() != null && d.toPath().endsWith("FormBase.java")));
        var pkgs = app.projects.getPackages(id);
        assertEquals(4, pkgs.size());
        assertTrue(pkgs.stream().anyMatch(p -> p.artifactId().equals("mssql-jdbc") && p.rawVersion().equals("${mssql.version}.jre11")));
        assertTrue(app.projects.allMavenCoordinates().containsKey("com.microsoft.sqlserver:mssql-jdbc"));
        assertFalse(app.projects.getLogs(id).isEmpty());
    }

    @Test
    void findByRootPath() throws Exception {
        int id = register();
        assertEquals(id, app.projects.findByRootPath(dir.toAbsolutePath().normalize().toString()).projectId);
        assertNull(app.projects.findByRootPath("C:\\no\\such"));
    }

    @Test
    void rebuildFromDatabaseKeepsIds() throws Exception {
        int id = register();
        var a = app.registration.rebuildFromDatabase(id);
        assertTrue(a.files.stream().allMatch(f -> f.sourceFileId > 0));
        assertEquals(FileRole.SWING_WINDOW, a.file("src/main/java/com/example/app/forms/MainForm.java").role);
    }

    @Test
    void generateSaveLoadDelete() throws Exception {
        int id = register();
        var doc = app.tutorialService.generate(id, TutorialOptions.defaults(), null);
        assertTrue(doc.tutorialId > 0);
        var loaded = app.tutorials.load(doc.tutorialId);
        assertEquals(doc.stepCount(), loaded.stepCount());
        assertEquals(doc.chapterCount(), loaded.chapterCount());
        var original = doc.steps.stream().filter(s -> s.kind == StepKind.ADD_FILE).findFirst().orElseThrow();
        var back = loaded.steps.stream().filter(s -> s.stepNo == original.stepNo).findFirst().orElseThrow();
        assertEquals(original.operations, back.operations);
        assertEquals(original.checkPoints, back.checkPoints);
        assertEquals(original.pitfalls, back.pitfalls);
        assertEquals(original.codeBlock, back.codeBlock);
        assertEquals(original.sourceFileId, back.sourceFileId);
        assertFalse(loaded.terms.isEmpty());
        assertEquals(1, app.tutorials.list(id).size());
        assertTrue(app.projects.get(id).tutorialCount >= 1);
        assertTrue(app.tutorials.delete(doc.tutorialId));
        assertNull(app.tutorials.load(doc.tutorialId));
    }

    @Test
    void multiLineItemsSurviveRoundTrip() throws Exception {
        var items = java.util.List.of("1 行目\n2 行目", "単独");
        var joined = sourcetutor.core.repositories.TutorialRepository.class.getDeclaredMethod("joinLines", java.util.List.class);
        joined.setAccessible(true);
        var text = (String) joined.invoke(null, items);
        var split = sourcetutor.core.repositories.TutorialRepository.class.getDeclaredMethod("splitLines", String.class, java.util.List.class);
        split.setAccessible(true);
        var back = new java.util.ArrayList<String>();
        split.invoke(null, text, back);
        assertEquals(items, back);
    }

    @Test
    void deletingProjectCascades() throws Exception {
        int id = register();
        app.tutorialService.generate(id, TutorialOptions.defaults(), null);
        assertTrue(app.projects.delete(id));
        assertNull(app.projects.get(id));
        assertTrue(app.tutorials.list(id).isEmpty());
        assertTrue(app.projects.getFiles(id, false).isEmpty());
        assertFalse(app.projects.delete(id));
    }

    @Test
    void scanOptionsComeFromSettings() throws Exception {
        app.master.setSetting("scan.max_file_kb", "77");
        assertEquals(77, app.registration.loadScanOptions().maxFileKb);
        app.master.setSetting("scan.max_file_kb", "1024");
    }

    @Test
    void catalogIsEmptyBeforeDefinitionsAreFetched() throws Exception {
        assertNotNull(app.tutorialService.loadCatalog());
    }
}
