package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.SourceFileRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileClassifierTest {

    private static SourceFileRecord java(String path, String code) {
        var f = new SourceFileRecord();
        f.relativePath = path;
        f.fileName = path.substring(path.lastIndexOf('/') + 1);
        f.extension = ".java";
        f.language = LanguageKind.JAVA;
        f.content = code;
        f.java = JavaParser.parse(code, f.fileName);
        f.role = FileClassifier.javaRole(f);
        f.layer = FileClassifier.layerOf(f);
        return f;
    }

    private static SourceFileRecord other(String path) {
        var f = new SourceFileRecord();
        f.relativePath = path;
        f.fileName = path.substring(path.lastIndexOf('/') + 1);
        f.extension = SourceScanner.extensionOf(f.fileName);
        f.language = FileClassifier.languageOf(f.fileName);
        f.role = FileClassifier.nonJavaRole(f, false);
        f.layer = FileClassifier.layerOf(f);
        return f;
    }

    @Test
    void languages() {
        assertEquals(LanguageKind.JAVA, FileClassifier.languageOf("A.java"));
        assertEquals(LanguageKind.SQL, FileClassifier.languageOf("x.SQL"));
        assertEquals(LanguageKind.POWERSHELL, FileClassifier.languageOf("build.ps1"));
        assertEquals(LanguageKind.GIT, FileClassifier.languageOf(".gitignore"));
        assertEquals(LanguageKind.BINARY, FileClassifier.languageOf("app.ico"));
        assertEquals("java", LanguageKind.JAVA.fence());
    }

    @Test
    void entryPoint() {
        var f = java("src/main/java/a/app/Program.java", "package a.app; public class Program { public static void main(String[] a) { } }");
        assertEquals(FileRole.ENTRY_POINT, f.role);
        assertEquals(CodeLayer.ENTRY_POINT, f.layer);
    }

    @Test
    void testSourceByPathAndAnnotation() {
        assertEquals(FileRole.TEST, java("src/test/java/a/XTest.java", "package a; class XTest { }").role);
        var annotated = java("src/main/java/a/Y.java", "package a; class Y { @Test void t() { } }");
        assertEquals(FileRole.TEST, annotated.role);
        assertEquals(CodeLayer.TEST, annotated.layer);
    }

    @Test
    void swingWindowAndComponent() {
        assertEquals(FileRole.SWING_WINDOW, java("src/main/java/a/forms/MainForm.java", "package a.forms; public class MainForm extends JFrame { }").role);
        var panel = java("src/main/java/a/controls/Chart.java", "package a.controls; public class Chart extends JPanel { }");
        assertEquals(FileRole.SWING_COMPONENT, panel.role);
        assertEquals(CodeLayer.UI_SUPPORT, panel.layer);
    }

    @Test
    void layersByPackageSegments() {
        assertEquals(CodeLayer.MODEL, java("src/main/java/k/core/models/A.java", "package k.core.models; public class A { }").layer);
        assertEquals(CodeLayer.SERVICE, java("src/main/java/k/core/services/B.java", "package k.core.services; public class B { }").layer);
        assertEquals(CodeLayer.DATA_ACCESS, java("src/main/java/k/core/data/C.java", "package k.core.data; public class C { }").layer);
        assertEquals(CodeLayer.NAVIGATION, java("src/main/java/k/core/navigation/D.java", "package k.core.navigation; public record D(String k) { }").layer);
        assertEquals(CodeLayer.UI_FOUNDATION, java("src/main/java/k/app/win/E.java", "package k.app.win; public class E extends JPanel { }").layer);
        assertEquals(CodeLayer.UTILITY, java("src/main/java/k/core/Fmt.java", "package k.core; public final class Fmt { }").layer);
        assertEquals(CodeLayer.REPOSITORY, java("src/main/java/k/repositories/R.java", "package k.repositories; public class R { }").layer);
    }

    @Test
    void appRootClassIsUiSupport() {
        assertEquals(CodeLayer.UI_SUPPORT, java("src/main/java/k/app/Ui.java", "package k.app; public final class Ui { }").layer);
    }

    @Test
    void formsPackageHelperIsUiSupport() {
        var helper = java("src/main/java/k/app/forms/Layouts.java", "package k.app.forms; final class Layouts { }");
        assertEquals(CodeLayer.UI_SUPPORT, helper.layer);
        var view = java("src/main/java/k/app/forms/OrderView.java", "package k.app.forms; final class OrderView extends ViewBase { }");
        assertEquals(CodeLayer.UI_FORM, view.layer);
    }

    @Test
    void layerByNameWhenPackageSaysNothing() {
        assertEquals(CodeLayer.SERVICE, java("src/main/java/x/y/OrderService.java", "package x.y; public class OrderService { }").layer);
        assertEquals(CodeLayer.REPOSITORY, java("src/main/java/x/y/OrderDao.java", "package x.y; public class OrderDao { }").layer);
        assertEquals(CodeLayer.MODEL, java("src/main/java/x/y/Kind.java", "package x.y; public enum Kind { A }").layer);
    }

    @Test
    void wordBoundaryInNames() {
        assertFalse(FileClassifier.endsWithWord("Platform", "Form"));
        assertTrue(FileClassifier.endsWithWord("MainForm", "Form"));
        assertFalse(FileClassifier.startsWithWord("Isolation", "Is"));
        assertTrue(FileClassifier.startsWithWord("IsValid", "Is"));
        assertTrue(FileClassifier.startsWithWord("To", "To"));
    }

    @Test
    void kindsOfTypes() {
        assertEquals(FileRole.RECORD, java("src/main/java/a/R.java", "package a; public record R(int x) { }").role);
        assertEquals(FileRole.INTERFACE, java("src/main/java/a/I.java", "package a; public interface I { }").role);
        assertEquals(FileRole.ENUM, java("src/main/java/a/E.java", "package a; public enum E { X }").role);
        assertEquals(FileRole.ANNOTATION, java("src/main/java/a/N.java", "package a; public @interface N { }").role);
        assertEquals(FileRole.EXCEPTION, java("src/main/java/a/BizException.java", "package a; public class BizException extends RuntimeException { }").role);
    }

    @Test
    void moduleAndPackageInfo() {
        assertEquals(FileRole.MODULE_INFO, java("src/main/java/module-info.java", "module a { requires java.sql; }").role);
        assertEquals(FileRole.PACKAGE_INFO, java("src/main/java/a/package-info.java", "/** 説明 */ package a;").role);
    }

    @Test
    void nonJavaRoles() {
        assertEquals(FileRole.POM, other("pom.xml").role);
        assertEquals(CodeLayer.PROJECT_FILE, other("pom.xml").layer);
        assertEquals(FileRole.SQL_SCRIPT, other("db/01.sql").role);
        assertEquals(FileRole.CONFIG, other("src/main/resources/app.properties").role);
        assertEquals(FileRole.BINARY_ASSET, other("src/main/resources/icon.png").role);
        assertEquals(FileRole.DOCUMENT, other("README.md").role);
        assertEquals(FileRole.SCRIPT, other("tools/gen.py").role);
        assertEquals(FileRole.VCS_CONFIG, other(".gitignore").role);
        assertEquals(CodeLayer.CONFIGURATION, other(".gitignore").layer);
    }

    @Test
    void generatedReasons() {
        assertNotNull(FileClassifier.generatedReason("target/classes/A.class"));
        assertNotNull(FileClassifier.generatedReason(".classpath"));
        assertNotNull(FileClassifier.generatedReason(".vscode/launch.json"));
        assertNotNull(FileClassifier.generatedReason(".mvn/wrapper/maven-wrapper.properties"));
        assertNotNull(FileClassifier.generatedReason("mvnw.cmd"));
        assertNull(FileClassifier.generatedReason("src/main/java/A.java"));
    }

    @Test
    void summaries() {
        var f = java("src/main/java/a/Doc.java", "package a; /** 書類を扱う。 */ public class Doc { }");
        assertEquals("クラス Doc　書類を扱う。", FileClassifier.summarize(f));
    }

    @Test
    void mainTypeIsTheOneNamedLikeTheFile() {
        var f = java("src/main/java/a/B.java", "package a; class Helper { } public class B { }");
        assertEquals("B", FileClassifier.mainType(f).name);
    }

    @Test
    void simpleTypeName() {
        assertEquals("List", FileClassifier.simpleTypeName("java.util.List<String>"));
        assertEquals("Map", FileClassifier.simpleTypeName(" Map<K, V> "));
    }
}
