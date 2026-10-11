package sourcetutor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.core.analysis.ProjectAnalyzer;
import sourcetutor.core.analysis.SourceScanner;
import sourcetutor.core.export.ExportFormat;
import sourcetutor.core.generation.TutorialBuilder;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.services.LanguageDefinitionService;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** このアプリ自身を読み込む（samples と target は除く）。素材は DB に登録して ① → ④ → ⑥ を通す。 */
class SelfScanAndDbFlowTest {

    @Test
    void selfScanFindsOwnLayers() {
        var o = ScanOptions.defaults();
        o.setExcludes(String.join(";", o.excludeDirectories) + ";samples;screenshots");
        var scan = new SourceScanner(o).scan(Path.of("."), null, null);
        var a = ProjectAnalyzer.analyze(scan, "SourceTutorialGeneratorJava");
        assertTrue(a.files.stream().noneMatch(f -> f.relativePath.startsWith("samples/") || f.relativePath.startsWith("target/")));
        assertEquals(CodeLayer.MODEL, a.file("src/main/java/sourcetutor/core/models/CodeElement.java").layer);
        assertEquals(CodeLayer.DATA_ACCESS, a.file("src/main/java/sourcetutor/core/data/Database.java").layer);
        assertEquals(CodeLayer.REPOSITORY, a.file("src/main/java/sourcetutor/core/repositories/ProjectRepository.java").layer);
        assertEquals(CodeLayer.SERVICE, a.file("src/main/java/sourcetutor/core/analysis/JavaParser.java").layer);
        assertEquals(CodeLayer.UI_FORM, a.file("src/main/java/sourcetutor/app/views/RegisterView.java").layer);
        assertEquals(CodeLayer.ENTRY_POINT, a.file("src/main/java/sourcetutor/app/Program.java").layer);
        assertTrue(a.detectedKind.startsWith("Java 25 / Swing / Maven / SQL Server"));
        var doc = new TutorialBuilder().build(a, TutorialOptions.defaults());
        assertTrue(doc.stepCount() > 100);
    }

    @Test
    void materialThroughDatabase(@TempDir Path out) throws Exception {
        var app = TestDb.recreate();
        var defs = new LanguageDefinitionService(app.definitions, app.master, app.projects, (t, ua) -> FakeDownloader.official());
        defs.apply(defs.fetch(null, null));
        var analysis = app.registration.scanAndAnalyze(TestSupport.MATERIAL, "ExpenseAccountingJava", app.registration.loadScanOptions(), null, null);
        int id = app.registration.register(analysis, "ExpenseAccountingJava", null, null);
        assertTrue(app.projects.countElements(id) > 10_000);
        var doc = app.tutorialService.generate(id, TutorialOptions.defaults(), null);
        var loaded = app.tutorials.load(doc.tutorialId);
        assertEquals(doc.stepCount(), loaded.stepCount());
        for (var f : ExportFormat.values()) {
            var p = f.write(loaded, out, "material");
            assertTrue(Files.size(p) > 1_000_000, f + " が小さすぎる");
        }
        var md = Files.readString(out.resolve("material.md"));
        assertTrue(md.contains("JEP 395「Records」で正式化"));
        assertTrue(md.contains("公式の最新（Maven Central）"));
    }
}
