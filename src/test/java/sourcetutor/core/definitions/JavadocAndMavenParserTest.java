package sourcetutor.core.definitions;

import org.junit.jupiter.api.Test;
import sourcetutor.TestSupport;
import sourcetutor.core.models.KeywordCategory;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavadocAndMavenParserTest {

    @Test
    void elementListModulesAndPackages() {
        var list = JavadocIndexParser.parseElementList(TestSupport.official("javase-25-element-list.txt"), "25", "pk");
        var modules = list.stream().filter(k -> k.category == KeywordCategory.MODULE).toList();
        var packages = list.stream().filter(k -> k.category == KeywordCategory.PACKAGE).toList();
        assertTrue(modules.size() > 50);
        assertTrue(packages.size() > 200);
        var swing = packages.stream().filter(k -> k.keyword.equals("javax.swing")).findFirst().orElseThrow();
        assertEquals("java.desktop", swing.detail);
        assertEquals("https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/swing/package-summary.html", swing.docUrl);
        assertEquals("java.sql", JavadocIndexParser.packageModules(list).get("java.sql"));
    }

    @Test
    void typeIndexWithModuleUrls() {
        var el = JavadocIndexParser.parseElementList(TestSupport.official("javase-25-element-list.txt"), "25", "pk");
        var types = JavadocIndexParser.parseTypeIndex(TestSupport.official("javase-25-type-search-index.js"), "25", JavadocIndexParser.packageModules(el), "ty");
        assertTrue(types.size() > 4000, "型の数: " + types.size());
        var list = types.stream().filter(k -> k.keyword.equals("java.util.List")).findFirst().orElseThrow();
        assertEquals("java.base", list.detail);
        assertEquals("https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/List.html", list.docUrl);
        var entry = types.stream().filter(k -> k.keyword.equals("java.util.Map.Entry")).findFirst().orElseThrow();
        assertTrue(entry.docUrl.endsWith("java/util/Map.Entry.html"));
        var jdialog = types.stream().filter(k -> k.keyword.equals("javax.swing.JDialog")).findFirst().orElseThrow();
        assertEquals("java.desktop", jdialog.detail);
    }

    @Test
    void typeIndexIgnoresEntriesWithoutPackage() {
        var types = JavadocIndexParser.parseTypeIndex("typeSearchIndex = [{\"l\":\"All Classes\",\"u\":\"allclasses-index.html\"},{\"p\":\"a.b\",\"l\":\"C\",\"m\":\"mod\"}]", "25", Map.of(), "t");
        assertEquals(1, types.size());
        assertEquals("mod", types.get(0).detail);
    }

    @Test
    void emptyInputs() {
        assertTrue(JavadocIndexParser.parseElementList("", "25", "k").isEmpty());
        assertTrue(JavadocIndexParser.parseTypeIndex("", "25", Map.of(), "k").isEmpty());
    }

    @Test
    void mavenLatestStableSkipsPreRelease() {
        var md = MavenMetadataParser.parse(TestSupport.official("maven-metadata-maven-compiler-plugin.xml"));
        assertEquals("4.0.0-beta-5", md.release());
        assertEquals("3.16.0", md.latestStable(null));
        assertEquals("2026-09-02", md.lastUpdatedText());
    }

    @Test
    void mavenQualifierIsRespected() {
        var md = MavenMetadataParser.parse(TestSupport.official("maven-metadata-mssql-jdbc.xml"));
        assertEquals("13.6.0.jre11", md.latestStable("13.4.0.jre11"));
        assertEquals("13.6.0.jre8", md.latestStable("12.2.0.jre8"));
    }

    @Test
    void mavenMajorVersionJump() {
        var md = MavenMetadataParser.parse(TestSupport.official("maven-metadata-junit-jupiter.xml"));
        assertEquals("6.1.3", md.latestStable("5.13.4"));
    }

    @Test
    void mavenFeature() {
        var md = MavenMetadataParser.parse(TestSupport.official("maven-metadata-maven-compiler-plugin.xml"));
        var f = MavenMetadataParser.toFeature(md, "3.14.0", "mv");
        assertEquals("org.apache.maven.plugins:maven-compiler-plugin", f.featureName);
        assertEquals("3.16.0", f.keywords);
        assertTrue(f.description.contains("プレリリース"));
        assertEquals("https://central.sonatype.com/artifact/org.apache.maven.plugins/maven-compiler-plugin", f.docUrl);
    }

    @Test
    void metadataUrl() {
        assertEquals("https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/maven-metadata.xml",
                MavenMetadataParser.metadataUrl("https://repo.maven.apache.org/maven2/{GROUP}/{ARTIFACT}/maven-metadata.xml", "org.junit.jupiter", "junit-jupiter"));
    }

    @Test
    void versionComparison() {
        assertTrue(MavenMetadataParser.compareVersions("3.16.0", "3.9.1") > 0);
        assertTrue(MavenMetadataParser.compareVersions("1.0.0", "1.0.0-beta-1") > 0);
        assertEquals(0, MavenMetadataParser.compareVersions("2.0", "2.0"));
        for (var v : List.of("4.0.0-beta-5", "1.0-rc1", "2.0.0-M3", "1.0-SNAPSHOT", "13.5.0.jre11-preview")) {
            assertTrue(MavenMetadataParser.isPreRelease(v), v);
        }
        assertFalse(MavenMetadataParser.isPreRelease("13.6.0.jre11"));
    }

    @Test
    void notMetadata() {
        assertNull(MavenMetadataParser.parse("<html>404</html>"));
    }
}
