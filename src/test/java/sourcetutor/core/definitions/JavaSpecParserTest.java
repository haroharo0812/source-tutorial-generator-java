package sourcetutor.core.definitions;

import org.junit.jupiter.api.Test;
import sourcetutor.TestSupport;
import sourcetutor.core.analysis.JavaParser;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageKeyword;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 実際に取得した公式のページ（src/test/resources/official の控え）で解析を確かめる。 */
class JavaSpecParserTest {

    private static List<String> words(List<LanguageKeyword> list, KeywordCategory c) {
        return list.stream().filter(k -> k.category == c).map(k -> k.keyword).collect(Collectors.toList());
    }

    @Test
    void specIndexFindsVersionsNewestFirst() {
        var specs = JavaSpecParser.parseSpecIndex(TestSupport.official("javase-specs-index.html"), "k");
        assertEquals("27", specs.get(0).version);
        assertEquals("27", JavaSpecParser.latestJls(specs));
        assertTrue(specs.stream().anyMatch(f -> f.version.equals("8") && "JLS".equals(f.keywords)));
        assertTrue(specs.stream().anyMatch(f -> "JVMS".equals(f.keywords)));
        assertEquals("https://docs.oracle.com/javase/specs/jls/se27/html/index.html", specs.get(0).docUrl);
        assertTrue(specs.get(0).description.contains("JSR 402"));
    }

    @Test
    void se25LexicalStructure() {
        var list = JavaSpecParser.parseLexical(TestSupport.official("jls-se25-ch3.html"), "https://x/jls-3.html", "25", "jls");
        assertEquals(51, words(list, KeywordCategory.RESERVED).size());
        assertEquals(17, words(list, KeywordCategory.CONTEXTUAL).size());
        assertEquals(12, words(list, KeywordCategory.SEPARATOR).size());
        assertEquals(38, words(list, KeywordCategory.OPERATOR).size());
        assertEquals(List.of("true", "false", "null"), words(list, KeywordCategory.LITERAL));
    }

    @Test
    void se27UsesDivIdsButParsesTheSame() {
        // SE 27 から目印が <a name=…> から <div id=…> に変わった。両方を読めること
        var list = JavaSpecParser.parseLexical(TestSupport.official("jls-se27-ch3.html"), "https://x/jls-3.html", "27", "jls");
        assertEquals(121, list.size());
        assertTrue(words(list, KeywordCategory.RESERVED).contains("_"));
        assertTrue(words(list, KeywordCategory.CONTEXTUAL).contains("non-sealed"));
    }

    @Test
    void operatorsIncludeNestedArrow() {
        var list = JavaSpecParser.parseLexical(TestSupport.official("jls-se25-ch3.html"), "u", "25", "jls");
        var ops = words(list, KeywordCategory.OPERATOR);
        assertTrue(ops.containsAll(List.of("->", ">>>=", "&&", "<=")));
        assertTrue(words(list, KeywordCategory.SEPARATOR).containsAll(List.of("...", "::", "@")));
    }

    @Test
    void urlsPointToSections() {
        var list = JavaSpecParser.parseLexical(TestSupport.official("jls-se25-ch3.html"), "https://d/jls-3.html", "25", "jls");
        var abs = list.stream().filter(k -> k.keyword.equals("abstract")).findFirst().orElseThrow();
        assertEquals("https://d/jls-3.html#jls-3.9", abs.docUrl);
        assertEquals("JLS §3.9（Java SE 25）", abs.detail);
        var arrow = list.stream().filter(k -> k.keyword.equals("->")).findFirst().orElseThrow();
        assertTrue(arrow.docUrl.endsWith("#jls-3.12"));
    }

    @Test
    void officialKeywordsMatchTheParser() {
        var list = JavaSpecParser.parseLexical(TestSupport.official("jls-se27-ch3.html"), "u", "27", "jls");
        for (var w : words(list, KeywordCategory.RESERVED)) assertTrue(JavaParser.REVIEWED_KEYWORDS.contains(w), w);
        for (var w : words(list, KeywordCategory.CONTEXTUAL)) assertTrue(JavaParser.REVIEWED_KEYWORDS.contains(w), w);
        assertEquals(JavaParser.OPERATORS.stream().sorted().toList(), words(list, KeywordCategory.OPERATOR).stream().sorted().toList());
        assertEquals(JavaParser.SEPARATORS.stream().sorted().toList(), words(list, KeywordCategory.SEPARATOR).stream().sorted().toList());
    }

    @Test
    void changedStructureGivesZero() {
        assertTrue(JavaSpecParser.parseLexical("<html><body>no grammar here</body></html>", "u", "25", "k").isEmpty());
        assertTrue(JavaSpecParser.parseSpecIndex("<html></html>", "k").isEmpty());
    }

    @Test
    void anchorEitherForm() {
        assertEquals(3, JavaSpecParser.indexOfAnchor("<a id=\"x\">", "x", 0));
        assertEquals(3, JavaSpecParser.indexOfAnchor("<a name=\"x\">", "x", 0));
        assertEquals(-1, JavaSpecParser.indexOfAnchor("<a>", "x", 0));
    }
}
