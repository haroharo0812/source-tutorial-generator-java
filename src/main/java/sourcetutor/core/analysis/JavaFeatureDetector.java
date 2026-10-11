package sourcetutor.core.analysis;

import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.JavaSyntax;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * マスク後の本文と構造から、使っている Java の書き方・文脈キーワード・演算子を見つける。
 *
 * 文字列とコメントは空白になっているので、"record" という文字列や // var のようなコメントには反応しない。
 */
public final class JavaFeatureDetector {
    private JavaFeatureDetector() { }

    /**
     * 探し方 1 件。literal（必ず含まれる文字列）を indexOf で先に探し、その位置から pattern を当てる。
     * 正規表現を本文の全位置で試すと遅い（13 万行で数十秒かかった）ので、文字列検索で候補を絞ってから当てる。
     *
     * @param literal  必ず含まれる文字列（pattern はこの位置から始まる）
     * @param pattern  literal の位置で lookingAt する正規表現
     * @param boundary literal の直前が識別子の文字でないことを求める（\b の代わり）
     */
    record Anchored(String literal, Pattern pattern, boolean boundary) {
        static Anchored of(String literal, String regex) {
            return new Anchored(literal, Pattern.compile(regex), Character.isJavaIdentifierStart(literal.charAt(0)));
        }

        /** 最初に当たった位置（無ければ -1）。 */
        int find(String text) {
            var m = pattern.matcher(text);
            int from = 0;
            while (true) {
                int idx = text.indexOf(literal, from);
                if (idx < 0) return -1;
                from = idx + 1;
                if (boundary && idx > 0 && Character.isJavaIdentifierPart(text.charAt(idx - 1))) continue;
                m.region(idx, text.length());
                if (m.lookingAt()) return idx;
            }
        }
    }

    private static final Anchored YIELD = Anchored.of("yield", "yield\\s+(?![=.(\\[])\\S");
    private static final Anchored VAR = Anchored.of("var", "var\\s+[A-Za-z_$][\\w$]*\\s*[=:]");
    private static final Anchored PATTERN_INSTANCEOF = Anchored.of("instanceof", "instanceof\\s+(?:final\\s+)?[A-Z][\\w.$]*(?:<[^<>;]*>)?\\s+[a-z_$][\\w$]*");
    private static final Anchored RECORD_PATTERN_A = Anchored.of("instanceof", "instanceof\\s+[A-Z][\\w.$]*(?:<[^<>;]*>)?\\s*\\(");
    private static final Anchored RECORD_PATTERN_B = Anchored.of("case", "case\\s+[A-Z][\\w.$]*(?:<[^<>;]*>)?\\s*\\(");
    private static final Anchored SWITCH_PATTERN = Anchored.of("case", "case\\s+(?:(?:final\\s+)?[A-Z][\\w.$]*(?:<[^<>;]*>)?\\s+[a-z_$][\\w$]*\\s*(?:->|:|when\\b)|null\\b)");
    private static final Anchored WHEN = Anchored.of("when", "when\\b");
    private static final Anchored METHOD_REF = Anchored.of("::", "::\\s*(?:new\\b|[A-Za-z_$])");
    private static final Anchored DIAMOND = Anchored.of("<>", "<>\\s*\\(");
    private static final Anchored ANNOTATION = Anchored.of("@", "@(?!interface\\b)[A-Z][\\w$]*");
    private static final Anchored TRY_RESOURCES = Anchored.of("try", "try\\s*\\(");
    private static final Anchored MULTI_CATCH = Anchored.of("catch", "catch\\s*\\([^)]*\\|");
    private static final Anchored ENHANCED_FOR = Anchored.of("for", "for\\s*\\(\\s*(?:final\\s+)?[\\w.$<>\\[\\], ?]{1,120}?\\s+[\\w$]+\\s*:(?!:)");
    private static final Anchored STREAM_A = Anchored.of(".stream()", "\\.stream\\(\\)");
    private static final Anchored STREAM_B = Anchored.of("Stream.of(", "Stream\\.of\\(");
    private static final Anchored STREAM_C = Anchored.of("Collectors.", "Collectors\\.");
    private static final Anchored OPTIONAL = Anchored.of("Optional", "Optional(?:<|\\.)");
    private static final Anchored ANONYMOUS = Anchored.of("new", "new\\s+[A-Z][\\w.$]*(?:<[^;{}]{0,200}?>)?\\s*\\([^;{}]{0,400}\\)\\s*\\{");
    private static final Anchored VARARGS = Anchored.of("...", "\\.\\.\\.\\s+[\\w$]+");
    private static final Anchored TRY = Anchored.of("try", "try\\s*[{(]");
    private static final Anchored CATCH = Anchored.of("catch", "catch\\s*\\(");
    private static final Anchored THROW = Anchored.of("throw", "throw\\s+");
    private static final Anchored SYNCHRONIZED = Anchored.of("synchronized", "synchronized\\b");
    private static final Anchored SWING_WORKER = Anchored.of("SwingWorker", "SwingWorker\\b");
    private static final Anchored HTTP_CLIENT = Anchored.of("HttpClient", "HttpClient\\b");
    private static final Anchored SEQUENCED = Anchored.of(".get", "\\.(?:getFirst|getLast)\\(\\)");
    private static final Anchored REVERSED = Anchored.of(".reversed()", "\\.reversed\\(\\)");
    private static final Anchored VIRTUAL_A = Anchored.of("Thread.ofVirtual", "Thread\\.ofVirtual");
    private static final Anchored VIRTUAL_B = Anchored.of("newVirtualThreadPerTaskExecutor", "newVirtualThreadPerTaskExecutor");
    private static final Anchored GATHER_A = Anchored.of(".gather(", "\\.gather\\(");
    private static final Anchored GATHER_B = Anchored.of("Gatherers.", "Gatherers\\.");
    private static final Anchored FOREIGN_A = Anchored.of("Arena.", "Arena\\.");
    private static final Anchored FOREIGN_B = Anchored.of("MemorySegment", "MemorySegment\\b");
    private static final Anchored STRING_A = Anchored.of(".formatted(", "\\.formatted\\(");
    private static final Anchored STRING_B = Anchored.of(".isBlank()", "\\.isBlank\\(\\)");
    private static final Anchored STRING_C = Anchored.of(".strip()", "\\.strip\\(\\)");
    private static final Anchored STRING_D = Anchored.of(".repeat(", "\\.repeat\\(");

