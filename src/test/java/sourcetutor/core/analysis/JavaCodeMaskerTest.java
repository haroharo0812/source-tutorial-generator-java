package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaCodeMaskerTest {

    @Test
    void lineCommentIsBlanked() {
        var r = JavaCodeMasker.mask("int a; // { comment }\nint b;");
        assertFalse(r.masked.contains("{"));
        assertTrue(r.masked.contains("int b;"));
    }

    @Test
    void lengthAndNewlinesArePreserved() {
        var src = "/* a\n b { */\nString s = \"x{y}\";\nchar c = '{';\n";
        var r = JavaCodeMasker.mask(src);
        assertEquals(src.length(), r.masked.length());
        assertEquals(src.chars().filter(c -> c == '\n').count(), r.masked.chars().filter(c -> c == '\n').count());
    }

    @Test
    void stringContentIsBlankedButQuotesRemain() {
        var r = JavaCodeMasker.mask("var s = \"{ok}\";");
        assertEquals("var s = \"    \";", r.masked);
        assertEquals(1, r.stringCount);
    }

    @Test
    void escapedQuoteInsideStringDoesNotEndIt() {
        var r = JavaCodeMasker.mask("var s = \"a\\\"{\"; int x;");
        assertFalse(r.masked.contains("{"));
        assertTrue(r.masked.endsWith("int x;"));
    }

    @Test
    void charLiteralWithBraceIsBlanked() {
        var r = JavaCodeMasker.mask("if (c == '}') { }");
        assertEquals(1, r.masked.chars().filter(c -> c == '}').count());
        assertEquals(1, r.charCount);
    }

    @Test
    void escapedCharLiteral() {
        var r = JavaCodeMasker.mask("char q = '\\''; int y;");
        assertTrue(r.masked.endsWith("int y;"));
    }

    @Test
    void textBlockIsBlankedAndCounted() {
        var src = "String sql = \"\"\"\n    SELECT { }\n    \"\"\";\nint z;";
        var r = JavaCodeMasker.mask(src);
        assertEquals(1, r.textBlockCount);
        assertFalse(r.masked.contains("SELECT"));
        assertFalse(r.masked.contains("{"));
        assertTrue(r.masked.contains("int z;"));
    }

    @Test
    void textBlockWithEscapedTripleQuote() {
        var src = "String s = \"\"\"\n a \\\"\"\" b\n \"\"\"; int k;";
        var r = JavaCodeMasker.mask(src);
        assertTrue(r.masked.endsWith("int k;"));
        assertFalse(r.unterminated);
    }

    @Test
    void javadocIsRecordedAsComment() {
        var r = JavaCodeMasker.mask("/** doc */\nclass A {}");
        assertEquals(1, r.comments.size());
        assertEquals(JavaCodeMasker.CommentKind.JAVADOC, r.comments.get(0).kind());
    }

    @Test
    void emptyBlockCommentIsNotJavadoc() {
        var r = JavaCodeMasker.mask("/**/ class A {}");
        assertEquals(JavaCodeMasker.CommentKind.BLOCK, r.comments.get(0).kind());
    }

    @Test
    void markdownDocCommentIsRecognized() {
        var r = JavaCodeMasker.mask("/// # 説明\n/// 2 行目\nclass A {}");
        assertEquals(2, r.markdownDocCount());
    }

    @Test
    void fourSlashesIsPlainLineComment() {
        var r = JavaCodeMasker.mask("//// not doc\nclass A {}");
        assertEquals(0, r.markdownDocCount());
    }

    @Test
    void unterminatedStringIsReported() {
        var r = JavaCodeMasker.mask("var s = \"abc\nint a;");
        assertTrue(r.unterminated);
        assertTrue(r.masked.contains("int a;"));
    }

    @Test
    void findClosingSkipsNested() {
        var text = "a(b(c)d)e";
        assertEquals(7, JavaCodeMasker.findClosing(text, 1));
    }

    @Test
    void findTopLevelChecksBeforeCounting() {
        // ( 自身を探すとき、自分の分を数えてしまわない
        assertEquals(12, JavaCodeMasker.findTopLevel("List<A, B> m(int x)", '(', true));
        assertEquals(-1, JavaCodeMasker.findTopLevel("f(a = b)", '=', false));
    }

    @Test
    void splitTopLevelIgnoresGenericsCommas() {
        var parts = JavaCodeMasker.splitTopLevel("Map<String, Integer> a, int b", ',', true);
        assertEquals(2, parts.size());
        assertEquals("Map<String, Integer> a", parts.get(0));
    }

    @Test
    void arrowDoesNotCloseAngle() {
        var parts = JavaCodeMasker.splitTopLevel("x -> y, z", ',', true);
        assertEquals(2, parts.size());
    }
}
