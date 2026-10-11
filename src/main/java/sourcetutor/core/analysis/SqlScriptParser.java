package sourcetutor.core.analysis;

import sourcetutor.core.models.SqlScriptInfo;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * .sql（SQL Server の T-SQL）から、作るデータベース・テーブル・列・主キー・参照先を取り出す。
 * コメントと文字列は先に空白にしてから読む（行番号は変えない）。
 */
public final class SqlScriptParser {
    private SqlScriptParser() { }

    private static final Pattern CREATE_DB = Pattern.compile("(?i)\\bCREATE\\s+DATABASE\\s+\\[?([\\w$#]+)\\]?");
    private static final Pattern USE_DB = Pattern.compile("(?im)^\\s*USE\\s+\\[?([\\w$#]+)\\]?");
    private static final Pattern CREATE_TABLE = Pattern.compile("(?i)\\bCREATE\\s+TABLE\\s+((?:\\[?\\w+\\]?\\.)?\\[?[\\w$#]+\\]?)\\s*\\(");
    private static final Pattern CREATE_VIEW = Pattern.compile("(?i)\\bCREATE\\s+(?:OR\\s+ALTER\\s+)?VIEW\\s+((?:\\[?\\w+\\]?\\.)?\\[?[\\w$#]+\\]?)");
    private static final Pattern CREATE_PROC = Pattern.compile("(?i)\\bCREATE\\s+(?:OR\\s+ALTER\\s+)?PROC(?:EDURE)?\\s+((?:\\[?\\w+\\]?\\.)?\\[?[\\w$#]+\\]?)");
    private static final Pattern CREATE_FUNC = Pattern.compile("(?i)\\bCREATE\\s+(?:OR\\s+ALTER\\s+)?FUNCTION\\s+((?:\\[?\\w+\\]?\\.)?\\[?[\\w$#]+\\]?)");
    private static final Pattern CREATE_INDEX = Pattern.compile("(?i)\\bCREATE\\s+(?:UNIQUE\\s+)?(?:(?:NON)?CLUSTERED\\s+)?INDEX\\b");
    private static final Pattern INSERT = Pattern.compile("(?i)\\bINSERT\\s+(?:INTO\\s+)?");
    private static final Pattern MERGE = Pattern.compile("(?i)\\bMERGE\\s+");
    private static final Pattern GO = Pattern.compile("(?im)^\\s*GO\\s*(?:\\d+\\s*)?$");
    private static final Pattern REFERENCES = Pattern.compile("(?i)\\bREFERENCES\\s+((?:\\[?\\w+\\]?\\.)?\\[?[\\w$#]+\\]?)");
    private static final Pattern PRIMARY_KEY = Pattern.compile("(?i)\\bPRIMARY\\s+KEY\\b(?:\\s+(?:NON)?CLUSTERED)?\\s*\\(([^)]*)\\)");
    private static final Pattern COLUMN = Pattern.compile("^\\s*\\[?([A-Za-z_][\\w$#]*)\\]?\\s+([A-Za-z][\\w]*(?:\\s*\\(\\s*(?:max|MAX|\\d+)(?:\\s*,\\s*\\d+)?\\s*\\))?)(.*)$", Pattern.DOTALL);

