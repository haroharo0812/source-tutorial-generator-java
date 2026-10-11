package sourcetutor;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.core.analysis.DependencyAnalyzer;
import sourcetutor.core.analysis.ProjectAnalyzer;
import sourcetutor.core.analysis.SourceScanner;
import sourcetutor.core.definitions.DefinitionCatalogTest;
import sourcetutor.core.export.ExportFormat;
import sourcetutor.core.generation.ItemTemplateResolver;
import sourcetutor.core.generation.TutorialBuilder;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialOptions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 素材（expense-accounting-java: Java 25 + Swing の基幹システム、約 13.5 万行）を実際に読み込んで確かめる。
 * 素材のフォルダーには書き込まない（読むだけ）。
 */
class MaterialTest {
    private static AnalysisResult analysis;
    private static TutorialDocument doc;

    @BeforeAll
    static void analyzeMaterial() {
        assertTrue(Files.isDirectory(TestSupport.MATERIAL), "素材が見つかりません: " + TestSupport.MATERIAL);
        var scan = new SourceScanner(ScanOptions.defaults()).scan(TestSupport.MATERIAL, null, null);
        analysis = ProjectAnalyzer.analyze(scan, "ExpenseAccountingJava");
        doc = new TutorialBuilder(new ItemTemplateResolver(), null, DefinitionCatalogTest.fromFixtures()).build(analysis, TutorialOptions.defaults());
    }

    @Test
    void scaleAndKind() {
        assertTrue(analysis.javaFileCount() > 600, "Java ファイル: " + analysis.javaFileCount());
        assertTrue(analysis.totalLines() > 130_000, "行数: " + analysis.totalLines());
        assertEquals("Java 25 / Swing / Maven / SQL Server（JDBC） / JUnit / jpackage", analysis.detectedKind);
        assertEquals(13, analysis.sqlScripts.size());
    }

    @Test
    void layersFollowThePackageStructure() {
        assertEquals(CodeLayer.UI_FOUNDATION, analysis.file("src/main/java/kikan/app/win/FormBase.java").layer);
        assertEquals(CodeLayer.UI_SUPPORT, analysis.file("src/main/java/kikan/app/controls/ChartPanel.java").layer);
        assertEquals(CodeLayer.UI_FORM, analysis.file("src/main/java/kikan/app/forms/AcceptanceIssueForm.java").layer);
        assertEquals(CodeLayer.DATA_ACCESS, analysis.file("src/main/java/kikan/core/data/Database.java").layer);
        assertEquals(CodeLayer.NAVIGATION, analysis.file("src/main/java/kikan/core/navigation/MenuLayout.java").layer);
        assertEquals(CodeLayer.UTILITY, analysis.file("src/main/java/kikan/core/Fmt.java").layer);
        assertEquals(CodeLayer.ENTRY_POINT, analysis.file("src/main/java/kikan/app/Program.java").layer);
        assertEquals(CodeLayer.UI_SUPPORT, analysis.file("src/main/java/kikan/app/Ui.java").layer);
        assertTrue(analysis.files.stream().filter(f -> f.relativePath.startsWith("src/main/java/kikan/core/models/")).allMatch(f -> f.layer == CodeLayer.MODEL));
        assertTrue(analysis.files.stream().filter(f -> f.relativePath.startsWith("src/main/java/kikan/core/services/")).allMatch(f -> f.layer == CodeLayer.SERVICE));
    }

    @Test
    void formsInheritWindowRoleFromFormBase() {
        assertEquals(FileRole.SWING_WINDOW, analysis.file("src/main/java/kikan/app/win/FormBase.java").role);
        assertEquals(FileRole.SWING_WINDOW, analysis.file("src/main/java/kikan/app/forms/AcceptanceIssueForm.java").role);
        long windows = analysis.files.stream().filter(f -> f.role == FileRole.SWING_WINDOW).count();
        assertTrue(windows >= 69, "画面の数: " + windows);
    }

    @Test
    void everyFileHasATeachOrderAndUiComesAfterServices() {
        assertTrue(analysis.files.stream().allMatch(f -> f.teachOrder > 0));
        int service = analysis.file("src/main/java/kikan/core/services/PaymentService.java").teachOrder;
        int form = analysis.file("src/main/java/kikan/app/forms/AcceptanceIssueForm.java").teachOrder;
        assertTrue(service < form);
    }

