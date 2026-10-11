package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import sourcetutor.core.models.JavaFeature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaFeatureDetectorTest {

    private static boolean has(String code, JavaFeature f) {
        return JavaParser.parse(code).features.containsKey(f);
    }

    @Test
    void record() {
        assertTrue(has("record P(int x) { }", JavaFeature.RECORD));
    }

    @Test
    void sealed() {
        assertTrue(has("sealed interface S permits A { }", JavaFeature.SEALED));
        assertFalse(has("interface S { }", JavaFeature.SEALED));
    }

    @Test
    void textBlockWithLine() {
        var s = JavaParser.parse("class T {\n  String q = \"\"\"\n   x\n   \"\"\";\n}");
        assertEquals(2, s.features.get(JavaFeature.TEXT_BLOCK));
    }

    @Test
    void switchExpressionArrow() {
        assertTrue(has("class A { int f(int x) { return switch (x) { case 1 -> 10; default -> 0; }; } }", JavaFeature.SWITCH_EXPRESSION));
    }

    @Test
    void classicSwitchIsNotSwitchExpression() {
        assertFalse(has("class A { void f(int x) { switch (x) { case 1: break; default: break; } } }", JavaFeature.SWITCH_EXPRESSION));
    }

    @Test
    void lambdaIsNotSwitchArrow() {
        var s = JavaParser.parse("class A { Runnable r = () -> { }; int f(int x) { return switch (x) {\n case 1 -> 2;\n default -> 3; }; } }");
        assertTrue(s.features.containsKey(JavaFeature.LAMBDA));
        assertTrue(s.features.containsKey(JavaFeature.SWITCH_EXPRESSION));
    }

    @Test
    void switchOnlyIsNotLambda() {
        assertFalse(has("class A { int f(int x) { return switch (x) {\n case 1 -> 2;\n default -> 3;\n }; } }", JavaFeature.LAMBDA));
    }

    @Test
    void yieldInSwitch() {
        assertTrue(has("class A { int f(int x) { return switch (x) { default -> { yield 1; } }; } }", JavaFeature.YIELD));
    }

    @Test
    void varDeclaration() {
        assertTrue(has("class A { void f() { var list = new java.util.ArrayList<String>(); } }", JavaFeature.VAR));
        assertTrue(has("class A { void f(java.util.List<String> xs) { for (var x : xs) { } } }", JavaFeature.VAR));
    }

    @Test
    void varInStringIsIgnored() {
        assertFalse(has("class A { String s = \"var x = 1\"; }", JavaFeature.VAR));
    }

    @Test
    void patternInstanceof() {
        assertTrue(has("class A { void f(Object o) { if (o instanceof String s) { } } }", JavaFeature.PATTERN_INSTANCEOF));
        assertFalse(has("class A { void f(Object o) { if (o instanceof String) { } } }", JavaFeature.PATTERN_INSTANCEOF));
    }

    @Test
    void recordPattern() {
        assertTrue(has("class A { void f(Object o) { if (o instanceof Point(int x, int y)) { } } }", JavaFeature.RECORD_PATTERN));
    }

    @Test
    void switchPattern() {
        assertTrue(has("class A { String f(Object o) { return switch (o) { case String s -> s; case null -> \"\"; default -> \"?\"; }; } }", JavaFeature.SWITCH_PATTERN));
    }

    @Test
    void unnamedVariable() {
        assertTrue(has("class A { void f() { try { } catch (Exception _) { } } }", JavaFeature.UNNAMED_VARIABLE));
        assertTrue(has("class A { java.util.function.BiFunction<Integer,Integer,Integer> g = (_, b) -> b; }", JavaFeature.UNNAMED_VARIABLE));
        assertFalse(has("class A { int MAX_VALUE = 1; }", JavaFeature.UNNAMED_VARIABLE));
    }

    @Test
    void methodReference() {
        assertTrue(has("class A { void f(java.util.List<String> xs) { xs.forEach(System.out::println); } }", JavaFeature.METHOD_REFERENCE));
    }

    @Test
    void genericsAndDiamond() {
        var s = JavaParser.parse("class A { java.util.List<String> xs = new java.util.ArrayList<>(); }");
        assertTrue(s.features.containsKey(JavaFeature.GENERICS));
        assertTrue(s.features.containsKey(JavaFeature.DIAMOND));
    }

    @Test
    void comparisonIsNotGenerics() {
        assertFalse(has("class A { boolean f(int a, int b) { return a < b; } }", JavaFeature.GENERICS));
    }

    @Test
    void tryWithResourcesAndMultiCatch() {
        var s = JavaParser.parse("class A { void f() throws Exception { try (var in = open()) { } catch (IllegalStateException | IllegalArgumentException e) { } } }");
        assertTrue(s.features.containsKey(JavaFeature.TRY_WITH_RESOURCES));
        assertTrue(s.features.containsKey(JavaFeature.MULTI_CATCH));
        assertTrue(s.features.containsKey(JavaFeature.EXCEPTION_HANDLING));
    }

    @Test
    void enhancedForWithoutVar() {
        assertTrue(has("class A { void f(java.util.List<String> xs) { for (String x : xs) { } } }", JavaFeature.ENHANCED_FOR));
        assertFalse(has("class A { void f() { for (int i = 0; i < 3; i++) { } } }", JavaFeature.ENHANCED_FOR));
    }

    @Test
    void streamAndOptional() {
        var s = JavaParser.parse("class A { Object f(java.util.List<String> xs) { return xs.stream().filter(x -> true).findFirst(); } java.util.Optional<String> o() { return Optional.empty(); } }");
        assertTrue(s.features.containsKey(JavaFeature.STREAM));
        assertTrue(s.features.containsKey(JavaFeature.OPTIONAL));
    }

    @Test
    void anonymousClass() {
        assertTrue(has("class A { Runnable r = new Runnable() { public void run() { } }; }", JavaFeature.ANONYMOUS_CLASS));
        assertFalse(has("class A { int[] a = new int[] {1, 2}; }", JavaFeature.ANONYMOUS_CLASS));
    }

    @Test
    void nestedTypeAndDefaultMethod() {
        var s = JavaParser.parse("interface I { default void d() { } class Inner { } }");
        assertTrue(s.features.containsKey(JavaFeature.NESTED_TYPE));
        assertTrue(s.features.containsKey(JavaFeature.DEFAULT_METHOD));
    }

    @Test
    void varargsAndStaticImport() {
        var s = JavaParser.parse("import static java.util.Objects.requireNonNull;\nclass A { void f(String... args) { } }");
        assertTrue(s.features.containsKey(JavaFeature.VARARGS));
        assertTrue(s.features.containsKey(JavaFeature.STATIC_IMPORT));
    }

    @Test
    void swingWorkerAndSynchronized() {
        var s = JavaParser.parse("class A { synchronized void f() { new SwingWorker<Void, Void>() { protected Void doInBackground() { return null; } }; } }");
        assertTrue(s.features.containsKey(JavaFeature.SWING_WORKER));
        assertTrue(s.features.containsKey(JavaFeature.SYNCHRONIZED));
    }

    @Test
    void newerApis() {
        var s = JavaParser.parse("class A { void f(java.util.List<String> xs) { xs.getFirst(); Thread.ofVirtual(); String t = \"a\".repeat(2); java.net.http.HttpClient c = HttpClient.newHttpClient(); } }");
        assertTrue(s.features.containsKey(JavaFeature.SEQUENCED_COLLECTION));
        assertTrue(s.features.containsKey(JavaFeature.VIRTUAL_THREAD));
        assertTrue(s.features.containsKey(JavaFeature.STRING_FORMATTED));
        assertTrue(s.features.containsKey(JavaFeature.HTTP_CLIENT));
    }

    @Test
    void moduleImportAndMarkdownDoc() {
        var s = JavaParser.parse("import module java.base;\n/// 説明\nclass A { }");
        assertTrue(s.features.containsKey(JavaFeature.MODULE_IMPORT));
        assertTrue(s.features.containsKey(JavaFeature.MARKDOWN_DOC));
    }

    @Test
    void featuresAreOrderedByLine() {
        var s = JavaParser.parse("class A {\n void f() {\n  var x = 1;\n }\n Runnable r = () -> { };\n}");
        var keys = s.features.keySet().stream().toList();
        assertTrue(keys.indexOf(JavaFeature.VAR) < keys.indexOf(JavaFeature.LAMBDA));
    }

    @Test
    void contextualKeywords() {
        var s = JavaParser.parse("sealed interface S permits R { }\nrecord R(int a) implements S { }\nclass U { int f(Object o) { var v = 1; return switch (o) { case R r when r.a() > 0 -> 1; default -> 0; }; } }");
        assertTrue(s.keywords.containsAll(java.util.List.of("sealed", "permits", "record", "var", "when")));
    }

    @Test
    void operatorsExcludeGenericAngles() {
        var s = JavaParser.parse("class A { java.util.Map<String, java.util.List<Integer>> m; }");
        assertFalse(s.operators.contains(">>"));
        assertFalse(s.operators.contains("<"));
    }

    @Test
    void operatorsFound() {
        var s = JavaParser.parse("class A { int f(int a) { a += 1; return a >>> 2 == 0 && a != 3 ? a : -a; } }");
        assertTrue(s.operators.containsAll(java.util.List.of("+=", ">>>", "==", "&&", "!=", "?", ":", "-")));
    }

    @Test
    void decimalPointIsNotSeparator() {
        var s = JavaParser.parse("class A { double d = 1.5; }");
        assertFalse(s.operators.contains("."));
    }

    @Test
    void blankGenericsKeepsLength() {
        var text = "List<String> a = new ArrayList<>();";
        assertEquals(text.length(), JavaFeatureDetector.blankGenerics(text).length());
        assertFalse(JavaFeatureDetector.blankGenerics(text).contains("<"));
    }
}
