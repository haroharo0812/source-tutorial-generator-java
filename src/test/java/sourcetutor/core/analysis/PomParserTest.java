package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import sourcetutor.TestSupport;

import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PomParserTest {

    @Test
    void coordinatesAndProperties() {
        var pom = PomParser.parse(TestSupport.SAMPLE_POM, "pom.xml");
        assertEquals("com.example", pom.groupId);
        assertEquals("sample-app", pom.artifactId);
        assertEquals("1.0.0", pom.version);
        assertEquals("jar", pom.packaging);
        assertEquals("サンプル", pom.name);
        assertEquals("21", pom.javaRelease);
        assertEquals(21, pom.javaReleaseNumber());
        assertEquals("UTF-8", pom.sourceEncoding);
        assertEquals("sample", pom.finalName);
    }

    @Test
    void propertyReferenceIsResolvedButRawIsKept() {
        var pom = PomParser.parse(TestSupport.SAMPLE_POM, "pom.xml");
        var d = pom.dependencies.get(0);
        assertEquals("13.6.0.jre11", d.version);
        assertEquals("${mssql.version}.jre11", d.rawVersion);
        assertEquals("compile", d.scope);
        assertTrue(d.purpose.contains("SQL Server"));
    }

    @Test
    void testScope() {
        var pom = PomParser.parse(TestSupport.SAMPLE_POM, "pom.xml");
        assertEquals("test", pom.dependencies.get(1).scope);
    }

    @Test
    void pluginsAndMainClass() {
        var pom = PomParser.parse(TestSupport.SAMPLE_POM, "pom.xml");
        assertEquals(2, pom.plugins.size());
        assertNotNull(pom.plugin("maven-jar-plugin"));
        assertEquals("com.example.app.Program", pom.mainClass);
    }

    @Test
    void releaseFallsBackToSource() {
        var pom = PomParser.parse("<project><artifactId>a</artifactId><properties><maven.compiler.source>1.8</maven.compiler.source></properties></project>", "pom.xml");
        assertEquals(8, pom.javaReleaseNumber());
    }

    @Test
    void releaseFromCompilerConfiguration() {
        var pom = PomParser.parse("<project><artifactId>a</artifactId><build><plugins><plugin><artifactId>maven-compiler-plugin</artifactId>"
                + "<configuration><release>17</release></configuration></plugin></plugins></build></project>", "pom.xml");
        assertEquals("17", pom.javaRelease);
        assertEquals("org.apache.maven.plugins", pom.plugins.get(0).groupId);
    }

    @Test
    void parentSuppliesGroupAndVersion() {
        var pom = PomParser.parse("<project><parent><groupId>g</groupId><artifactId>p</artifactId><version>2</version></parent><artifactId>c</artifactId></project>", "c/pom.xml");
        assertEquals("g", pom.groupId);
        assertEquals("2", pom.version);
        assertEquals("c", pom.folder());
    }

    @Test
    void brokenXmlFallsBackToRegex() {
        var pom = PomParser.parse("<project><artifactId>broken</artifactId><dependencies><dependency><groupId>x</groupId><artifactId>y</artifactId><version>1</version></dependency></dependencies>", "pom.xml");
        assertNotNull(pom.parseWarning);
        assertEquals(1, pom.dependencies.size());
        assertEquals("y", pom.dependencies.get(0).artifactId);
    }

    @Test
    void resolveKeepsUnknown() {
        assertEquals("${x}-1", PomParser.resolve("${x}-1", Map.of()));
        assertEquals("a-b", PomParser.resolve("${p}-b", Map.of("p", "a")));
    }

    @Test
    void multipleOutputDirectoriesAreKept() throws Exception {
        var xml = Files.readString(TestSupport.MATERIAL.resolve("pom.xml"));
        var pom = PomParser.parse(xml, "pom.xml");
        var dep = pom.plugin("maven-dependency-plugin");
        var out = dep.notableConfig.get("outputDirectory");
        assertTrue(out.contains("/lib"));
        assertTrue(out.contains("/native"));
        assertTrue(pom.hasDependency("mssql-jdbc_auth"));
        assertEquals("dll", pom.dependencies.stream().filter(d -> d.artifactId.equals("mssql-jdbc_auth")).findFirst().orElseThrow().type);
    }

    @Test
    void emptyPom() {
        var pom = PomParser.parse("", "pom.xml");
        assertNotNull(pom.parseWarning);
        assertNull(pom.javaRelease);
    }

    @Test
    void purposes() {
        assertTrue(PomParser.purposeOf("org.junit.jupiter", "junit-jupiter-params").contains("JUnit"));
        assertTrue(PomParser.pluginPurposeOf("maven-surefire-plugin").contains("mvn test"));
        assertEquals("", PomParser.purposeOf("x", "y"));
    }
}