    public static SqlScriptInfo parse(String sql, String path) {
        var info = new SqlScriptInfo();
        info.path = path == null ? "" : path;
        if (sql == null) return info;
        var masked = maskSql(sql);
        var lines = new JavaFeatureDetector.LineIndex(masked);

        var m = CREATE_DB.matcher(masked);
        while (m.find()) addUnique(info.databases, clean(m.group(1)));
        m = USE_DB.matcher(masked);
        while (m.find()) addUnique(info.usedDatabases, clean(m.group(1)));
        m = CREATE_VIEW.matcher(masked);
        while (m.find()) info.views.add(clean(m.group(1)));
        m = CREATE_PROC.matcher(masked);
        while (m.find()) info.procedures.add(clean(m.group(1)));
        m = CREATE_FUNC.matcher(masked);
        while (m.find()) info.functions.add(clean(m.group(1)));
        info.indexCount = count(CREATE_INDEX, masked);
        info.insertCount = count(INSERT, masked) + count(MERGE, masked);
        info.batchCount = count(GO, masked);

        m = CREATE_TABLE.matcher(masked);
        while (m.find()) {
            int open = m.end() - 1;
            int close = JavaCodeMasker.findClosing(masked, open);
            if (close < 0) close = masked.length() - 1;
            var table = new SqlScriptInfo.Table();
            table.name = clean(m.group(1));
            table.startLine = lines.lineOf(m.start());
            table.endLine = lines.lineOf(close);
            var body = masked.substring(open + 1, close);
            int bodyOffset = open + 1;
            int pieceStart = 0;
            for (var piece : JavaCodeMasker.splitTopLevel(body, ',', false)) {
                int pieceOffset = bodyOffset + pieceStart;
                pieceStart += piece.length() + 1;
                var t = piece.strip();
                if (t.isEmpty()) continue;
                var upper = t.toUpperCase(Locale.ROOT);
                var refs = REFERENCES.matcher(t);
                while (refs.find()) addUnique(table.references, clean(refs.group(1)));
                if (upper.startsWith("CONSTRAINT") || upper.startsWith("PRIMARY") || upper.startsWith("FOREIGN")
                        || upper.startsWith("UNIQUE") || upper.startsWith("CHECK") || upper.startsWith("INDEX")) {
                    var pk = PRIMARY_KEY.matcher(t);
                    if (pk.find()) {
                        for (var col : pk.group(1).split(",")) {
                            var c = clean(col.strip().replaceAll("(?i)\\s+(ASC|DESC)$", ""));
                            if (!c.isEmpty()) table.primaryKey.add(c);
                        }
                    }
                    continue;
                }
                var cm = COLUMN.matcher(t);
                if (!cm.find()) continue;
                var col = new SqlScriptInfo.Column();
                col.name = cm.group(1);
                col.type = cm.group(2).replaceAll("\\s+", "");
                var rest = cm.group(3).toUpperCase(Locale.ROOT);
                col.nullable = !rest.contains("NOT NULL");
                col.identity = rest.contains("IDENTITY");
                col.line = lines.lineOf(pieceOffset + piece.indexOf(cm.group(1)));
                if (rest.contains("PRIMARY KEY")) table.primaryKey.add(col.name);
                table.columns.add(col);
            }
            info.tables.add(table);
        }
        return info;
    }

    /** -- と /* *&#47; のコメント、'...' の文字列を空白にする（改行は残す）。 */
    public static String maskSql(String sql) {
        var buf = sql.toCharArray();
        int n = buf.length;
        int i = 0;
        while (i < n) {
            char c = buf[i];
            if (c == '-' && i + 1 < n && buf[i + 1] == '-') {
                while (i < n && buf[i] != '\n') buf[i++] = ' ';
                continue;
            }
            if (c == '/' && i + 1 < n && buf[i + 1] == '*') {
                int depth = 0;
                while (i < n) {
                    if (buf[i] == '/' && i + 1 < n && buf[i + 1] == '*') {
                        depth++;
                        buf[i] = ' ';
                        buf[i + 1] = ' ';
                        i += 2;
                        continue;
                    }
                    if (buf[i] == '*' && i + 1 < n && buf[i + 1] == '/') {
                        depth--;
                        buf[i] = ' ';
                        buf[i + 1] = ' ';
                        i += 2;
                        if (depth == 0) break;
                        continue;
                    }
                    if (buf[i] != '\n') buf[i] = ' ';
                    i++;
                }
                continue;
            }
            if (c == '\'') {
                i++;
                while (i < n) {
                    if (buf[i] == '\'' && i + 1 < n && buf[i + 1] == '\'') {
                        buf[i] = ' ';
                        buf[i + 1] = ' ';
                        i += 2;
                        continue;
                    }
                    if (buf[i] == '\'') {
                        i++;
                        break;
                    }
                    if (buf[i] != '\n') buf[i] = ' ';
                    i++;
                }
                continue;
            }
            i++;
        }
        return new String(buf);
    }

    private static String clean(String name) {
        return name.replace("[", "").replace("]", "").strip();
    }

    private static void addUnique(java.util.List<String> list, String value) {
        if (!value.isEmpty() && !list.contains(value)) list.add(value);
    }

    private static int count(Pattern p, String text) {
        var m = p.matcher(text);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

}