    /** 見つけたものを syntax に書き込む。 */
    public static void detect(JavaSyntax syntax, String masked, String source) {
        var lines = new LineIndex(masked);
        var types = syntax.allTypes();
        var all = syntax.flatten();

        for (var t : types) {
            if (t.kind == ElementKind.RECORD) mark(syntax, JavaFeature.RECORD, t.startLine);
            if (t.kind == ElementKind.ENUM) mark(syntax, JavaFeature.ENUM_DECL, t.startLine);
            if (t.kind == ElementKind.INTERFACE) mark(syntax, JavaFeature.INTERFACE_DECL, t.startLine);
            if (t.hasModifier("sealed") || t.hasModifier("non-sealed")) mark(syntax, JavaFeature.SEALED, t.startLine);
            for (var c : t.children) {
                if (c.kind.isType()) mark(syntax, JavaFeature.NESTED_TYPE, c.startLine);
                if (t.kind == ElementKind.INTERFACE && c.kind == ElementKind.METHOD && c.hasModifier("default")) {
                    mark(syntax, JavaFeature.DEFAULT_METHOD, c.startLine);
                }
            }
        }
        for (var e : all) {
            if (!e.annotations.isEmpty()) {
                mark(syntax, JavaFeature.ANNOTATION_USE, e.startLine);
                break;
            }
        }
        if (syntax.textBlockCount > 0) {
            int idx = source.indexOf("\"\"\"");
            mark(syntax, JavaFeature.TEXT_BLOCK, idx < 0 ? 1 : lines.lineOf(idx));
        }
        if (syntax.markdownDocCount > 0) {
            var m = Pattern.compile("(?m)^\\s*///(?!/)").matcher(source);
            mark(syntax, JavaFeature.MARKDOWN_DOC, m.find() ? lines.lineOf(m.start()) : 1);
        }
        for (var imp : syntax.imports) {
            if (imp.module()) mark(syntax, JavaFeature.MODULE_IMPORT, imp.line());
            if (imp.isStatic()) mark(syntax, JavaFeature.STATIC_IMPORT, imp.line());
            if (imp.name().startsWith("java.lang.foreign")) mark(syntax, JavaFeature.FOREIGN_MEMORY, imp.line());
        }
        if (syntax.compactSourceFile) mark(syntax, JavaFeature.COMPACT_SOURCE, 1);

        find(syntax, lines, masked, JavaFeature.YIELD, YIELD);
        find(syntax, lines, masked, JavaFeature.VAR, VAR);
        find(syntax, lines, masked, JavaFeature.PATTERN_INSTANCEOF, PATTERN_INSTANCEOF);
        find(syntax, lines, masked, JavaFeature.RECORD_PATTERN, RECORD_PATTERN_A, RECORD_PATTERN_B);
        find(syntax, lines, masked, JavaFeature.SWITCH_PATTERN, SWITCH_PATTERN);
        find(syntax, lines, masked, JavaFeature.METHOD_REFERENCE, METHOD_REF);
        find(syntax, lines, masked, JavaFeature.DIAMOND, DIAMOND);
        find(syntax, lines, masked, JavaFeature.TRY_WITH_RESOURCES, TRY_RESOURCES);
        find(syntax, lines, masked, JavaFeature.MULTI_CATCH, MULTI_CATCH);
        find(syntax, lines, masked, JavaFeature.ENHANCED_FOR, ENHANCED_FOR);
        find(syntax, lines, masked, JavaFeature.STREAM, STREAM_A, STREAM_B, STREAM_C);
        find(syntax, lines, masked, JavaFeature.OPTIONAL, OPTIONAL);
        find(syntax, lines, masked, JavaFeature.ANONYMOUS_CLASS, ANONYMOUS);
        find(syntax, lines, masked, JavaFeature.VARARGS, VARARGS);
        find(syntax, lines, masked, JavaFeature.EXCEPTION_HANDLING, TRY, CATCH, THROW);
        find(syntax, lines, masked, JavaFeature.SYNCHRONIZED, SYNCHRONIZED);
        find(syntax, lines, masked, JavaFeature.SWING_WORKER, SWING_WORKER);
        find(syntax, lines, masked, JavaFeature.HTTP_CLIENT, HTTP_CLIENT);
        find(syntax, lines, masked, JavaFeature.SEQUENCED_COLLECTION, SEQUENCED, REVERSED);
        find(syntax, lines, masked, JavaFeature.VIRTUAL_THREAD, VIRTUAL_A, VIRTUAL_B);
        find(syntax, lines, masked, JavaFeature.STREAM_GATHERER, GATHER_A, GATHER_B);
        find(syntax, lines, masked, JavaFeature.FOREIGN_MEMORY, FOREIGN_A, FOREIGN_B);
        find(syntax, lines, masked, JavaFeature.STRING_FORMATTED, STRING_A, STRING_B, STRING_C, STRING_D);
        if (!syntax.features.containsKey(JavaFeature.ANNOTATION_USE)) find(syntax, lines, masked, JavaFeature.ANNOTATION_USE, ANNOTATION);
        findGenerics(syntax, lines, masked);
        findUnnamed(syntax, lines, masked);

        // -> は switch の矢印とラムダ式の両方に使う。行頭が case / default のものは switch、それ以外をラムダ式とみなす
        int from = 0;
        while (true) {
            int idx = masked.indexOf("->", from);
            if (idx < 0) break;
            from = idx + 2;
            // 文の始まり（直前の ; { } 改行）から矢印までを見る。case / default で始まり、途中に別の -> が無ければ switch の矢印
            int segStart = idx - 1;
            while (segStart >= 0 && "\n;{}".indexOf(masked.charAt(segStart)) < 0) segStart--;
            var head = masked.substring(segStart + 1, idx).strip();
            boolean caseArrow = (head.startsWith("case ") || head.startsWith("case\t") || head.equals("default") || head.startsWith("default "))
                    && !head.contains("->");
            if (caseArrow) mark(syntax, JavaFeature.SWITCH_EXPRESSION, lines.lineOf(idx));
            else mark(syntax, JavaFeature.LAMBDA, lines.lineOf(idx));
            if (syntax.features.containsKey(JavaFeature.SWITCH_EXPRESSION) && syntax.features.containsKey(JavaFeature.LAMBDA)) break;
        }

        detectContextualKeywords(syntax, masked);
        detectOperators(syntax, masked);

        // 行番号順に並べ直す（解説で上から読めるように）
        var sorted = new ArrayList<>(syntax.features.entrySet());
        sorted.sort(Comparator.comparingInt(e -> e.getValue()));
        syntax.features.clear();
        for (var e : sorted) syntax.features.put(e.getKey(), e.getValue());
    }

