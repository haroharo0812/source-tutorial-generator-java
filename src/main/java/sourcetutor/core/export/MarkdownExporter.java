package sourcetutor.core.export;

import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.TutorialDocument;

import java.time.format.DateTimeFormatter;
import java.util.Comparator;

/**
 * 手順書を Markdown に書き出す。目次・コードフェンス・確認欄のチェックボックス付き。
 * コードの中にバッククォートが 3 つ続く部分があっても壊れないよう、フェンスは中身より長くする。
 */
public final class MarkdownExporter {
    private MarkdownExporter() { }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public static String export(TutorialDocument doc) {
        var sb = new StringBuilder(1 << 20);
        sb.append("# ").append(doc.title).append("\n\n");
        if (doc.subtitle != null) sb.append("> ").append(doc.subtitle).append("\n\n");
        sb.append("生成日時 ").append(doc.generatedAt == null ? "" : doc.generatedAt.format(STAMP)).append(" ／ ")
                .append(doc.chapterCount()).append(" 章 ／ ").append(doc.stepCount()).append(" 手順\n\n");
        sb.append("## 目次\n\n");
        for (var c : doc.chapters()) {
            sb.append("- [第 ").append(c.chapterNo()).append(" 章　").append(c.title()).append("](#chapter-").append(c.chapterNo()).append(")（")
                    .append(c.stepCount()).append(" 手順）\n");
        }
        sb.append('\n');
        int current = -1;
        for (var s : doc.steps) {
            if (s.chapterNo != current) {
                current = s.chapterNo;
                sb.append("<a id=\"chapter-").append(current).append("\"></a>\n\n## 第 ").append(current).append(" 章　").append(s.chapterTitle).append("\n\n");
            }
            sb.append("### ").append(s.stepLabel).append("　").append(s.title);
            if (s.generated) sb.append("（自動生成・手で作らない）");
            sb.append("\n\n");
            if (s.goal != null && !s.goal.isBlank()) sb.append("**ねらい**　").append(s.goal).append("\n\n");
            if (s.targetPath != null) sb.append("対象ファイル: `").append(s.targetPath).append("`\n\n");
            if (s.body != null && !s.body.isBlank()) sb.append(hardBreaks(s.body)).append("\n\n");
            if (!s.operations.isEmpty()) {
                sb.append("#### ").append(s.operationsTitle).append("\n\n");
                int n = 0;
                for (var op : s.operations) {
                    if (op.startsWith("※")) sb.append("   ").append(op).append('\n');
                    else sb.append(++n).append(". ").append(op).append('\n');
                }
                sb.append('\n');
            }
            if (s.codeBlock != null && !s.codeBlock.isEmpty()) {
                var fence = fenceFor(s.codeBlock);
                sb.append("#### 入力するコード\n\n").append(fence).append(s.codeLanguage == null ? "" : s.codeLanguage).append('\n')
                        .append(s.codeBlock.replace("\r\n", "\n").stripTrailing()).append('\n').append(fence).append("\n\n");
            }
            if (s.explanation != null && !s.explanation.isBlank()) sb.append("#### コードの解説\n\n").append(hardBreaks(s.explanation)).append("\n\n");
            if (!s.checkPoints.isEmpty()) {
                sb.append("#### 確認\n\n");
                for (var c : s.checkPoints) sb.append("- [ ] ").append(c.replace("\n", " ")).append('\n');
                sb.append('\n');
            }
            if (!s.pitfalls.isEmpty()) {
                sb.append("#### つまずきやすい点\n\n");
                for (var p : s.pitfalls) sb.append("- ").append(p.replace("\n", " ")).append('\n');
                sb.append('\n');
            }
        }
        if (!doc.terms.isEmpty()) {
            sb.append("## 付録　用語一覧\n\n| 用語 | 分類 | 説明 |\n| --- | --- | --- |\n");
            doc.terms.stream().sorted(Comparator.comparing(GlossaryEntry::term)).forEach(t ->
                    sb.append("| ").append(cell(t.term())).append(" | ").append(cell(t.category())).append(" | ").append(cell(t.description())).append(" |\n"));
        }
        return sb.toString();
    }

    /** 中身に含まれる一番長いバッククォートの連続より 1 つ長いフェンス（最低 3 つ）。 */
    static String fenceFor(String code) {
        int max = 0;
        int run = 0;
        for (int i = 0; i < code.length(); i++) {
            if (code.charAt(i) == '`') {
                run++;
                max = Math.max(max, run);
            } else {
                run = 0;
            }
        }
        return "`".repeat(Math.max(3, max + 1));
    }

    /** Markdown で改行をそのまま改行として見せる（行末に半角空白 2 つ）。 */
    static String hardBreaks(String text) {
        return text.replace("\r\n", "\n").replace("\n", "  \n");
    }

    private static String cell(String s) {
        return s == null ? "" : s.replace("|", "\\|").replace("\n", " ");
    }
}