    @Test
    void forwardReferencesAreFew() {
        long unmet = analysis.files.stream().filter(f -> !DependencyAnalyzer.findUnmet(analysis, f).isEmpty()).count();
        assertTrue(unmet < 60, "後で作る型を参照しているファイル: " + unmet);
    }

    @Test
    void nativeDllIsGeneratedByMaven() {
        var dll = analysis.files.stream().filter(f -> f.relativePath.startsWith("native/")).findFirst().orElseThrow();
        assertTrue(dll.generated);
        assertTrue(dll.generatedReason.contains("maven-dependency-plugin"));
    }

    @Test
    void jpackageScriptIsRecognized() {
        var jp = analysis.jpackageScript();
        assertNotNull(jp);
        assertEquals("WorkflowKikanJava", jp.appName);
        assertTrue(jp.addModules.contains("jdk.localedata"));
    }

    @Test
    void tutorialChaptersMatchTheMaterial() {
        var titles = doc.chapters().stream().map(TutorialDocument.ChapterInfo::title).toList();
        assertTrue(titles.containsAll(java.util.List.of("画面の土台（Swing の部品を包む共通部品）", "画面（ウィンドウ・ダイアログ）",
                "メニュー構成（ナビゲーション）", "データベース接続（JDBC）", "業務ロジック（サービス）", "EXE にする（jpackage）")));
        assertTrue(doc.stepCount() > 650, "手順: " + doc.stepCount());
        assertEquals(13, doc.steps.stream().filter(s -> s.kind == StepKind.DATABASE).count());
    }

    @Test
    void officialSupplementsAreInTheTutorial() {
        var all = new StringBuilder();
        for (var s : doc.steps) if (s.explanation != null) all.append(s.explanation);
        var text = all.toString();
        assertTrue(text.contains("JEP 395「Records」で正式化"));
        assertTrue(text.contains("JEP 378「Text Blocks」"));
        assertTrue(text.contains("JEP 286「Local-Variable Type Inference」"));
        assertTrue(text.contains("https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/swing/JDialog.html"));
    }

    @Test
    void addModulesCoverUsedModules() {
        var api = doc.steps.stream().filter(s -> s.title.startsWith("このソースで使っている Java SE の API")).findFirst().orElseThrow();
        assertTrue(api.body.contains("すべて build.ps1 の --add-modules に入っています"), api.body.substring(Math.max(0, api.body.length() - 300)));
    }

    @Test
    void exportedHtmlSizeAndNoSecrets(@TempDir Path out) throws Exception {
        long start = System.currentTimeMillis();
        var html = ExportFormat.HTML.write(doc, out, "material");
        long elapsed = System.currentTimeMillis() - start;
        long size = Files.size(html);
        assertTrue(size < 40L * 1024 * 1024, "HTML が大きすぎる: " + size);
        assertTrue(elapsed < 30_000, "書き出しが遅すぎる: " + elapsed);
        // HTML は " を &quot; にしているので、秘密情報は素のままの Markdown で探す
        var text = sourcetutor.core.export.MarkdownExporter.export(doc);
        // 接続文字列の Password=…; / JSON の "password": "…" / 文字列に直書きした値（"password" = "…"）を探す。
        // 変数名に Password を含むだけのもの（newPassword = password();）や設定キーの名前は秘密ではないので除く
        var secret = Pattern.compile("(?i)(?:\\b(?:password|pwd)\\s*=\\s*(?!\\{)[^;\"\\s<>{}()]{4,};"
                + "|\"(?:password|pwd|client_secret|secret)\"\\s*:\\s*\"[^\"]{4,}\""
                + "|(?:password|secret)\\w*\\s*=\\s*\"(?![A-Z_]+\")[^\"\\s]{6,}\")");
        var m = secret.matcher(text);
        var hits = new java.util.ArrayList<String>();
        // テストコードの中のダミー値（BiTests の Password=secret; など）は本物の資格情報ではないので除く
        var dummy = Pattern.compile("(?i)=\\s*\"?(secret|password|dummy|test|x{4,}|\\*{4,})\"?;?$");
        while (m.find()) if (!dummy.matcher(m.group()).find()) hits.add(m.group());
        assertTrue(hits.isEmpty(), "秘密情報らしき文字列: " + hits);
    }

    @Test
    void materialFolderIsNotWritten() throws Exception {
        try (var s = Files.walk(TestSupport.MATERIAL, 1)) {
            assertFalse(s.anyMatch(p -> p.getFileName().toString().startsWith("サンプル_")));
        }
    }
}
