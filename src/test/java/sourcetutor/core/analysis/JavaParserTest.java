package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.ElementKind;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaParserTest {

    private static CodeElement member(CodeElement type, String name) {
        for (var c : type.children) if (c.name.equals(name)) return c;
        throw new AssertionError(name + " が見つかりません: " + type.children);
    }

    @Test
    void packageAndImports() {
        var s = JavaParser.parse("""
                package a.b.c;

                import java.util.List;
                import java.util.*;
                import static java.lang.Math.max;
                import module java.base;

                class X { }
                """);
        assertEquals("a.b.c", s.packageName);
        assertEquals(1, s.packageLine);
        assertEquals(3, s.imports.get(0).line());
        assertEquals(4, s.imports.size());
        assertEquals("java.util.List", s.imports.get(0).name());
        assertTrue(s.imports.get(1).wildcard());
        assertEquals("java.util", s.imports.get(1).name());
        assertTrue(s.imports.get(2).isStatic());
        assertTrue(s.imports.get(3).module());
    }

    @Test
    void classWithMembersAndLines() {
        var s = JavaParser.parse("""
                package p;

                public class Foo extends Bar implements A, B<String> {
                    private int count;
                    public Foo() { }
                    public int getCount() {
                        return count;
                    }
                }
                """);
        var foo = s.types.get(0);
        assertEquals(ElementKind.CLASS, foo.kind);
        assertEquals("Foo", foo.name);
        assertEquals(List.of("Bar", "A", "B<String>"), foo.baseTypes);
        assertEquals(3, foo.startLine);
        assertEquals(9, foo.endLine);
        assertEquals(ElementKind.FIELD, member(foo, "count").kind);
        assertEquals(ElementKind.CONSTRUCTOR, member(foo, "Foo").kind);
        var get = member(foo, "getCount");
        assertEquals(ElementKind.METHOD, get.kind);
        assertEquals(6, get.startLine);
        assertEquals(8, get.endLine);
    }

    @Test
    void modifiersAreCollected() {
        var s = JavaParser.parse("public abstract sealed class S permits A, B { protected static final int X = 1; }");
        var t = s.types.get(0);
        assertTrue(t.hasModifier("abstract"));
        assertTrue(t.hasModifier("sealed"));
        assertEquals(List.of("A", "B"), t.baseTypes);
        assertTrue(member(t, "X").hasModifier("static"));
    }

    @Test
    void nonSealedModifier() {
        var s = JavaParser.parse("non-sealed class N extends S { }");
        assertTrue(s.types.get(0).hasModifier("non-sealed"));
    }

    @Test
    void recordWithComponentsAndCompactConstructor() {
        var s = JavaParser.parse("""
                public record Point(int x, int y) implements Comparable<Point> {
                    public Point {
                        if (x < 0) throw new IllegalArgumentException();
                    }
                    public int compareTo(Point o) { return 0; }
                }
                """);
        var r = s.types.get(0);
        assertEquals(ElementKind.RECORD, r.kind);
        assertEquals("Point", r.name);
        var comps = r.children.stream().filter(c -> c.kind == ElementKind.RECORD_COMPONENT).map(c -> c.name).toList();
        assertEquals(List.of("x", "y"), comps);
        assertTrue(r.children.stream().anyMatch(c -> c.kind == ElementKind.CONSTRUCTOR));
        assertEquals(List.of("Comparable<Point>"), r.baseTypes);
    }

    @Test
    void recordAsIdentifierIsNotAType() {
        var s = JavaParser.parse("class A { void f() { var record = 1; } int record; }");
        assertEquals(1, s.types.size());
        assertEquals(ElementKind.FIELD, member(s.types.get(0), "record").kind);
    }

    @Test
    void enumConstantsWithArgumentsAndBodies() {
        var s = JavaParser.parse("""
                enum Op {
                    PLUS("+") { int apply(int a, int b) { return a + b; } },
                    MINUS("-") { int apply(int a, int b) { return a - b; } };
                    private final String sym;
                    Op(String s) { sym = s; }
                    abstract int apply(int a, int b);
                }
                """);
        var e = s.types.get(0);
        assertEquals(ElementKind.ENUM, e.kind);
        var constants = e.children.stream().filter(c -> c.kind == ElementKind.ENUM_CONSTANT).map(c -> c.name).toList();
        assertEquals(List.of("PLUS", "MINUS"), constants);
        assertEquals(ElementKind.FIELD, member(e, "sym").kind);
        assertEquals(ElementKind.CONSTRUCTOR, member(e, "Op").kind);
        assertEquals(ElementKind.METHOD, member(e, "apply").kind);
    }

    @Test
    void simpleEnumWithoutSemicolon() {
        var s = JavaParser.parse("public enum Status { DRAFT, APPROVED, REJECTED }");
        assertEquals(3, s.types.get(0).children.size());
    }

    @Test
    void interfaceWithDefaultAndAbstractMethods() {
        var s = JavaParser.parse("""
                public interface Repo<T> {
                    T find(int id);
                    default boolean exists(int id) { return find(id) != null; }
                    static Repo<String> empty() { return id -> null; }
                }
                """);
        var i = s.types.get(0);
        assertEquals(ElementKind.INTERFACE, i.kind);
        assertEquals(ElementKind.METHOD, member(i, "find").kind);
        assertTrue(member(i, "exists").hasModifier("default"));
        assertEquals(ElementKind.METHOD, member(i, "empty").kind);
    }

    @Test
    void annotationTypeDeclaration() {
        var s = JavaParser.parse("public @interface Marker { String value() default \"x\"; int count() default 1; }");
        var a = s.types.get(0);
        assertEquals(ElementKind.ANNOTATION_TYPE, a.kind);
        assertEquals("Marker", a.name);
        assertEquals(2, a.children.size());
    }

    @Test
    void annotationsOnMembersAreCollectedAndStripped() {
        var s = JavaParser.parse("""
                class T {
                    @Override
                    public String toString() { return ""; }
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    void raw() { }
                    @Test void works() { }
                }
                """);
        var t = s.types.get(0);
        assertEquals(List.of("@Override"), member(t, "toString").annotations);
        assertEquals(List.of("@SuppressWarnings"), member(t, "raw").annotations);
        assertEquals(List.of("@Test"), member(t, "works").annotations);
    }

    @Test
    void lambdaFieldInitializerIsAField() {
        var s = JavaParser.parse("""
                class L {
                    private final Runnable task = () -> {
                        System.out.println("{");
                    };
                    int after;
                }
                """);
        var l = s.types.get(0);
        assertEquals(ElementKind.FIELD, member(l, "task").kind);
        assertEquals(ElementKind.FIELD, member(l, "after").kind);
        assertEquals(2, l.children.size());
    }

    @Test
    void anonymousClassInFieldIsNotAMember() {
        var s = JavaParser.parse("""
                class W {
                    private final Comparable<String> c = new Comparable<>() {
                        public int compareTo(String o) { return 0; }
                    };
                    void m() { }
                }
                """);
        var w = s.types.get(0);
        assertEquals(2, w.children.size());
        assertEquals(ElementKind.METHOD, member(w, "m").kind);
    }

    @Test
    void arrayInitializerField() {
        var s = JavaParser.parse("class A { static final String[] NAMES = {\"a\", \"b\"}; int x; }");
        assertEquals(2, s.types.get(0).children.size());
    }

    @Test
    void multipleDeclaratorsInOneField() {
        var s = JavaParser.parse("class A { int a = 1, b, c = 3; }");
        var names = s.types.get(0).children.stream().map(c -> c.name).toList();
        assertEquals(List.of("a", "b", "c"), names);
    }

    @Test
    void genericMethodName() {
        var s = JavaParser.parse("class G { public static <T extends Comparable<T>> List<T> sort(List<T> xs) { return xs; } }");
        var m = member(s.types.get(0), "sort");
        assertEquals(ElementKind.METHOD, m.kind);
        assertTrue(m.hasModifier("static"));
    }

    @Test
    void nestedTypes() {
        var s = JavaParser.parse("""
                public class Outer {
                    public static final class Inner {
                        int v;
                    }
                    private record Pair(String a, String b) { }
                    interface Callback { void call(); }
                }
                """);
        var outer = s.types.get(0);
        assertEquals(3, outer.children.stream().filter(c -> c.kind.isType()).count());
        assertEquals(4, s.allTypes().size());
        assertEquals(1, member(outer, "Inner").depth);
    }

    @Test
    void methodBodyControlFlowIsNotMembers() {
        var s = JavaParser.parse("""
                class C {
                    void run() {
                        if (true) { int x = 1; }
                        for (int i = 0; i < 3; i++) { }
                        try { } catch (Exception e) { }
                    }
                }
                """);
        assertEquals(1, s.types.get(0).children.size());
    }

    @Test
    void staticAndInstanceInitializers() {
        var s = JavaParser.parse("class I { static { init(); } { x = 1; } int x; }");
        var kinds = s.types.get(0).children.stream().map(c -> c.kind).toList();
        assertEquals(List.of(ElementKind.INITIALIZER, ElementKind.INITIALIZER, ElementKind.FIELD), kinds);
        assertEquals("static", s.types.get(0).children.get(0).modifiers);
    }

    @Test
    void javadocFirstSentenceJapanese() {
        var s = JavaParser.parse("""
                /**
                 * 注文を扱う。
                 * 2 文目は捨てる。
                 */
                class O { }
                """);
        assertEquals("注文を扱う。", s.types.get(0).docComment);
    }

    @Test
    void javadocInlineTagsAreUnwrapped() {
        var s = JavaParser.parse("class A {\n /** {@code List} を返す。 {@link Foo#bar 説明} も。 */\n java.util.List<String> m() { return null; } }");
        assertEquals("List を返す。", member(s.types.get(0), "m").docComment);
    }

    @Test
    void javadocEnglishSentence() {
        assertEquals("Returns the value.", JavaParser.firstSentence(" * Returns the value. More text.\n * @return x"));
    }

    @Test
    void javadocStopsAtTags() {
        assertNull(JavaParser.firstSentence(" * @param x the x"));
    }

    @Test
    void markdownDocComment() {
        var s = JavaParser.parse("/// 説明の 1 行目。\n/// 続き\nclass M { }");
        assertEquals("説明の 1 行目。", s.types.get(0).docComment);
        assertEquals(1, s.markdownDocCount > 0 ? 1 : 0);
    }

    @Test
    void docBelongsToTheRightMember() {
        var s = JavaParser.parse("""
                class D {
                    /** a の説明。 */
                    int a;
                    int b;
                }
                """);
        assertNotNull(member(s.types.get(0), "a").docComment);
        assertNull(member(s.types.get(0), "b").docComment);
    }

    @Test
    void mainMethodDetected() {
        assertTrue(JavaParser.parse("class P { public static void main(String[] args) { } }").hasMain);
        assertTrue(JavaParser.parse("class P { public static void main(String... a) { } }").hasMain);
        assertFalse(JavaParser.parse("class P { void mainly() { } }").hasMain);
    }

    @Test
    void compactSourceFile() {
        var s = JavaParser.parse("void main() {\n    IO.println(\"hi\");\n}\n");
        assertTrue(s.compactSourceFile);
        assertTrue(s.hasMain);
    }

    @Test
    void stringsContainingBracesDoNotBreakStructure() {
        var s = JavaParser.parse("class S { String a = \"}{\"; char b = '}'; void m() { var t = \"\"\"\n } } }\n\"\"\"; } int c; }");
        assertEquals(List.of("a", "b", "m", "c"), s.types.get(0).children.stream().map(x -> x.name).toList());
    }

    @Test
    void referencedNamesCollectUpperCaseWords() {
        var s = JavaParser.parse("class R { OrderService s; void f() { Order o = Factory.make(); } }");
        assertTrue(s.referencedNames.containsAll(List.of("OrderService", "Order", "Factory")));
        assertFalse(s.referencedNames.contains("make"));
    }

    @Test
    void namesInCommentsAreNotReferenced() {
        var s = JavaParser.parse("class R { // Hidden\n /* Secret */ String t = \"Ghost\"; }");
        assertFalse(s.referencedNames.contains("Hidden"));
        assertFalse(s.referencedNames.contains("Secret"));
        assertFalse(s.referencedNames.contains("Ghost"));
    }

    @Test
    void reservedKeywordsAreCollected() {
        var s = JavaParser.parse("public class K { private static final int X = 0; void f() { for (;;) { break; } } }");
        assertTrue(s.keywords.containsAll(List.of("public", "class", "private", "static", "final", "int", "void", "for", "break")));
    }

    @Test
    void unbalancedBraceProducesWarningNotCrash() {
        var s = JavaParser.parse("class Broken { void m() { ");
        assertFalse(s.warnings.isEmpty());
        assertEquals("Broken", s.types.get(0).name);
    }

    @Test
    void reviewedKeywordsCoverJls() {
        assertEquals(51, JavaParser.RESERVED_KEYWORDS.size());
        assertEquals(17, JavaParser.CONTEXTUAL_KEYWORDS.size());
        assertEquals(68, JavaParser.REVIEWED_KEYWORDS.size());
        assertEquals(38, JavaParser.OPERATORS.size());
        assertEquals(12, JavaParser.SEPARATORS.size());
    }

    @Test
    void hasTopLevelAssignmentIgnoresComparison() {
        assertFalse(JavaParser.hasTopLevelAssignment("boolean f(int a)"));
        assertTrue(JavaParser.hasTopLevelAssignment("int a = 1"));
        assertFalse(JavaParser.hasTopLevelAssignment("x == y"));
        assertFalse(JavaParser.hasTopLevelAssignment("f(a = 1)"));
    }

    @Test
    void stripAnnotationsKeepsAtInterface() {
        assertTrue(JavaParser.stripAnnotations("public @interface X", null).contains("@interface"));
        assertFalse(JavaParser.stripAnnotations("@Deprecated(since = \"9\") public void f()", null).contains("Deprecated"));
    }

    @Test
    void moduleInfoIsNotATypeButKeywordsAreFound() {
        var s = JavaParser.parse("module a.b {\n    requires java.sql;\n    exports a.b.api;\n}\n", "module-info.java");
        assertTrue(s.types.isEmpty());
        assertTrue(s.keywords.contains("module"));
        assertTrue(s.keywords.contains("requires"));
        assertTrue(s.keywords.contains("exports"));
    }
}
