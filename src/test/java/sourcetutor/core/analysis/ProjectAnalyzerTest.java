package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.TestSupport;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.DependencyKind;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.ScanModels.ScanOptions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectAnalyzerTest {
    @TempDir
    Path dir;

    private AnalysisResult sample() {
        return TestSupport.analyze(dir, TestSupport.sampleProject());
    }

    @Test
    void detectedKind() {
        var a = sample();
        assertEquals("Java 21 / Swing / Maven / SQL Server（JDBC） / JUnit / jpackage", a.detectedKind);
        assertTrue(a.usesSwing);
        assertTrue(a.usesSqlServer);
        assertTrue(a.hasTests);
    }

    @Test
    void inheritedWindowRole() {
        var a = sample();
        assertEquals(FileRole.SWING_WINDOW, a.file("src/main/java/com/example/app/win/FormBase.java").role);
        assertEquals(FileRole.SWING_WINDOW, a.file("src/main/java/com/example/app/forms/MainForm.java").role);
        assertEquals(CodeLayer.UI_FORM, a.file("src/main/java/com/example/app/forms/MainForm.java").layer);
        assertEquals(CodeLayer.UI_FOUNDATION, a.file("src/main/java/com/example/app/win/FormBase.java").layer);
    }

    @Test
    void dependenciesThroughImportsAndSamePackage() {
        var a = sample();
        var deps = a.dependencies.stream().filter(d -> d.kind() == DependencyKind.TYPE_REFERENCE
                && d.fromPath().endsWith("MainForm.java")).map(d -> d.toPath()).toList();
        assertTrue(deps.contains("src/main/java/com/example/app/win/FormBase.java"));
        assertTrue(deps.contains("src/main/java/com/example/core/services/OrderService.java"));
        assertTrue(deps.contains("src/main/java/com/example/core/models/Order.java"));
        var testDeps = a.dependencies.stream().filter(d -> d.fromPath().endsWith("OrderServiceTest.java")).map(d -> d.toPath()).toList();
        assertTrue(testDeps.contains("src/main/java/com/example/core/services/OrderService.java"), "同じパッケージの型を参照");
    }

    @Test
    void mavenDependenciesAreRecorded() {
        var a = sample();
        assertEquals(2, a.dependencies.stream().filter(d -> d.kind() == DependencyKind.MAVEN_DEPENDENCY).count());
        assertEquals(2, a.dependencies.stream().filter(d -> d.kind() == DependencyKind.MAVEN_PLUGIN).count());
    }

    @Test
    void teachOrderIsLayerFirstThenDependencies() {
        var a = sample();
        int order = a.file("src/main/java/com/example/core/models/Order.java").teachOrder;
        int service = a.file("src/main/java/com/example/core/services/OrderService.java").teachOrder;
        int form = a.file("src/main/java/com/example/app/forms/MainForm.java").teachOrder;
        int base = a.file("src/main/java/com/example/app/win/FormBase.java").teachOrder;
        int program = a.file("src/main/java/com/example/app/Program.java").teachOrder;
        assertTrue(order < service);
        assertTrue(service < base);
        assertTrue(base < form);
        assertTrue(form < program);
        assertEquals(1, a.file("pom.xml").teachOrder);
        for (int i = 1; i < a.files.size(); i++) assertTrue(a.files.get(i - 1).teachOrder < a.files.get(i).teachOrder);
    }

    @Test
    void noForwardReferencesInSample() {
        var a = sample();
        for (var f : a.files) assertTrue(DependencyAnalyzer.findUnmet(a, f).isEmpty(), f.relativePath);
    }

    @Test
    void featureUsageAndExternalImports() {
        var a = sample();
        assertTrue(a.featureUsage.containsKey(JavaFeature.RECORD));
        assertTrue(a.featureUsage.containsKey(JavaFeature.TEXT_BLOCK));
        assertTrue(a.featureUsage.containsKey(JavaFeature.SWITCH_PATTERN));
        assertTrue(a.externalImports.containsKey("javax.swing.JDialog"));
        assertTrue(a.externalImports.containsKey("java.sql.Connection"));
        assertFalse(a.externalImports.containsKey("com.example.core.models.Order"));
        assertTrue(a.packages.containsKey("com.example.core.models"));
    }

    @Test
    void sqlAndBuildScriptsAreFound() {
        var a = sample();
        assertEquals(1, a.sqlScripts.size());
        assertNotNull(a.jpackageScript());
        assertEquals(FileRole.BUILD_SCRIPT, a.file("build.ps1").role);
        assertEquals("dbo.t_order", a.file("db/01_schema.sql").elements.get(0).name);
    }

    @Test
    void cyclesDoNotLoseFiles() {
        var a = TestSupport.analyze(dir, Map.of(
                "src/main/java/p/A.java", "package p; public class A { B b; }",
                "src/main/java/p/B.java", "package p; public class B { A a; }"));
        assertEquals(2, a.files.size());
        assertTrue(a.logs.stream().anyMatch(l -> l.message().contains("循環")));
        assertTrue(a.files.get(0).teachOrder > 0 && a.files.get(1).teachOrder > 0);
    }

    @Test
    void staticImportCreatesDependency() {
        var a = TestSupport.analyze(dir, Map.of(
                "src/main/java/p/util/Db.java", "package p.util; public final class Db { public static int p(int x) { return x; } }",
                "src/main/java/p/core/Use.java", "package p.core; import static p.util.Db.p; class Use { int v = p(1); }"));
        assertTrue(a.dependencies.stream().anyMatch(d -> d.fromPath().endsWith("Use.java") && d.toPath() != null && d.toPath().endsWith("Db.java")));
    }

    @Test
    void wildcardImportResolves() {
        var a = TestSupport.analyze(dir, Map.of(
                "src/main/java/p/models/Item.java", "package p.models; public class Item { }",
                "src/main/java/p/ui/View.java", "package p.ui; import p.models.*; class View { Item item; }"));
        assertTrue(a.dependencies.stream().anyMatch(d -> d.fromPath().endsWith("View.java") && d.toPath() != null && d.toPath().endsWith("Item.java")));
    }

    @Test
    void dependencyPluginCopyTargetIsGenerated() throws Exception {
        var files = TestSupport.sampleProject();
        files.put("pom.xml", Files.readString(TestSupport.MATERIAL.resolve("pom.xml")));
        TestSupport.writeProject(dir, files);
        Files.createDirectories(dir.resolve("native"));
        Files.write(dir.resolve("native/mssql-jdbc_auth-13.6.0.x64.dll"), new byte[]{'M', 'Z', 0, 0});
        var scan = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        var a = ProjectAnalyzer.analyze(scan, "x");
        var dll = a.file("native/mssql-jdbc_auth-13.6.0.x64.dll");
        assertNotNull(dll);
        assertTrue(dll.generated);
        assertTrue(dll.generatedReason.contains("maven-dependency-plugin"));
        assertEquals(FileRole.GENERATED, dll.role);
    }

    @Test
    void emptyFolder() {
        var a = TestSupport.analyze(dir, Map.of());
        assertTrue(a.files.isEmpty());
        assertNull(a.mainPom());
        assertEquals("Java", a.detectedKind);
    }
}