    private static void detectContextualKeywords(JavaSyntax syntax, String masked) {
        var f = syntax.features;
        if (f.containsKey(JavaFeature.VAR)) syntax.keywords.add("var");
        if (f.containsKey(JavaFeature.RECORD)) syntax.keywords.add("record");
        if (f.containsKey(JavaFeature.YIELD)) syntax.keywords.add("yield");
        if (f.containsKey(JavaFeature.SEALED)) {
            for (var t : syntax.allTypes()) {
                if (t.hasModifier("sealed")) syntax.keywords.add("sealed");
                if (t.hasModifier("non-sealed")) syntax.keywords.add("non-sealed");
                if (t.signature.contains(" permits ")) syntax.keywords.add("permits");
            }
        }
        if (syntax.features.containsKey(JavaFeature.SWITCH_PATTERN) && WHEN.find(masked) >= 0) syntax.keywords.add("when");
        if (f.containsKey(JavaFeature.MODULE_IMPORT)) syntax.keywords.add("module");
        if (f.containsKey(JavaFeature.UNNAMED_VARIABLE)) syntax.keywords.add("_");
        else syntax.keywords.remove("_");
        // module-info.java の中の語（module / requires / exports …）
        var mi = Pattern.compile("(?m)^\\s*(open\\s+)?module\\s+[\\w.]+\\s*\\{").matcher(masked);
        if (mi.find()) {
            syntax.keywords.add("module");
            if (mi.group(1) != null) syntax.keywords.add("open");
            for (var word : List.of("requires", "exports", "opens", "uses", "provides", "transitive", "to", "with")) {
                if (Pattern.compile("(?m)^\\s*" + word + "\\b|\\b" + word + "\\s+[\\w.]+").matcher(masked.substring(mi.end())).find()) {
                    syntax.keywords.add(word);
                }
            }
        }
    }

