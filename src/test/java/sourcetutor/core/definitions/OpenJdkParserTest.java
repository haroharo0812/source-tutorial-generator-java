package sourcetutor.core.definitions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sourcetutor.TestSupport;
import sourcetutor.core.models.LanguageFeature;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenJdkParserTest {

    private static List<LanguageFeature> jeps(int version) {
        return OpenJdkParser.parseJeps(TestSupport.official("openjdk-jdk-" + version + ".html"), String.valueOf(version),
                "https://openjdk.org/projects/jdk/" + version + "/", "jeps");
    }

    private static LanguageFeature jep(int version, int number) {
        return jeps(version).stream().filter(f -> f.featureName.startsWith("JEP " + number + ":")).findFirst().orElseThrow();
    }

    @Test
    void releasesWithGaAndDevelopment() {
        var r = OpenJdkParser.parseReleases(TestSupport.official("openjdk-jdk-releases.html"), "rel");
        assertEquals(19, r.size());
        var jdk27 = r.stream().filter(f -> f.version.equals("27")).findFirst().orElseThrow();
        assertEquals("GA 2026/09/15", jdk27.description);
        assertEquals("GA", jdk27.keywords);
        var jdk28 = r.stream().filter(f -> f.version.equals("28")).findFirst().orElseThrow();
        assertEquals("開発中", jdk28.description);
        assertEquals("https://openjdk.org/projects/jdk/28/", jdk28.docUrl);
    }

    @Test
    void gaVersionsAreSortedAndExcludeDevelopment() {
        var ga = OpenJdkParser.gaVersions(OpenJdkParser.parseReleases(TestSupport.official("openjdk-jdk-releases.html"), "rel"));
        assertEquals(10, ga.getFirst());
        assertEquals(27, ga.getLast());
        assertFalse(ga.contains(28));
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27})
    void everyReleasePageHasJeps(int version) {
        var list = jeps(version);
        assertTrue(list.size() >= 5, "JDK " + version + " の JEP が少なすぎる: " + list.size());
        for (var f : list) {
            assertTrue(f.featureName.matches("JEP \\d+: .+"), f.featureName);
            assertTrue(f.docUrl.startsWith("https://openjdk.org/jeps/"), f.docUrl);
        }
    }

    @Test
    void oldFormatWithBrIsParsed() {
        // JDK 10 は表ではなく「286: <a>…</a><br/>」の並び
        var f = jep(10, 286);
        assertEquals("JEP 286: Local-Variable Type Inference", f.featureName);
        assertEquals("VAR", f.keywords);
        assertEquals("正式", f.description);
    }

    @Test
    void recordsFinalizedIn16WithPreviewsBefore() {
        assertEquals("RECORD", jep(16, 395).keywords);
        assertEquals("正式", jep(16, 395).description);
        var preview = jep(14, 359);
        assertTrue(preview.description.startsWith("プレビュー"));
        assertEquals("RECORD", preview.keywords);
    }

    @Test
    void switchExpressionsStandardTitle() {
        var f = jep(14, 361);
        assertTrue(f.featureName.contains("Switch Expressions"));
        assertTrue(f.keywords.contains("SWITCH_EXPRESSION"));
        assertTrue(f.keywords.contains("YIELD"));
    }

    @Test
    void jdk25LanguageFeatures() {
        assertEquals("MODULE_IMPORT", jep(25, 511).keywords);
        assertEquals("COMPACT_SOURCE", jep(25, 512).keywords);
        assertTrue(jep(25, 507).description.startsWith("プレビュー"));
    }

    @Test
    void multiLineTitlesAreJoined() {
        var f = jep(25, 512);
        assertEquals("JEP 512: Compact Source Files and Instance Main Methods", f.featureName);
    }

    @Test
    void relativeLinksBecomeAbsolute() {
        assertEquals("https://openjdk.org/jeps/511", jep(25, 511).docUrl);
    }

    @Test
    void titleNormalization() {
        assertEquals("unnamed variables and patterns", OpenJdkParser.normalizeTitle("Unnamed Variables & Patterns"));
        assertEquals("http client", OpenJdkParser.normalizeTitle("HTTP Client (Standard)"));
        assertEquals("records", OpenJdkParser.normalizeTitle("Records (Second Preview)"));
        assertTrue(OpenJdkParser.isPreview("Records (Second Preview)"));
        assertFalse(OpenJdkParser.isPreview("HTTP Client (Standard)"));
        assertTrue(OpenJdkParser.isPreview("Vector API (Tenth Incubator)"));
    }

    @Test
    void statusTexts() {
        assertTrue(OpenJdkParser.statusOf("Vector API (Tenth Incubator)").startsWith("インキュベーター"));
        assertTrue(OpenJdkParser.statusOf("JFR CPU-Time Profiling (Experimental)").startsWith("実験的"));
        assertEquals("削除・非推奨", OpenJdkParser.statusOf("Remove the 32-bit x86 Port"));
    }

    @Test
    void pageWithoutFeaturesGivesZero() {
        assertTrue(OpenJdkParser.parseJeps("<html><h2>Schedule</h2></html>", "9", "u", "k").isEmpty());
        assertTrue(OpenJdkParser.parseReleases("<html></html>", "k").isEmpty());
    }
}
