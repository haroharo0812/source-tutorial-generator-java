package sourcetutor.core.export;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialStep;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExporterTest {
    @TempDir
    Path dir;

    private static TutorialDocument doc() {
        var d = new TutorialDocument();
        d.title = "テスト <手順書>";
        d.subtitle = "VS Code + Maven";
        d.generatedAt = LocalDateTime.of(2026, 10, 11, 9, 30);
        var s1 = new TutorialStep();
        s1.chapterNo = 1;
        s1.chapterTitle = "準備";
        s1.stepNo = 1;
        s1.stepLabel = "手順 1";
        s1.title = "JDK を入れる";
        s1.kind = StepKind.ENVIRONMENT;
        s1.goal = "公式 https://openjdk.org/projects/jdk/ を見る";
        s1.operations.add("winget install Microsoft.OpenJDK.25");
        s1.operations.add("※ 注記");
        s1.checkPoints.add("java -version が出る");
        var s2 = new TutorialStep();
        s2.chapterNo = 2;
        s2.chapterTitle = "ソース";
        s2.stepNo = 2;
        s2.stepLabel = "手順 2";
        s2.title = "A.java を作る";
        s2.kind = StepKind.ADD_FILE;
        s2.targetPath = "src/main/java/a/A.java";
        s2.codeBlock = "class A {\n    String s = \"<b>&\";\n    // ```\n}\n";
        s2.codeLanguage = "java";
        s2.explanation = "■ 役割\n説明";
        s2.pitfalls.add("注意 1");
        var s3 = new TutorialStep();
        s3.chapterNo = 2;
        s3.chapterTitle = "ソース";
        s3.stepNo = 3;
        s3.stepLabel = "手順 3";
        s3.title = "target（自動生成）";
        s3.kind = StepKind.GENERATED;
        s3.generated = true;
        d.steps.add(s1);
        d.steps.add(s2);
        d.steps.add(s3);
        d.terms.add(new GlossaryEntry("Maven", "開発環境", "ビルド|道具"));
        return d;
    }

    @Test
    void htmlIsSelfContainedWithTocSearchAndProgress() {
        var html = HtmlExporter.export(doc());
        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertTrue(html.contains("<title>テスト &lt;手順書&gt;</title>"));
        assertTrue(html.contains("id=\"filter\""));
        assertTrue(html.contains("localStorage"));
        assertTrue(html.contains("href=\"#step-2\""));
        assertFalse(html.contains("<link rel=\"stylesheet\""));
        assertFalse(html.contains("<script src="));
    }

    @Test
    void htmlExternalLinksOpenInNewTab() {
        var html = HtmlExporter.export(doc());
        assertTrue(html.contains("<a href=\"https://openjdk.org/projects/jdk/\" target=\"_blank\" rel=\"noopener\">"));
    }

    @Test
    void htmlEscapesCode() {
        var html = HtmlExporter.export(doc());
        assertTrue(html.contains("String s = &quot;&lt;b&gt;&amp;&quot;;"));
        assertFalse(html.contains("\"<b>&\""));
    }

    @Test
    void htmlLineNumberColumnMatchesLines() {
        var html = HtmlExporter.export(doc());
        assertTrue(html.contains("<pre class=\"ln\">1\n2\n3\n4\n</pre>"));
        assertTrue(html.contains("4 行</span>"));
    }

    @Test
    void htmlGeneratedBadge() {
        assertTrue(HtmlExporter.export(doc()).contains("自動生成／手で作らない"));
    }

    @Test
    void markdownStructure() {
        var md = MarkdownExporter.export(doc());
        assertTrue(md.startsWith("# テスト <手順書>"));
        assertTrue(md.contains("## 第 1 章　準備"));
        assertTrue(md.contains("### 手順 2　A.java を作る"));
        assertTrue(md.contains("- [ ] java -version が出る"));
        assertTrue(md.contains("1. winget install Microsoft.OpenJDK.25"));
        assertTrue(md.contains("   ※ 注記"));
        assertTrue(md.contains("| Maven | 開発環境 | ビルド\\|道具 |"));
    }

    @Test
    void markdownFenceIsLongerThanBackticksInCode() {
        var md = MarkdownExporter.export(doc());
        assertTrue(md.contains("````java\n"));
        assertEquals("````", MarkdownExporter.fenceFor("a ``` b"));
        assertEquals("```", MarkdownExporter.fenceFor("plain"));
    }

    @Test
    void textHasLineNumbers() {
        var txt = TextExporter.export(doc());
        assertTrue(txt.contains("1| class A {"));
        assertTrue(txt.contains("  □ java -version が出る"));
        assertTrue(txt.contains("（自動生成・手で作らない）"));
    }

    @Test
    void writeAddsBomAndExtension() throws Exception {
        for (var f : ExportFormat.values()) {
            var p = f.write(doc(), dir, "手順書");
            assertTrue(p.getFileName().toString().endsWith(f.extension()));
            var bytes = Files.readAllBytes(p);
            assertEquals((byte) 0xEF, bytes[0]);
            assertEquals((byte) 0xBB, bytes[1]);
            assertEquals((byte) 0xBF, bytes[2]);
        }
    }

    @Test
    void safeFileName() {
        assertEquals("a_b_c", ExportFormat.safeFileName("a/b:c"));
        assertEquals("手順書", ExportFormat.safeFileName(" "));
        assertEquals(120, ExportFormat.safeFileName("x".repeat(300)).length());
    }

    @Test
    void linkifyStopsAtJapanesePunctuation() {
        assertEquals("<a href=\"https://a.b/c\" target=\"_blank\" rel=\"noopener\">https://a.b/c</a>。", HtmlExporter.linkify("https://a.b/c。"));
    }
}
