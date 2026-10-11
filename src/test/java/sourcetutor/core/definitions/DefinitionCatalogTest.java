package sourcetutor.core.definitions;

import org.junit.jupiter.api.Test;
import sourcetutor.TestSupport;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DefinitionCatalogTest {
    private static DefinitionCatalog cached;

    /** 控えの公式ページだけで作った定義（DB を使わない）。 */
    public static synchronized DefinitionCatalog fromFixtures() {
        if (cached == null) cached = build();
        return cached;
    }

    private static DefinitionCatalog build() {
        var keywords = new ArrayList<LanguageKeyword>();
        var features = new ArrayList<LanguageFeature>();
        features.addAll(JavaSpecParser.parseSpecIndex(TestSupport.official("javase-specs-index.html"), "java-spec-index"));
        features.addAll(OpenJdkParser.parseReleases(TestSupport.official("openjdk-jdk-releases.html"), "openjdk-releases"));
        keywords.addAll(JavaSpecParser.parseLexical(TestSupport.official("jls-se27-ch3.html"),
                "https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html", "27", "jls-lexical"));
        for (int v = 10; v <= 27; v++) {
            features.addAll(OpenJdkParser.parseJeps(TestSupport.official("openjdk-jdk-" + v + ".html"), String.valueOf(v),
                    "https://openjdk.org/projects/jdk/" + v + "/", "openjdk-jeps"));
        }
        var el = JavadocIndexParser.parseElementList(TestSupport.official("javase-25-element-list.txt"), "25", "javase-api-packages");
        keywords.addAll(el);
        keywords.addAll(JavadocIndexParser.parseTypeIndex(TestSupport.official("javase-25-type-search-index.js"), "25",
                JavadocIndexParser.packageModules(el), "javase-api-types"));
        for (var name : List.of("maven-metadata-mssql-jdbc.xml", "maven-metadata-junit-jupiter.xml", "maven-metadata-maven-compiler-plugin.xml")) {
            features.add(MavenMetadataParser.toFeature(MavenMetadataParser.parse(TestSupport.official(name)), null, "maven-central"));
        }
        return new DefinitionCatalog(keywords, features);
    }

    @Test
    void emptyCatalog() {
        var c = DefinitionCatalog.empty();
        assertTrue(c.isEmpty());
        assertNull(c.finalizedJep(JavaFeature.RECORD));
        assertNull(c.latestGaJdk());
        assertFalse(c.hasApi());
    }

    @Test
    void finalizedAndPreviewJeps() {
        var c = fromFixtures();
        var rec = c.finalizedJep(JavaFeature.RECORD);
        assertEquals("16", rec.version);
        assertEquals("JEP 395", DefinitionCatalog.numberOf(rec));
        assertEquals("Records", DefinitionCatalog.titleOf(rec));
        assertEquals(List.of("14", "15"), c.previewJeps(JavaFeature.RECORD).stream().map(f -> f.version).toList());
    }

    @Test
    void languageFeatureVersionsFromOfficialJeps() {
        var c = fromFixtures();
        var expected = Map.of(JavaFeature.VAR, "10", JavaFeature.SWITCH_EXPRESSION, "14", JavaFeature.TEXT_BLOCK, "15",
                JavaFeature.PATTERN_INSTANCEOF, "16", JavaFeature.SEALED, "17", JavaFeature.RECORD_PATTERN, "21",
                JavaFeature.SWITCH_PATTERN, "21", JavaFeature.UNNAMED_VARIABLE, "22", JavaFeature.MODULE_IMPORT, "25",
                JavaFeature.HTTP_CLIENT, "11");
        for (var e : expected.entrySet()) {
            var jep = c.finalizedJep(e.getKey());
            assertNotNull(jep, e.getKey().name());
            assertEquals(e.getValue(), jep.version, e.getKey().name());
        }
    }

    @Test
    void builtinVersionsAgreeWithOfficial() {
        var c = fromFixtures();
        for (var f : JavaFeature.values()) {
            var jep = c.finalizedJep(f);
            if (jep != null) assertEquals(String.valueOf(f.builtinSince()), jep.version, f.name());
        }
    }

    @Test
    void jepByTitle() {
        var c = fromFixtures();
        assertEquals("16", c.jepByTitle("Packaging Tool").version);
        assertEquals("18", c.jepByTitle("UTF-8 by Default").version);
        assertNull(c.jepByTitle("No Such JEP"));
    }

    @Test
    void releasesAndSpecs() {
        var c = fromFixtures();
        assertEquals("27", c.latestGaJdk().version);
        assertEquals("28", c.developmentJdk().version);
        assertEquals("27", c.latestJls().version);
        assertEquals("27", c.keywordSpecVersion());
        assertEquals("25", c.apiVersion());
        assertTrue(c.jdk(25).description.startsWith("GA"));
    }

    @Test
    void apiLookup() {
        var c = fromFixtures();
        assertEquals("java.desktop", c.apiType("javax.swing.JPanel").detail);
        assertEquals("java.sql", c.apiPackage("java.sql").detail);
        assertNotNull(c.apiModule("java.base"));
        assertNull(c.apiType("com.example.Nope"));
    }

    @Test
    void keywordsAndOperators() {
        var c = fromFixtures();
        assertEquals("予約語", c.keyword("class").category.label());
        assertEquals("文脈キーワード", c.keyword("record").category.label());
        assertEquals("リテラル", c.keyword("null").category.label());
        assertEquals("演算子", c.operator("->").category.label());
        assertEquals("区切り子", c.operator("::").category.label());
    }

    @Test
    void mavenLatest() {
        var c = fromFixtures();
        assertEquals("6.1.3", c.maven("org.junit.jupiter:junit-jupiter").keywords);
        assertNull(c.maven("x:y"));
    }
}
