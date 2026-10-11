package sourcetutor.core.analysis;

import java.util.ArrayList;
import java.util.List;

/**
 * Java のコメントと文字列の中身を空白に置き換える。
 *
 * 文字数と改行の位置は変えないので、置き換えた後の位置と行番号は元の本文とそのまま対応する。
 * 文字列の中の {@code "{"} やコメントの中の {@code }} を波かっこと取り違えないよう、
 * 構造を読む前に必ずこれを通す。
 *
 * 扱うもの: 行コメント（//）・ブロックコメント（/* *&#47;）・Javadoc（/** *&#47;）・
 * Markdown のドキュメントコメント（///）・文字列（"..."）・文字（'x'）・テキストブロック（"""..."""）。
 * 文字列と文字は、両端の引用符を残して中身だけを空白にする（文字列があったことは分かるようにする）。
 */
public final class JavaCodeMasker {
    private JavaCodeMasker() { }

    /** コメントの種類。 */
    public enum CommentKind { LINE, BLOCK, JAVADOC, MARKDOWN_DOC }

    /**
     * コメント 1 件。
     *
     * @param start 開始位置（// や /* の位置）
     * @param end   終了位置（含まない）
     * @param kind  種類
     */
    public record Comment(int start, int end, CommentKind kind) { }

    /** マスクの結果。 */
    public static final class Result {
        public String masked = "";
        public final List<Comment> comments = new ArrayList<>();
        public int textBlockCount;
        public int stringCount;
        public int charCount;
        /** 閉じていない文字列・コメントがあった。 */
        public boolean unterminated;

        public int markdownDocCount() {
            int n = 0;
            for (var c : comments) if (c.kind() == CommentKind.MARKDOWN_DOC) n++;
            return n;
        }
    }

    public static Result mask(String source) {
        var r = new Result();
        if (source == null) return r;
        var buf = source.toCharArray();
        int n = buf.length;
        int i = 0;
        while (i < n) {
            char c = buf[i];
            char next = i + 1 < n ? buf[i + 1] : '\0';
            if (c == '/' && next == '/') {
                int start = i;
                boolean markdown = i + 2 < n && buf[i + 2] == '/' && (i + 3 >= n || buf[i + 3] != '/');
                while (i < n && buf[i] != '\n' && buf[i] != '\r') {
                    buf[i] = ' ';
                    i++;
                }
                r.comments.add(new Comment(start, i, markdown ? CommentKind.MARKDOWN_DOC : CommentKind.LINE));
                continue;
            }
            if (c == '/' && next == '*') {
                int start = i;
                boolean javadoc = i + 2 < n && buf[i + 2] == '*' && !(i + 3 < n && buf[i + 3] == '/');
                buf[i] = ' ';
                buf[i + 1] = ' ';
                i += 2;
                boolean closed = false;
                while (i < n) {
                    if (buf[i] == '*' && i + 1 < n && buf[i + 1] == '/') {
                        buf[i] = ' ';
                        buf[i + 1] = ' ';
                        i += 2;
                        closed = true;
                        break;
                    }
                    if (buf[i] != '\n' && buf[i] != '\r') buf[i] = ' ';
                    i++;
                }
                if (!closed) r.unterminated = true;
                r.comments.add(new Comment(start, i, javadoc ? CommentKind.JAVADOC : CommentKind.BLOCK));
                continue;
            }
            if (c == '"' && next == '"' && i + 2 < n && buf[i + 2] == '"') {
                // テキストブロック: """ の後は改行まで空白のみ。終わりは \ で逃がしていない """
                r.textBlockCount++;
                i += 3;
                boolean closed = false;
                while (i < n) {
                    if (buf[i] == '\\' && i + 1 < n) {
                        buf[i] = ' ';
                        if (buf[i + 1] != '\n' && buf[i + 1] != '\r') buf[i + 1] = ' ';
                        i += 2;
                        continue;
                    }
                    if (buf[i] == '"' && i + 2 < n && buf[i + 1] == '"' && buf[i + 2] == '"') {
                        i += 3;
                        closed = true;
                        break;
                    }
                    if (buf[i] != '\n' && buf[i] != '\r') buf[i] = ' ';
                    i++;
                }
                if (!closed) r.unterminated = true;
                continue;
            }
            if (c == '"') {
                r.stringCount++;
                i = maskQuoted(buf, i, '"', r);
                continue;
            }
            if (c == '\'') {
                r.charCount++;
                i = maskQuoted(buf, i, '\'', r);
                continue;
            }
            i++;
        }
        r.masked = new String(buf);
        return r;
    }

    /** 引用符で囲まれた部分の中身を空白にする。戻り値は閉じ引用符の次の位置。 */
    private static int maskQuoted(char[] buf, int open, char quote, Result r) {
        int n = buf.length;
        int i = open + 1;
        while (i < n) {
            char c = buf[i];
            if (c == '\\' && i + 1 < n) {
                buf[i] = ' ';
                if (buf[i + 1] != '\n') buf[i + 1] = ' ';
                i += 2;
                continue;
            }
            if (c == quote) return i + 1;
            if (c == '\n' || c == '\r') {
                // 行をまたぐ文字列は書けない。ここで打ち切る（以降の解析を巻き込まない）
                r.unterminated = true;
                return i;
            }
            buf[i] = ' ';
            i++;
        }
        r.unterminated = true;
        return n;
    }

    /** マスク済みの文字列で、open の位置のかっこに対応する閉じかっこを探す（無ければ -1）。 */
    public static int findClosing(String masked, int open) {
        char o = masked.charAt(open);
        char close = switch (o) {
            case '{' -> '}';
            case '(' -> ')';
            case '[' -> ']';
            case '<' -> '>';
            default -> throw new IllegalArgumentException("かっこではありません: " + o);
        };
        int depth = 0;
        for (int i = open; i < masked.length(); i++) {
            char c = masked.charAt(i);
            if (c == o) depth++;
            else if (c == close) {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    /**
     * かっこ（() [] {} &lt;&gt;）の外側にある文字 target の位置を探す（無ければ -1）。
     * 判定を入れ子の数え上げより先に行う（target が開きかっこのとき、自分の分を数えてしまわないため）。
     */
    public static int findTopLevel(String text, char target, boolean countAngles) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (depth == 0 && c == target) return i;
            switch (c) {
                case '(', '[', '{' -> depth++;
                case ')', ']', '}' -> depth = Math.max(0, depth - 1);
                case '<' -> { if (countAngles) depth++; }
                case '>' -> { if (countAngles && !(i > 0 && text.charAt(i - 1) == '-')) depth = Math.max(0, depth - 1); }
                default -> { }
            }
        }
        return -1;
    }

    /** かっこの外側の区切り文字で分ける。 */
    public static List<String> splitTopLevel(String text, char separator, boolean countAngles) {
        var list = new ArrayList<String>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (depth == 0 && c == separator) {
                list.add(text.substring(start, i));
                start = i + 1;
                continue;
            }
            switch (c) {
                case '(', '[', '{' -> depth++;
                case ')', ']', '}' -> depth = Math.max(0, depth - 1);
                case '<' -> { if (countAngles) depth++; }
                case '>' -> { if (countAngles && !(i > 0 && text.charAt(i - 1) == '-')) depth = Math.max(0, depth - 1); }
                default -> { }
            }
        }
        list.add(text.substring(start));
        return list;
    }
}