    /** 先頭の文字 → その文字で始まる演算子・区切り子（長い順）。 */
    private static final String[][] TOKENS_BY_CHAR = new String[128][];

    static {
        var all = new ArrayList<String>();
        all.addAll(JavaParser.OPERATORS);
        all.addAll(JavaParser.SEPARATORS);
        all.sort(Comparator.comparingInt(String::length).reversed());
        for (char c = 0; c < 128; c++) {
            final char ch = c;
            var list = all.stream().filter(t -> t.charAt(0) == ch).toList();
            if (!list.isEmpty()) TOKENS_BY_CHAR[c] = list.toArray(new String[0]);
        }
    }

    /** 演算子・区切り子（長いものから順に当てる）。型引数の &lt; &gt; は演算子として数えない。 */
    private static void detectOperators(JavaSyntax syntax, String masked) {
        var text = blankGenerics(masked);
        var found = new java.util.HashSet<String>();
        int n = text.length();
        for (int i = 0; i < n; ) {
            char c = text.charAt(i);
            if (c >= 128 || TOKENS_BY_CHAR[c] == null) {
                i++;
                continue;
            }
            String hit = null;
            for (var t : TOKENS_BY_CHAR[c]) {
                if (text.startsWith(t, i)) {
                    hit = t;
                    break;
                }
            }
            if (hit == null) {
                i++;
                continue;
            }
            // 数値の小数点（1.5）は区切り子の . として数えない
            if (!(hit.equals(".") && i > 0 && Character.isDigit(text.charAt(i - 1)) && i + 1 < n && Character.isDigit(text.charAt(i + 1)))) {
                found.add(hit);
            }
            i += hit.length();
        }
        // JLS の並び順で残す
        for (var op : JavaParser.OPERATORS) if (found.contains(op)) syntax.operators.add(op);
        for (var sep : JavaParser.SEPARATORS) if (found.contains(sep)) syntax.operators.add(sep);
    }

    private static final Pattern MODULE_DECL = Pattern.compile("(?m)^\\s*(open\\s+)?module\\s+[\\w.]+\\s*\\{");

