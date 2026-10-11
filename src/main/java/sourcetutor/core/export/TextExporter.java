package sourcetutor.core.export;

import sourcetutor.core.models.TutorialDocument;

import java.time.format.DateTimeFormatter;

/** 手順書を装飾なしのテキストに書き出す。コードには行番号を付ける。 */
public final class TextExporter {
    private TextExporter() { }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String RULE = "=".repeat(72);
    private static final String THIN = "-".repeat(72);

    public static String export(TutorialDocument doc) {
        var sb = new StringBuilder(1 << 20);
        sb.append(RULE).append('\n').append(doc.title).append('\n');
        if (doc.subtitle != null) sb.append(doc.subtitle).append('\n');
        sb.append("生成日時 ").append(doc.generatedAt == null ? "" : doc.generatedAt.format(STAMP)).append(" ／ ")
                .append(doc.chapterCount()).append(" 章 ／ ").append(doc.stepCount()).append(" 手順\n").append(RULE).append("\n\n");
        sb.append("【目次】\n");
        for (var c : doc.chapters()) sb.append("  第 ").append(c.chapterNo()).append(" 章　").append(c.title()).append("（").append(c.stepCount()).append(" 手順）\n");
        sb.append('\n');
        int current = -1;
        for (var s : doc.steps) {
            if (s.chapterNo != current) {
                current = s.chapterNo;
                sb.append(RULE).append("\n第 ").append(current).append(" 章　").append(s.chapterTitle).append('\n').append(RULE).append("\n\n");
            }
            sb.append(THIN).append('\n').append(s.stepLabel).append("　").append(s.title);
            if (s.generated) sb.append("（自動生成・手で作らない）");
            sb.append('\n').append(THIN).append('\n');
            if (s.goal != null && !s.goal.isBlank()) sb.append("ねらい: ").append(s.goal).append('\n');
            if (s.targetPath != null) sb.append("対象ファイル: ").append(s.targetPath).append('\n');
            if (s.body != null && !s.body.isBlank()) sb.append('\n').append(s.body).append('\n');
            if (!s.operations.isEmpty()) {
                sb.append("\n［").append(s.operationsTitle).append("］\n");
                int n = 0;
                for (var op : s.operations) sb.append(op.startsWith("※") ? "     " : String.format("  %2d. ", ++n)).append(op).append('\n');
            }
            if (s.codeBlock != null && !s.codeBlock.isEmpty()) {
                sb.append("\n［入力するコード］\n");
                var lines = s.codeBlock.replace("\r\n", "\n").stripTrailing().split("\n", -1);
                int width = String.valueOf(lines.length).length();
                for (int i = 0; i < lines.length; i++) sb.append(String.format("%" + width + "d| ", i + 1)).append(lines[i]).append('\n');
            }
            if (s.explanation != null && !s.explanation.isBlank()) sb.append("\n［コードの解説］\n").append(s.explanation).append('\n');
            if (!s.checkPoints.isEmpty()) {
                sb.append("\n［確認］\n");
                for (var c : s.checkPoints) sb.append("  □ ").append(c).append('\n');
            }
            if (!s.pitfalls.isEmpty()) {
                sb.append("\n［つまずきやすい点］\n");
                for (var p : s.pitfalls) sb.append("  ! ").append(p).append('\n');
            }
            sb.append('\n');
        }
        if (!doc.terms.isEmpty()) {
            sb.append(RULE).append("\n付録　用語一覧\n").append(RULE).append('\n');
            for (var t : doc.terms) sb.append("・").append(t.term()).append("［").append(t.category()).append("］\n    ").append(t.description()).append('\n');
        }
        return sb.toString();
    }
}
