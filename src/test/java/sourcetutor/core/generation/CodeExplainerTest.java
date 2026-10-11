package sourcetutor.core.generation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.TestSupport;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.TutorialOptions;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeExplainerTest {
    @TempDir
    Path dir;

    private CodeExplainer explainer() {
        var a = TestSupport.analyze(dir, TestSupport.sampleProject());
        return new CodeExplainer(new GenerationContext(a, null, TutorialOptions.defaults()));
    }

    private String explain(String path) {
        var a = TestSupport.analyze(dir, TestSupport.sampleProject());
        return new CodeExplainer(new GenerationContext(a, null, TutorialOptions.defaults())).explain(a.file(path));
    }

    @Test
    void javaSectionsInOrder() {
        var text = explain("src/main/java/com/example/core/services/OrderService.java");
        int role = text.indexOf("■ このファイルの役割");
        int pkg = text.indexOf("■ package と置き場所");
        int imp = text.indexOf("■ import");
        int types = text.indexOf("■ 宣言している型");
        int walk = text.indexOf("■ 行ごとの読み進め方");
        int feat = text.indexOf("■ このファイルに出てくる Java の書き方");
        assertTrue(role >= 0 && role < pkg && pkg < imp && imp < types && types < walk && walk < feat, text);
    }

    @Test
    void importsAreClassified() {
        var text = explain("src/main/java/com/example/core/services/OrderService.java");
        assertTrue(text.contains("import com.example.core.data.Database;　… このプロジェクトの型（src/main/java/com/example/core/data/Database.java）"));
        assertTrue(text.contains("import java.math.BigDecimal;　… 誤差の出ない数"));
    }

    @Test
    void ownTypesAreListedWithOrder() {
        var text = explain("src/main/java/com/example/app/forms/MainForm.java");
        assertTrue(text.contains("■ このファイルが使っている、自分で作った型"));
        assertTrue(text.contains("（作成済み）"));
    }

    @Test
    void recordComponents() {
        var text = explain("src/main/java/com/example/core/models/Order.java");
        assertTrue(text.contains("項目: int id、String name、BigDecimal amount"), text);
    }

    @Test
    void enumChoices() {
        assertTrue(explain("src/main/java/com/example/core/models/Status.java").contains("選択肢（3 件）: DRAFT、APPROVED、REJECTED"));
    }

    @Test
    void baseTypeDescription() {
        assertTrue(explain("src/main/java/com/example/app/win/FormBase.java").contains("JDialog はダイアログ"));
    }

    @Test
    void sqlExplanation() {
        var text = explain("db/01_schema.sql");
        assertTrue(text.contains("データベース SampleDb を作ります"));
        assertTrue(text.contains("dbo.t_order"));
        assertTrue(text.contains("■ GO について"));
    }

    @Test
    void pomExplanation() {
        var text = explain("pom.xml");
        assertTrue(text.contains("■ dependencies（依存ライブラリ）"));
        assertTrue(text.contains("maven.compiler.release = 21"));
    }

    @Test
    void propertiesKeys() {
        assertTrue(explain("src/main/resources/app.properties").contains("・title"));
    }

    @Test
    void buildScriptExplanation() {
        var text = explain("build.ps1");
        assertTrue(text.contains("--type app-image"));
        assertTrue(text.contains("--add-modules（4 個）"));
    }

    @Test
    void nameGuessUsesWordBoundary() {
        var total = new CodeElement(ElementKind.METHOD, "totalize");
        total.signature = "void totalize(int x)";
        assertEquals("処理（名前: totalize）", CodeExplainer.describeByName(total));
        var get = new CodeElement(ElementKind.METHOD, "getName");
        assertEquals("値を取り出す処理", CodeExplainer.describeByName(get));
        var is = new CodeElement(ElementKind.METHOD, "isolation");
        is.signature = "void isolation()";
        assertFalse(CodeExplainer.describeByName(is).contains("true / false"));
    }

    @Test
    void fieldsAreNotReadAsVerbs() {
        var f = new CodeElement(ElementKind.FIELD, "totalLines");
        f.signature = "int totalLines";
        assertEquals("このクラスが持つ値（int totalLines）", CodeExplainer.describeByName(f));
    }

    @Test
    void accessorWithoutVerb() {
        var m = new CodeElement(ElementKind.METHOD, "sentDate");
        m.signature = "public LocalDate sentDate()";
        assertEquals("「sentDate」の値を返す処理（名前からの推測）", CodeExplainer.describeByName(m));
    }

    @Test
    void overrideMeaning() {
        var m = new CodeElement(ElementKind.METHOD, "paintComponent");
        m.annotations.add("@Override");
        assertTrue(CodeExplainer.describeByName(m).contains("描く"));
    }

    @Test
    void modifiersAndPurposes() {
        assertEquals("どこからでも使える／インスタンスを作らずに使う", CodeExplainer.describeModifiers("public static"));
        assertTrue(CodeExplainer.purposeOf("javax.swing.table").contains("JTable"));
        assertTrue(CodeExplainer.purposeOf("java.util.concurrent.locks").contains("並行処理"));
        assertEquals("", CodeExplainer.purposeOf("com.unknown"));
    }

    @Test
    void walkthroughIsCapped() {
        var e = new CodeElement(ElementKind.CLASS, "Big");
        var list = new java.util.ArrayList<CodeElement>();
        for (int i = 0; i < 120; i++) {
            var m = new CodeElement(ElementKind.FIELD, "f" + i);
            m.startLine = i;
            m.endLine = i;
            list.add(m);
        }
        var lines = CodeExplainer.walkthrough(list);
        assertEquals(81, lines.size());
        assertTrue(lines.getLast().contains("ほか 40 件"));
        assertTrue(e.children.isEmpty());
    }

    @Test
    void explainerInstanceWorks() {
        assertTrue(explainer() != null);
    }
}