    /**
     * 型引数の &lt; &gt;（List&lt;String&gt; や new ArrayList&lt;&gt;()）を空白にする。
     * 内側から順に消す（内側を消すと、次の回で外側が「中身が型の名前だけ」になって消える）。
     */
    static String blankGenerics(String text) {
        var buf = text.toCharArray();
        for (int round = 0; round < 6; round++) {
            boolean changed = false;
            for (int i = 1; i < buf.length; i++) {
                if (buf[i] != '<') continue;
                char before = buf[i - 1];
                if (!(Character.isJavaIdentifierPart(before) || before == '.' || Character.isWhitespace(before))) continue;
                int j = i + 1;
                while (j < buf.length && Character.isWhitespace(buf[j])) j++;
                if (j >= buf.length) break;
                if (buf[j] != '>' && !Character.isUpperCase(buf[j]) && buf[j] != '?') continue;
                int k = j;
                while (k < buf.length && (Character.isJavaIdentifierPart(buf[k]) || buf[k] == '.' || buf[k] == ','
                        || buf[k] == '?' || buf[k] == '[' || buf[k] == ']' || Character.isWhitespace(buf[k]))) k++;
                if (k >= buf.length || buf[k] != '>') continue;
                for (int x = i; x <= k; x++) if (buf[x] != '\n' && buf[x] != '\r') buf[x] = ' ';
                changed = true;
                i = k;
            }
            if (!changed) break;
        }
        return new String(buf);
    }

    private static void find(JavaSyntax syntax, LineIndex lines, String masked, JavaFeature feature, Anchored... specs) {
        if (syntax.features.containsKey(feature)) return;
        int best = -1;
        for (var spec : specs) {
            int idx = spec.find(masked);
            if (idx >= 0 && (best < 0 || idx < best)) best = idx;
        }
        if (best >= 0) mark(syntax, feature, lines.lineOf(best));
    }

    /** List&lt;String&gt; のような型引数（&lt; の直前が大文字で始まる名前で、直後が大文字か ?）。 */
    private static void findGenerics(JavaSyntax syntax, LineIndex lines, String masked) {
        int from = 0;
        while (true) {
            int idx = masked.indexOf('<', from);
            if (idx < 0) return;
            from = idx + 1;
            if (idx == 0 || !Character.isJavaIdentifierPart(masked.charAt(idx - 1))) continue;
            int j = idx + 1;
            while (j < masked.length() && masked.charAt(j) == ' ') j++;
            if (j < masked.length() && (Character.isUpperCase(masked.charAt(j)) || masked.charAt(j) == '?')) {
                int k = idx - 1;
                while (k > 0 && Character.isJavaIdentifierPart(masked.charAt(k - 1))) k--;
                if (Character.isUpperCase(masked.charAt(k))) {
                    mark(syntax, JavaFeature.GENERICS, lines.lineOf(idx));
                    return;
                }
            }
        }
    }

    /** 名前なし変数 _（(_, x) -> / catch (Exception _) / case Foo _ ）。 */
    private static void findUnnamed(JavaSyntax syntax, LineIndex lines, String masked) {
        int from = 0;
        while (true) {
            int idx = masked.indexOf('_', from);
            if (idx < 0) return;
            from = idx + 1;
            if (idx > 0 && Character.isJavaIdentifierPart(masked.charAt(idx - 1))) continue;
            if (idx + 1 < masked.length() && Character.isJavaIdentifierPart(masked.charAt(idx + 1))) continue;
            int p = idx - 1;
            while (p >= 0 && Character.isWhitespace(masked.charAt(p))) p--;
            int n = idx + 1;
            while (n < masked.length() && Character.isWhitespace(masked.charAt(n))) n++;
            char prev = p >= 0 ? masked.charAt(p) : ' ';
            char next = n < masked.length() ? masked.charAt(n) : ' ';
            boolean lambdaParam = (prev == '(' || prev == ',') && (next == ',' || next == ')')
                    || masked.startsWith("->", n);
            boolean declared = Character.isJavaIdentifierPart(prev) && (next == ')' || next == '=' || next == ':' || next == ';' || next == ',');
            if (lambdaParam || declared) {
                mark(syntax, JavaFeature.UNNAMED_VARIABLE, lines.lineOf(idx));
                return;
            }
        }
    }

    private static void mark(JavaSyntax syntax, JavaFeature feature, int line) {
        syntax.features.merge(feature, line, Math::min);
    }

    /** 位置 → 行番号。 */
    static final class LineIndex {
        private final int[] starts;

        LineIndex(String text) {
            var list = new ArrayList<Integer>();
            list.add(0);
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') list.add(i + 1);
            starts = list.stream().mapToInt(Integer::intValue).toArray();
        }

        int lineOf(int offset) {
            int idx = Arrays.binarySearch(starts, offset);
            return idx >= 0 ? idx + 1 : -idx - 1;
        }
    }

    /** 型が持つ子の中で、指定の種類のものを数える（テスト用の小さな道具）。 */
    static int count(CodeElement e, ElementKind kind) {
        int n = 0;
        for (var c : e.children) if (c.kind == kind) n++;
        return n;
    }
}
