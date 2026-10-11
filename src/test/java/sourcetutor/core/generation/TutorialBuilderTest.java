package sourcetutor.core.generation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.TestSupport;
import sourcetutor.core.definitions.DefinitionCatalog;
import sourcetutor.core.definitions.DefinitionCatalogTest;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TeachingDepth;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.models.TutorialStep;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialBuilderTest {
    @TempDir
    Path dir;

    private AnalysisResult analysis() {
        return TestSupport.analyze(dir, TestSupport.sampleProject());
    }

    private static TutorialDocument build(AnalysisResult a, DefinitionCatalog catalog, TutorialOptions options) {
        var glossary = List.of(new GlossaryEntry("Maven", null, "Maven", "ビルド道具", "<project"),
                new GlossaryEntry("Swing", null, "画面", "画面部品", "javax.swing"),
                new GlossaryEntry("出ない用語", null, "x", "y", "NoSuchToken12345"));
        return new TutorialBuilder(new ItemTemplateResolver(), glossary, catalog).build(a, options);
    }

    private static TutorialStep step(TutorialDocument doc, String titlePart) {
        return doc.steps.stream().filter(s -> s.title.contains(titlePart)).findFirst()
                .orElseThrow(() -> new AssertionError("手順が無い: " + titlePart));
    }

    @Test
    void stepNumbersAreSequentialAndChaptersAscend() {
        var doc = build(analysis(), null, null);
        for (int i = 0; i < doc.steps.size(); i++) {
            assertEquals(i + 1, doc.steps.get(i).stepNo);
            assertEquals("手順 " + (i + 1), doc.steps.get(i).stepLabel);
            if (i > 0) assertTrue(doc.steps.get(i).chapterNo >= doc.steps.get(i - 1).chapterNo);
        }
    }

    @Test
    void chapterTitles() {
        var doc = build(analysis(), null, null);
        var titles = doc.chapters().stream().map(TutorialDocument.ChapterInfo::title).toList();
        assertEquals("この手順書で作るもの", titles.get(0));
        assertTrue(titles.containsAll(List.of("開発環境を準備する", "Maven のプロジェクトを作る", "パッケージ（フォルダー）を作る",
                "データベースを作る", "データの型（モデル）", "画面（ウィンドウ・ダイアログ）", "起動クラス（main）",
                "自動生成されるもの（手で作らない）", "ビルドする", "実行する", "テストする", "EXE にする（jpackage）", "用語集")));
    }

    @Test
    void everyHandWrittenFileHasExactlyOneStep() {
        var a = analysis();
        var doc = build(a, null, null);
        for (var f : a.files) {
            if (f.generated || f.fileName.equals("pom.xml") || f.fileName.equals("README.md")) continue;
            long n = doc.steps.stream().filter(s -> f.relativePath.equals(s.targetPath) && (s.kind == StepKind.ADD_FILE
                    || s.kind == StepKind.DATABASE || s.kind == StepKind.PACKAGE_EXE || s.kind == StepKind.COPY_FILE)).count();
            assertEquals(1, n, f.relativePath);
        }
    }

    @Test
    void fileStepHasOperationsCodeExplanationChecksAndPitfalls() {
        var doc = build(analysis(), null, null);
        var s = step(doc, "MainForm.java を作る");
        assertTrue(s.operations.get(0).contains("[New Java File] > [Class]"));
        assertTrue(s.operations.get(0).contains("src/main/java/com/example/app/forms"));
        assertTrue(s.operations.stream().anyMatch(o -> o.contains("「MainForm」")));
        assertTrue(s.codeBlock.contains("public class MainForm extends FormBase"));
        assertEquals("java", s.codeLanguage);
        assertTrue(s.explanation.contains("■ このファイルの役割"));
        assertTrue(s.explanation.contains("■ import"));
        assertFalse(s.checkPoints.isEmpty());
        assertFalse(s.pitfalls.isEmpty());
        assertEquals(TutorialStep.VSCODE_OPERATIONS, s.operationsTitle);
    }

    @Test
    void recordUsesRecordTemplate() {
        var doc = build(analysis(), null, null);
        assertTrue(step(doc, "Order.java を作る").operations.get(0).contains("[Record]"));
        assertTrue(step(doc, "Status.java を作る").operations.get(0).contains("[Enum]"));
    }

    @Test
    void pomStepAndDependencySteps() {
        var doc = build(analysis(), null, null);
        var pom = step(doc, "pom.xml を元のソースと同じにする");
        assertTrue(pom.codeBlock.contains("<artifactId>sample-app</artifactId>"));
        var dep = step(doc, "依存を確かめる: com.microsoft.sqlserver:mssql-jdbc");
        assertEquals(StepKind.ADD_DEPENDENCY, dep.kind);
        assertTrue(dep.codeBlock.contains("${mssql.version}.jre11"));
        assertTrue(dep.body.contains("執筆時点（このソース）: 13.6.0.jre11"));
        assertTrue(dep.body.contains("⑦ 定義の更新 で Maven Central から取り込むと"));
    }

    @Test
    void createProjectHasArchetypeCommand() {
        var doc = build(analysis(), null, null);
        var s = step(doc, "プロジェクトのひな形を作る");
        assertTrue(s.codeBlock.contains("-DgroupId=com.example"));
        assertTrue(s.codeBlock.contains("-DartifactId=sample-app"));
        assertTrue(s.codeBlock.contains("maven-archetype-quickstart"));
        assertTrue(s.operations.get(0).contains("Java: Create Java Project"));
    }

    @Test
    void environmentUsesPomRelease() {
        var doc = build(analysis(), null, null);
        var jdk = step(doc, "JDK（Java の開発キット）を入れる");
        assertTrue(jdk.goal.contains("JDK 21 以上"));
        assertTrue(jdk.operations.stream().anyMatch(o -> o.contains("Microsoft.OpenJDK.21")));
        assertNotNull(step(doc, "SQL Server Express と SSMS を入れる"));
    }

    @Test
    void foldersStepListsPackages() {
        var doc = build(analysis(), null, null);
        var s = step(doc, "src/main/java のパッケージを作る");
        assertTrue(s.body.contains("com.example.core.models"));
        assertTrue(s.codeBlock.startsWith("New-Item -ItemType Directory"));
    }

    @Test
    void databaseChapterHasSqlcmd() {
        var doc = build(analysis(), null, null);
        var s = doc.steps.stream().filter(x -> x.kind == StepKind.DATABASE).findFirst().orElseThrow();
        assertTrue(s.operations.stream().anyMatch(o -> o.contains("sqlcmd -S .\\SQLEXPRESS -E -f 65001 -i db\\01_schema.sql")));
    }

    @Test
    void generatedChapterIsMarked() {
        var doc = build(analysis(), null, null);
        var s = step(doc, "Maven・VS Code・jpackage が作るファイル");
        assertTrue(s.generated);
        assertTrue(s.body.contains("target/sample.jar"));
        assertTrue(s.body.contains("target/dist/SampleApp"));
    }

    @Test
    void runChapterUsesMainClassAndClasspath() {
        var doc = build(analysis(), null, null);
        var s = step(doc, "コマンドで実行する");
        assertTrue(s.codeBlock.contains("com.example.app.Program"));
        assertTrue(s.codeBlock.contains("target\\sample.jar"));
    }

    @Test
    void packagingChapterFromBuildScript() {
        var doc = build(analysis(), null, null);
        var s = doc.steps.stream().filter(x -> x.kind == StepKind.PACKAGE_EXE && "build.ps1".equals(x.targetPath)).findFirst().orElseThrow();
        assertTrue(s.explanation.contains("--type app-image"));
        assertTrue(s.pitfalls.stream().anyMatch(p -> p.contains("--add-modules")));
        assertTrue(s.pitfalls.stream().anyMatch(p -> p.contains("Remove-Item -Force")));
    }

    @Test
    void optionsTurnChaptersOff() {
        var o = TutorialOptions.defaults();
        o.includeEnvironment = false;
        o.includeTests = false;
        o.includeGlossary = false;
        o.includePackaging = false;
        o.includeDatabase = false;
        o.includeGenerated = false;
        var doc = build(analysis(), null, o);
        var titles = doc.chapters().stream().map(TutorialDocument.ChapterInfo::title).toList();
        assertFalse(titles.contains("開発環境を準備する"));
        assertFalse(titles.contains("テストする"));
        assertFalse(titles.contains("用語集"));
        assertFalse(titles.contains("EXE にする（jpackage）"));
        assertFalse(titles.contains("自動生成されるもの（手で作らない）"));
        assertFalse(doc.steps.stream().anyMatch(s -> s.targetPath != null && s.targetPath.contains("src/test/")));
        // DB の章を外すと、.sql はソースの章で作る
        assertTrue(doc.steps.stream().anyMatch(s -> "db/01_schema.sql".equals(s.targetPath) && s.kind == StepKind.ADD_FILE));
        // jpackage の章を外すと、ビルドスクリプトはスクリプトの章で作る
        assertTrue(doc.steps.stream().anyMatch(s -> "build.ps1".equals(s.targetPath)));
    }

    @Test
    void documentsAreOptIn() {
        var doc = build(analysis(), null, null);
        assertFalse(doc.steps.stream().anyMatch(s -> "README.md".equals(s.targetPath)));
        var o = TutorialOptions.defaults();
        o.includeDocuments = true;
        assertTrue(build(analysis(), null, o).steps.stream().anyMatch(s -> "README.md".equals(s.targetPath)));
    }

    @Test
    void outlineDepthOmitsMemberLists() {
        var o = TutorialOptions.defaults();
        o.depth = TeachingDepth.OUTLINE;
        var s = step(build(analysis(), null, o), "OrderService.java を作る");
        assertFalse(s.explanation.contains("■ 行ごとの読み進め方"));
        assertFalse(s.explanation.contains("　　- メソッド list"));
    }

    @Test
    void customTitle() {
        var o = TutorialOptions.defaults();
        o.title = "  私の手順書 ";
        assertEquals("私の手順書", build(analysis(), null, o).title);
        assertEquals("Sample をゼロから作る手順書（VS Code + Maven + JDK）", build(analysis(), null, null).title);
    }

    @Test
    void flowStepListsAllChapters() {
        var doc = build(analysis(), null, null);
        var flow = step(doc, "作業の流れ");
        for (var c : doc.chapters()) assertTrue(flow.body.contains(c.title()), c.title());
    }

    @Test
    void glossaryOnlyDetectedTerms() {
        var doc = build(analysis(), null, null);
        var names = doc.terms.stream().map(GlossaryEntry::term).toList();
        assertTrue(names.contains("Maven"));
        assertTrue(names.contains("Swing"));
        assertFalse(names.contains("出ない用語"));
    }

    @Test
    void withoutCatalogTheOverviewSaysSo() {
        var doc = build(analysis(), null, null);
        assertTrue(step(doc, "公式の最新情報について").body.contains("取り込む前に作りました"));
        assertFalse(doc.steps.stream().anyMatch(s -> s.explanation != null && s.explanation.contains("→ 公式:")));
    }

    @Test
    void catalogAddsJepNotesToFileSteps() {
        var doc = build(analysis(), DefinitionCatalogTest.fromFixtures(), null);
        var order = step(doc, "Order.java を作る");
        assertTrue(order.explanation.contains("→ 公式: JDK 16 の JEP 395「Records」で正式化"), order.explanation);
        assertTrue(order.explanation.contains("https://openjdk.org/jeps/395"));
        var service = step(doc, "OrderService.java を作る");
        assertTrue(service.explanation.contains("JEP 378「Text Blocks」"));
        assertTrue(service.explanation.contains("JEP 441"), "switch のパターン");
    }

    @Test
    void catalogAddsApiLinks() {
        var doc = build(analysis(), DefinitionCatalogTest.fromFixtures(), null);
        var db = step(doc, "Database.java を作る");
        assertTrue(db.explanation.contains("■ 使っている Java SE の API（公式の説明ページ）"));
        assertTrue(db.explanation.contains("https://docs.oracle.com/en/java/javase/25/docs/api/java.sql/java/sql/Connection.html"));
        assertTrue(db.explanation.contains("java.sql モジュール"));
    }

    @Test
    void catalogAddsMavenLatestAndGlossaryChapters() {
        var doc = build(analysis(), DefinitionCatalogTest.fromFixtures(), null);
        var junit = step(doc, "依存を確かめる: org.junit.jupiter:junit-jupiter");
        assertTrue(junit.body.contains("公式の最新（Maven Central）: 最新の安定版 6.1.3"));
        assertTrue(junit.body.contains("執筆時点の版と違います"));
        var kw = step(doc, "このソースで使っている Java のキーワード");
        assertTrue(kw.body.contains("Java SE 27"));
        assertTrue(kw.body.contains("https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html#jls-3.9"));
        var api = step(doc, "このソースで使っている Java SE の API");
        assertTrue(api.body.contains("■ java.desktop"));
        var maven = step(doc, "Maven の依存とプラグインの版");
        assertTrue(maven.body.contains("org.apache.maven.plugins:maven-compiler-plugin［plugin］ 執筆時点 3.14.0 ／ 公式の最新の安定版 3.16.0"));
        var overview = step(doc, "公式の最新情報について");
        assertTrue(overview.body.contains("JDK 27"));
    }

    @Test
    void releaseLowerThanFeatureGivesPitfall() {
        var files = TestSupport.sampleProject();
        files.put("pom.xml", TestSupport.SAMPLE_POM.replace("<maven.compiler.release>21</maven.compiler.release>", "<maven.compiler.release>11</maven.compiler.release>"));
        var a = TestSupport.analyze(dir, files);
        var doc = build(a, DefinitionCatalogTest.fromFixtures(), null);
        var order = step(doc, "Order.java を作る");
        assertTrue(order.pitfalls.stream().anyMatch(p -> p.contains("JDK 16 からの書き方")), order.pitfalls.toString());
    }

    @Test
    void packagingUsesOfficialJep() {
        var doc = build(analysis(), DefinitionCatalogTest.fromFixtures(), null);
        assertTrue(step(doc, "jpackage で EXE にする流れ").body.contains("JEP 392「Packaging Tool」"));
    }

    @Test
    void optionsJsonIsStored() {
        var doc = build(analysis(), null, null);
        assertTrue(doc.optionsJson.startsWith("{\"title\":null"));
        assertTrue(doc.optionsJson.contains("\"depth\":\"BEGINNER\""));
    }

    @Test
    void toPackage() {
        assertEquals("a.b", TutorialBuilder.toPackage("src/main/java/a/b"));
        assertEquals("a.b", TutorialBuilder.toPackage("module/src/test/java/a/b"));
    }

    @Test
    void scopeDescriptions() {
        assertTrue(TutorialBuilder.describeScope("test").startsWith("test"));
        assertTrue(TutorialBuilder.describeScope("compile").startsWith("compile"));
        assertTrue(TutorialBuilder.describeScope("provided").startsWith("provided"));
    }
}
