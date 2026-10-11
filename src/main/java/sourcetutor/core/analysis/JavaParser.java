package sourcetutor.core.analysis;

import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.ImportDecl;
import sourcetutor.core.models.JavaSyntax;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Java のソースから構造（package・import・型・メンバー）を取り出す軽量パーサー。
 *
 * コンパイラーではなく、次の手順で読む。
 * <ol>
 *   <li>{@link JavaCodeMasker} でコメントと文字列の中身を空白にする（文字列の中の { を数えない）。</li>
 *   <li>マスク後の本文を 1 文字ずつ読み、{@code {} と {@code ;} で区切る。( ) と [ ] の中は丸ごと飛ばす
 *       （アノテーションの配列やラムダ式の引数の波かっこを、本文の始まりと取り違えないため）。</li>
 *   <li>区切りの直前まで（＝ヘッダー）を見て、型・メソッド・コンストラクター・フィールド・初期化ブロックに分ける。
 *       ヘッダーに代入の = があれば、続く { } は初期化の式（ラムダ式・匿名クラス・配列）なので、; まで読み進める。</li>
 *   <li>型の直下でしかメンバーとして数えない。メソッドの中身は入れ子の数だけ数えて飛ばす。</li>
 * </ol>
 */
public final class JavaParser {

    /** JLS 第 3.9 節の予約語（Java SE 25 で確認済み。_ を含む 51 語）。 */
    public static final Set<String> RESERVED_KEYWORDS = Set.of(
            "abstract", "continue", "for", "new", "switch",
            "assert", "default", "if", "package", "synchronized",
            "boolean", "do", "goto", "private", "this",
            "break", "double", "implements", "protected", "throw",
            "byte", "else", "import", "public", "throws",
            "case", "enum", "instanceof", "return", "transient",
            "catch", "extends", "int", "short", "try",
            "char", "final", "interface", "static", "void",
            "class", "finally", "long", "strictfp", "volatile",
            "const", "float", "native", "super", "while", "_");

    /** JLS 第 3.9 節の文脈キーワード（Java SE 25 で確認済み。17 語）。 */
    public static final Set<String> CONTEXTUAL_KEYWORDS = Set.of(
            "exports", "opens", "requires", "uses", "yield",
            "module", "permits", "sealed", "var",
            "non-sealed", "provides", "to", "when",
            "open", "record", "transitive", "with");

    /**
     * このパーサーが扱いを確認済みのキーワード。
     * ⑦ で公式（JLS）から取り込んだ語のうち、ここに無いものは「解析器が知らない語」として出す。
     * 確認して対応（または対応不要と判断）したら、ここへ足す。
     */
    public static final Set<String> REVIEWED_KEYWORDS;

    static {
        var s = new LinkedHashSet<String>();
        s.addAll(RESERVED_KEYWORDS);
        s.addAll(CONTEXTUAL_KEYWORDS);
        REVIEWED_KEYWORDS = Set.copyOf(s);
    }

    /** JLS 第 3.12 節の演算子（38 個）。 */
    public static final List<String> OPERATORS = List.of(
            "=", ">", "<", "!", "~", "?", ":", "->",
            "==", ">=", "<=", "!=", "&&", "||", "++", "--",
            "+", "-", "*", "/", "&", "|", "^", "%", "<<", ">>", ">>>",
            "+=", "-=", "*=", "/=", "&=", "|=", "^=", "%=", "<<=", ">>=", ">>>=");

    /** JLS 第 3.11 節の区切り子（12 個）。 */
    public static final List<String> SEPARATORS = List.of("(", ")", "{", "}", "[", "]", ";", ",", ".", "...", "@", "::");

    private static final Set<String> MODIFIERS = Set.of(
            "public", "protected", "private", "static", "final", "abstract", "native", "synchronized",
            "transient", "volatile", "strictfp", "default", "sealed", "non-sealed");

    private static final Pattern TYPE_KEYWORD = Pattern.compile("(?<![\\w$.@-])(class|interface|enum|record)(?![\\w$-])|@\\s*interface\\b");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][\\w$]*");

    private String source;
    private String masked;
    private int[] lineStarts;
    private List<JavaCodeMasker.Comment> comments;
    private JavaSyntax syntax;

    /** 1 ファイルを解析する。 */
    public static JavaSyntax parse(String source) {
        return new JavaParser().run(source == null ? "" : source, null);
    }

    /** ファイル名を添えて解析する（module-info.java / package-info.java の見分けに使う）。 */
    public static JavaSyntax parse(String source, String fileName) {
        return new JavaParser().run(source == null ? "" : source, fileName);
    }

    private JavaSyntax run(String src, String fileName) {
        this.source = src;
        var m = JavaCodeMasker.mask(src);
        this.masked = m.masked;
        this.comments = m.comments;
        this.lineStarts = buildLineStarts(masked);
        this.syntax = new JavaSyntax();
        syntax.textBlockCount = m.textBlockCount;
        syntax.markdownDocCount = m.markdownDocCount();
        if (m.unterminated) syntax.warnings.add("閉じていない文字列またはコメントがあります。");

        boolean moduleInfo = fileName != null && fileName.equalsIgnoreCase("module-info.java");
        parseBody(0, masked.length(), null, 0, false, syntax.types, moduleInfo);

        collectNames();
        JavaFeatureDetector.detect(syntax, masked, src);
        return syntax;
    }

    // =====================================================================
    // 本文の読み取り
    // =====================================================================

    /**
     * [from, to) を型の本文（または compilation unit）として読む。
     *
     * @param parent  親の型（compilation unit なら null）
     * @param isEnum  enum の本文か（先頭に列挙子が並ぶ）
     * @param into    見つけた要素を入れる先
     */
    private void parseBody(int from, int to, CodeElement parent, int depth, boolean isEnum, List<CodeElement> into, boolean moduleInfo) {
        int i = from;
        if (isEnum) i = parseEnumConstants(from, to, parent, depth, into);
        int headerStart = i;
        boolean inInitializer = false;
        while (i < to) {
            char c = masked.charAt(i);
            if (c == '(' || c == '[') {
                int close = JavaCodeMasker.findClosing(masked, i);
                i = close < 0 || close >= to ? to : close + 1;
                continue;
            }
            if (c == '{') {
                int close = JavaCodeMasker.findClosing(masked, i);
                if (close < 0 || close >= to) {
                    syntax.warnings.add(lineOf(i) + " 行目の { に対応する } が見つかりません。");
                    close = to - 1;
                }
                var header = masked.substring(headerStart, i);
                if (inInitializer || hasTopLevelAssignment(stripAnnotations(header, null))) {
                    // フィールドの初期化式の中の { }（ラムダ式・匿名クラス・配列）。; まで読み進める
                    inInitializer = true;
                    i = close + 1;
                    continue;
                }
                if (moduleInfo && parent == null && header.strip().matches("(?s).*\\bmodule\\s+[\\w.]+\\s*")) {
                    i = close + 1;
                    headerStart = i;
                    continue;
                }
                handleBlock(header, headerStart, i, close, parent, depth, into);
                i = close + 1;
                headerStart = i;
                continue;
            }
            if (c == ';') {
                handleStatement(masked.substring(headerStart, i), headerStart, i, parent, depth, into);
                inInitializer = false;
                i++;
                headerStart = i;
                continue;
            }
            if (c == '}') {
                // 余分な閉じかっこ。ここで打ち切る
                syntax.warnings.add(lineOf(i) + " 行目に対応しない } があります。");
                break;
            }
            i++;
        }
    }

    /** enum の先頭の列挙子を読む。戻り値は列挙子の並びの後ろ（; の次、または本文の始まり）。 */
    private int parseEnumConstants(int from, int to, CodeElement parent, int depth, List<CodeElement> into) {
        int end = to;
        int depthCount = 0;
        for (int i = from; i < to; i++) {
            char c = masked.charAt(i);
            if (depthCount == 0 && c == ';') {
                end = i;
                break;
            }
            switch (c) {
                case '(', '{', '[' -> depthCount++;
                case ')', '}', ']' -> depthCount--;
                default -> { }
            }
        }
        int pieceStart = from;
        depthCount = 0;
        for (int i = from; i <= end; i++) {
            char c = i < end ? masked.charAt(i) : ',';
            if (depthCount == 0 && c == ',') {
                addEnumConstant(pieceStart, i, parent, depth, into);
                pieceStart = i + 1;
                continue;
            }
            switch (c) {
                case '(', '{', '[' -> depthCount++;
                case ')', '}', ']' -> depthCount--;
                default -> { }
            }
        }
        return end < to ? end + 1 : to;
    }

    private void addEnumConstant(int start, int end, CodeElement parent, int depth, List<CodeElement> into) {
        var annotations = new ArrayList<String>();
        var piece = stripAnnotations(masked.substring(start, end), annotations);
        var m = IDENT.matcher(piece);
        if (!m.find() || m.start() != leadingSpaces(piece)) return;
        var name = m.group();
        int nameOffset = start + masked.substring(start, end).indexOf(name, 0);
        var e = new CodeElement(ElementKind.ENUM_CONSTANT, name);
        e.startLine = lineOf(firstNonSpace(start, end));
        e.endLine = lineOf(Math.max(start, end - 1));
        e.depth = depth;
        e.signature = collapse(piece);
        e.annotations.addAll(annotations);
        e.docComment = findDoc(start, nameOffset);
        into.add(e);
    }

    /** { で始まるかたまり（型・メソッド・コンストラクター・初期化ブロック）。 */
    private void handleBlock(String rawHeader, int headerStart, int open, int close, CodeElement parent, int depth, List<CodeElement> into) {
        var annotations = new ArrayList<String>();
        var header = stripAnnotations(rawHeader, annotations).strip();
        int declStart = firstNonSpace(headerStart, open);
        var doc = findDoc(headerStart, open);

        var typeMatch = findTypeKeyword(header);
        if (typeMatch != null) {
            var type = parseTypeHeader(header, typeMatch);
            type.startLine = lineOf(declStart);
            type.endLine = lineOf(close);
            type.depth = depth;
            type.annotations.addAll(annotations);
            type.docComment = doc;
            into.add(type);
            parseBody(open + 1, close, type, depth + 1, type.kind == ElementKind.ENUM, type.children, false);
            if (type.kind == ElementKind.RECORD) moveRecordComponentsFirst(type);
            return;
        }

        int paren = JavaCodeMasker.findTopLevel(header, '(', true);
        if (paren >= 0) {
            var e = parseMethodHeader(header, paren, parent);
            e.startLine = lineOf(declStart);
            e.endLine = lineOf(close);
            e.depth = depth;
            e.annotations.addAll(annotations);
            e.docComment = doc;
            if (parent == null) syntax.compactSourceFile = true;
            noteMain(e, parent);
            into.add(e);
            return;
        }

        // record のコンパクト コンストラクター（public Point { ... }）
        if (parent != null && parent.kind == ElementKind.RECORD) {
            var words = header.split("\\s+");
            var last = words[words.length - 1];
            if (last.equals(parent.name)) {
                var e = new CodeElement(ElementKind.CONSTRUCTOR, last);
                e.modifiers = modifiersOf(Arrays.asList(words).subList(0, words.length - 1));
                e.signature = collapse(header) + " { … }（コンパクト コンストラクター）";
                e.startLine = lineOf(declStart);
                e.endLine = lineOf(close);
                e.depth = depth;
                e.docComment = doc;
                e.annotations.addAll(annotations);
                into.add(e);
                return;
            }
        }

        var e = new CodeElement(ElementKind.INITIALIZER, header.contains("static") ? "static { … }" : "{ … }");
        e.modifiers = header.contains("static") ? "static" : "";
        e.signature = e.name;
        e.startLine = lineOf(declStart < open ? declStart : open);
        e.endLine = lineOf(close);
        e.depth = depth;
        e.docComment = doc;
        if (parent != null) into.add(e);
    }

    /** ; で終わる文（package・import・フィールド・抽象メソッド）。 */
    private void handleStatement(String rawHeader, int headerStart, int end, CodeElement parent, int depth, List<CodeElement> into) {
        var annotations = new ArrayList<String>();
        var header = stripAnnotations(rawHeader, annotations).strip();
        if (header.isEmpty()) return;
        int declStart = firstNonSpace(headerStart, end);

        if (parent == null) {
            if (header.startsWith("package ") || header.startsWith("package\t")) {
                syntax.packageName = header.substring(7).replaceAll("\\s+", "");
                syntax.packageLine = lineOf(declStart);
                return;
            }
            if (header.startsWith("import ") || header.startsWith("import\t")) {
                addImport(header.substring(6).strip(), lineOf(declStart));
                return;
            }
        }

        boolean assignment = hasTopLevelAssignment(header);
        int paren = JavaCodeMasker.findTopLevel(header, '(', true);
        if (!assignment && paren >= 0) {
            if (findTypeKeyword(header.substring(0, paren)) != null) return;
            var e = parseMethodHeader(header, paren, parent);
            e.startLine = lineOf(declStart);
            e.endLine = lineOf(end);
            e.depth = depth;
            e.annotations.addAll(annotations);
            e.docComment = findDoc(headerStart, end);
            if (parent == null) syntax.compactSourceFile = true;
            noteMain(e, parent);
            into.add(e);
            return;
        }

        // フィールド（int a = 1, b; のように複数並ぶこともある）
        var declarators = JavaCodeMasker.splitTopLevel(header, ',', true);
        String typeAndModifiers = null;
        var doc = findDoc(headerStart, end);
        for (int k = 0; k < declarators.size(); k++) {
            var d = declarators.get(k);
            int eq = indexOfAssignment(d);
            var left = (eq >= 0 ? d.substring(0, eq) : d).strip();
            left = left.replaceAll("\\[\\s*]$", "").strip();
            var m = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*(\\[\\s*\\]\\s*)*$").matcher(left);
            if (!m.find()) continue;
            var name = m.group(1);
            if (k == 0) typeAndModifiers = left.substring(0, m.start()).strip();
            if (MODIFIERS.contains(name) || RESERVED_KEYWORDS.contains(name)) continue;
            var e = new CodeElement(ElementKind.FIELD, name);
            var words = typeAndModifiers == null ? List.<String>of() : Arrays.asList(typeAndModifiers.split("\\s+"));
            e.modifiers = modifiersOf(words);
            var typeName = typeAndModifiers == null ? "" : typeAndModifiers.replaceAll("^(?:(?:" + String.join("|", MODIFIERS).replace("-", "\\-") + ")\\s+)*", "");
            e.signature = collapse((typeName + " " + name).strip());
            e.startLine = lineOf(declStart);
            e.endLine = lineOf(end);
            e.depth = depth;
            e.annotations.addAll(annotations);
            e.docComment = doc;
            if (parent == null) syntax.compactSourceFile = true;
            into.add(e);
        }
    }

    private void addImport(String body, int line) {
        var text = body.replaceAll("\\s+", " ").strip();
        boolean isStatic = false;
        boolean module = false;
        if (text.startsWith("static ")) {
            isStatic = true;
            text = text.substring(7).strip();
        } else if (text.startsWith("module ")) {
            module = true;
            text = text.substring(7).strip();
        }
        text = text.replace(" ", "");
        boolean wildcard = text.endsWith(".*");
        if (wildcard) text = text.substring(0, text.length() - 2);
        syntax.imports.add(new ImportDecl(text, isStatic, wildcard, module, line));
    }

    // =====================================================================
    // ヘッダーの読み分け
    // =====================================================================

    private static Matcher findTypeKeyword(String header) {
        var m = TYPE_KEYWORD.matcher(header);
        while (m.find()) {
            // ( や < の中にある語は数えない（メソッドの引数名に record がある場合など）
            var before = header.substring(0, m.start());
            if (JavaCodeMasker.findTopLevel(before + "\u0000", '\u0000', true) != before.length()) continue;
            if (m.group(1) != null && m.group(1).equals("record")) {
                // record はただの名前にも使える。直後に「名前 (」か「名前 <」が続くときだけ型宣言
                var rest = header.substring(m.end());
                if (!rest.matches("(?s)\\s+[A-Za-z_$][\\w$]*\\s*[(<].*")) continue;
            }
            return m;
        }
        return null;
    }

    private CodeElement parseTypeHeader(String header, Matcher keyword) {
        var kw = keyword.group(1) == null ? "@interface" : keyword.group(1);
        var kind = switch (kw) {
            case "interface" -> ElementKind.INTERFACE;
            case "enum" -> ElementKind.ENUM;
            case "record" -> ElementKind.RECORD;
            case "@interface" -> ElementKind.ANNOTATION_TYPE;
            default -> ElementKind.CLASS;
        };
        var e = new CodeElement(kind, "");
        var before = header.substring(0, keyword.start()).strip();
        e.modifiers = modifiersOf(before.isEmpty() ? List.of() : Arrays.asList(before.split("\\s+")));
        var rest = header.substring(keyword.end());
        var nm = IDENT.matcher(rest);
        if (!nm.find()) {
            e.name = "(名前なし)";
            return e;
        }
        e.name = nm.group();
        int p = nm.end();
        // 型引数 <T extends ...>
        p = skipSpaces(rest, p);
        if (p < rest.length() && rest.charAt(p) == '<') {
            int close = findAngleClose(rest, p);
            p = close < 0 ? rest.length() : close + 1;
        }
        p = skipSpaces(rest, p);
        if (kind == ElementKind.RECORD && p < rest.length() && rest.charAt(p) == '(') {
            int close = JavaCodeMasker.findClosing(rest, p);
            if (close > p) {
                var comps = rest.substring(p + 1, close);
                for (var comp : JavaCodeMasker.splitTopLevel(comps, ',', true)) {
                    var c = stripAnnotations(comp, null).strip();
                    if (c.isEmpty()) continue;
                    var m = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*$").matcher(c);
                    if (!m.find()) continue;
                    var rc = new CodeElement(ElementKind.RECORD_COMPONENT, m.group(1));
                    rc.signature = collapse(c);
                    e.children.add(rc);
                }
                p = close + 1;
            }
        }
        var clauses = rest.substring(Math.min(p, rest.length()));
        var cm = Pattern.compile("\\b(extends|implements|permits)\\b").matcher(clauses);
        var marks = new ArrayList<int[]>();
        while (cm.find()) marks.add(new int[]{cm.start(), cm.end()});
        for (int k = 0; k < marks.size(); k++) {
            int s = marks.get(k)[1];
            int t = k + 1 < marks.size() ? marks.get(k + 1)[0] : clauses.length();
            for (var b : JavaCodeMasker.splitTopLevel(clauses.substring(s, t), ',', true)) {
                var name = collapse(b).strip();
                if (!name.isEmpty()) e.baseTypes.add(name);
            }
        }
        if (clauses.contains("permits") && !e.modifiers.contains("sealed")) e.modifiers = (e.modifiers + " sealed").strip();
        e.signature = collapse(header);
        // 型の行番号は、record の項目にも同じ値を入れておく（後で上書き）
        for (var c : e.children) c.depth = 0;
        return e;
    }

    private CodeElement parseMethodHeader(String header, int paren, CodeElement parent) {
        var before = header.substring(0, paren);
        var m = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*$").matcher(before);
        boolean found = m.find();
        var name = found ? m.group(1) : "(名前なし)";
        var front = found ? before.substring(0, m.start()).strip() : before.strip();
        // 型引数 <T> を除いた残り
        var frontNoGenerics = front.replaceAll("<[^<>]*(<[^<>]*(<[^<>]*>[^<>]*)*>[^<>]*)*>", " ").strip();
        var words = frontNoGenerics.isEmpty() ? List.<String>of() : Arrays.asList(frontNoGenerics.split("\\s+"));
        var nonModifiers = words.stream().filter(w -> !MODIFIERS.contains(w)).toList();
        boolean constructor = nonModifiers.isEmpty() || parent != null && name.equals(parent.name) && nonModifiers.isEmpty();
        var e = new CodeElement(constructor ? ElementKind.CONSTRUCTOR : ElementKind.METHOD, name);
        e.modifiers = modifiersOf(words);
        e.signature = collapse(header);
        if (e.signature.length() > 300) e.signature = e.signature.substring(0, 300) + "…";
        return e;
    }

    private void noteMain(CodeElement e, CodeElement parent) {
        if (e.kind != ElementKind.METHOD || !e.name.equals("main")) return;
        var sig = e.signature.replaceAll("\\s+", " ");
        boolean classic = e.hasModifier("static") && sig.matches(".*\\bvoid main\\s*\\(\\s*(final\\s+)?String\\s*(\\[\\s*\\]|\\.\\.\\.)\\s*\\w*\\s*(\\[\\s*\\])?\\s*\\).*");
        boolean instance = sig.matches(".*\\bvoid main\\s*\\(\\s*(String\\s*(\\[\\s*\\]|\\.\\.\\.)\\s*\\w+)?\\s*\\).*");
        if (classic || instance) syntax.hasMain = true;
    }

    private static void moveRecordComponentsFirst(CodeElement type) {
        // record の項目は parseTypeHeader で先頭に入れてある。行番号は型の開始行にそろえる
        for (var c : type.children) {
            if (c.kind == ElementKind.RECORD_COMPONENT && c.startLine == 0) {
                c.startLine = type.startLine;
                c.endLine = type.startLine;
                c.depth = type.depth + 1;
            }
        }
    }

    // =====================================================================
    // 小さな道具
    // =====================================================================

    /**
     * アノテーション（@Name / @Name(...)）を取り除く。@interface は残す。
     *
     * @param found 見つけたアノテーションを入れる先（null なら捨てる）
     */
    static String stripAnnotations(String header, List<String> found) {
        if (header.indexOf('@') < 0) return header;
        var sb = new StringBuilder();
        int i = 0;
        int n = header.length();
        while (i < n) {
            char c = header.charAt(i);
            if (c == '@') {
                int j = i + 1;
                while (j < n && Character.isWhitespace(header.charAt(j))) j++;
                if (header.startsWith("interface", j) && (j + 9 >= n || !Character.isJavaIdentifierPart(header.charAt(j + 9)))) {
                    sb.append(c);
                    i++;
                    continue;
                }
                int k = j;
                while (k < n && (Character.isJavaIdentifierPart(header.charAt(k)) || header.charAt(k) == '.')) k++;
                if (k == j) {
                    sb.append(c);
                    i++;
                    continue;
                }
                var name = "@" + header.substring(j, k);
                int after = k;
                while (after < n && Character.isWhitespace(header.charAt(after))) after++;
                if (after < n && header.charAt(after) == '(') {
                    int close = JavaCodeMasker.findClosing(header, after);
                    k = close < 0 ? n : close + 1;
                }
                if (found != null) found.add(name);
                sb.append(' ');
                i = k;
                continue;
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    /** かっこの外に代入の = があるか（== <= >= != -> は除く）。 */
    static boolean hasTopLevelAssignment(String header) {
        return indexOfAssignment(header) >= 0;
    }

    static int indexOfAssignment(String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (depth == 0 && c == '=') {
                char prev = i > 0 ? text.charAt(i - 1) : ' ';
                char next = i + 1 < text.length() ? text.charAt(i + 1) : ' ';
                if (next == '=' || prev == '=' || prev == '!' || prev == '<' || prev == '>') {
                    if (next == '=') i++;
                    continue;
                }
                return i;
            }
            switch (c) {
                case '(', '[', '{', '<' -> depth++;
                case ')', ']', '}' -> depth = Math.max(0, depth - 1);
                case '>' -> { if (!(i > 0 && text.charAt(i - 1) == '-')) depth = Math.max(0, depth - 1); }
                default -> { }
            }
        }
        return -1;
    }

    private static int findAngleClose(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<') depth++;
            else if (c == '>') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static String modifiersOf(List<String> words) {
        var list = new ArrayList<String>();
        for (var w : words) if (MODIFIERS.contains(w)) list.add(w);
        return String.join(" ", list);
    }

    private static int skipSpaces(String s, int p) {
        while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++;
        return p;
    }

    private static int leadingSpaces(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    static String collapse(String s) {
        return s.replaceAll("\\s+", " ").strip();
    }

    private int firstNonSpace(int from, int to) {
        // アノテーションを含めた宣言の書き出し（コメントは空白になっている）
        for (int i = from; i < to; i++) if (!Character.isWhitespace(masked.charAt(i))) return i;
        return Math.min(from, Math.max(0, masked.length() - 1));
    }

    private static int[] buildLineStarts(String text) {
        var list = new ArrayList<Integer>();
        list.add(0);
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') list.add(i + 1);
        var arr = new int[list.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = list.get(i);
        return arr;
    }

    /** 位置 → 行番号（1 から）。 */
    int lineOf(int offset) {
        int idx = Arrays.binarySearch(lineStarts, offset);
        return idx >= 0 ? idx + 1 : -idx - 1;
    }

    /** [from, to) の中にある、宣言の直前のドキュメントコメントの 1 文目。 */
    private String findDoc(int from, int to) {
        JavaCodeMasker.Comment found = null;
        int foundIndex = -1;
        // コメントは位置の順に並んでいるので、from 以降の最初のものを二分探索で探す
        int lo = 0;
        int hi = comments.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (comments.get(mid).start() < from) lo = mid + 1;
            else hi = mid;
        }
        for (int k = lo; k < comments.size(); k++) {
            var c = comments.get(k);
            if (c.start() >= to) break;
            if (c.kind() == JavaCodeMasker.CommentKind.JAVADOC || c.kind() == JavaCodeMasker.CommentKind.MARKDOWN_DOC) {
                found = c;
                foundIndex = k;
            }
        }
        if (found == null) return null;
        String raw;
        if (found.kind() == JavaCodeMasker.CommentKind.MARKDOWN_DOC) {
            // 続けて書かれた /// の行をまとめる
            int first = foundIndex;
            while (first > 0) {
                var prev = comments.get(first - 1);
                if (prev.kind() != JavaCodeMasker.CommentKind.MARKDOWN_DOC || prev.start() < from) break;
                if (!source.substring(prev.end(), comments.get(first).start()).isBlank()) break;
                first--;
            }
            var sb = new StringBuilder();
            for (int k = first; k <= foundIndex; k++) {
                var c = comments.get(k);
                sb.append(source, c.start() + 3, c.end()).append('\n');
            }
            raw = sb.toString();
        } else {
            raw = source.substring(found.start() + 3, Math.max(found.start() + 3, found.end() - 2));
        }
        return firstSentence(raw);
    }

    /** Javadoc の本文から 1 文目を取り出す（{@code x} は x に、HTML のタグは外す）。 */
    public static String firstSentence(String raw) {
        var lines = raw.split("\\R");
        var sb = new StringBuilder();
        for (var line : lines) {
            var t = line.strip();
            if (t.startsWith("*")) t = t.substring(1).strip();
            if (t.startsWith("@")) break;
            if (t.isEmpty()) {
                if (!sb.isEmpty()) break;
                continue;
            }
            if (!sb.isEmpty()) {
                char last = sb.charAt(sb.length() - 1);
                boolean cjk = last > 0x2E80;
                if (!cjk) sb.append(' ');
            }
            sb.append(t);
        }
        var text = sb.toString();
        text = text.replaceAll("\\{@(?:code|literal)\\s+([^}]*)}", "$1");
        text = text.replaceAll("\\{@(?:link|linkplain)\\s+[^}\\s]*\\s+([^}]+)}", "$1");
        text = text.replaceAll("\\{@(?:link|linkplain)\\s+([^}]*)}", "$1");
        text = text.replaceAll("\\{@\\w+\\s*([^}]*)}", "$1");
        text = text.replaceAll("<[^>]+>", "");
        text = text.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&nbsp;", " ");
        text = text.replace("`", "");
        text = collapse(text);
        int jp = text.indexOf('。');
        if (jp >= 0) text = text.substring(0, jp + 1);
        else {
            int en = text.indexOf(". ");
            if (en > 0) text = text.substring(0, en + 1);
        }
        if (text.length() > 200) text = text.substring(0, 200) + "…";
        return text.isEmpty() ? null : text;
    }

    /** 型名の候補（大文字で始まる名前）と、使っている予約語を 1 回の走査で集める。 */
    private void collectNames() {
        int n = masked.length();
        int i = 0;
        while (i < n) {
            char c = masked.charAt(i);
            if (!Character.isJavaIdentifierStart(c)) {
                i++;
                continue;
            }
            int start = i;
            while (i < n && Character.isJavaIdentifierPart(masked.charAt(i))) i++;
            var word = masked.substring(start, i);
            if (Character.isUpperCase(c)) {
                syntax.referencedNames.add(word);
            } else if (RESERVED_KEYWORDS.contains(word)) {
                syntax.keywords.add(word);
            }
        }
    }
}
