package sourcetutor.core.repositories;

import sourcetutor.core.data.Database;
import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialStep;
import sourcetutor.core.models.TutorialSummary;

import java.sql.SQLException;
import java.util.List;

/** 生成した手順書の読み書き。操作・確認・つまずきの一覧は改行区切りで 1 列に入れる。 */
public final class TutorialRepository {
    private final Database db;

    public TutorialRepository(Database db) {
        this.db = db;
    }

    public int save(TutorialDocument doc) throws SQLException {
        return db.inTransaction(con -> {
            int id = Database.insertReturningId(con,
                    "INSERT INTO dbo.t_tutorial (project_id, title, subtitle, options_json, step_count, chapter_count, generated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    doc.projectId, cut(doc.title, 600), cut(doc.subtitle, 1000), doc.optionsJson, doc.stepCount(), doc.chapterCount(), doc.generatedAt);
            try (var ps = con.prepareStatement("INSERT INTO dbo.t_tutorial_step (tutorial_id, chapter_no, chapter_title, step_no, step_label, title, step_kind, "
                    + "target_path, source_file_id, is_generated, goal, operations_title, operations, body, code_block, code_language, explanation, check_point, pitfalls) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                int n = 0;
                for (var s : doc.steps) {
                    Database.bind(ps, id, s.chapterNo, cut(s.chapterTitle, 600), s.stepNo, cut(s.stepLabel, 40), cut(s.title, 1000), s.kind.name(),
                            cut(s.targetPath, 1000), s.sourceFileId != null && s.sourceFileId > 0 ? s.sourceFileId : null, s.generated, cut(s.goal, 2000),
                            cut(s.operationsTitle, 60), joinLines(s.operations), s.body, s.codeBlock, s.codeLanguage, s.explanation,
                            joinLines(s.checkPoints), joinLines(s.pitfalls));
                    ps.addBatch();
                    if (++n % 100 == 0) ps.executeBatch();
                }
                ps.executeBatch();
            }
            try (var ps = con.prepareStatement("INSERT INTO dbo.t_tutorial_term (tutorial_id, term, category, description) VALUES (?, ?, ?, ?)")) {
                for (var t : doc.terms) {
                    Database.bind(ps, id, cut(t.term(), 400), cut(t.category(), 60), cut(t.description(), 4000));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            doc.tutorialId = id;
            return id;
        });
    }

    public List<TutorialSummary> list(Integer projectId) throws SQLException {
        var sql = "SELECT t.tutorial_id, t.project_id, p.project_name, t.title, t.step_count, t.chapter_count, t.generated_at "
                + "FROM dbo.t_tutorial t JOIN dbo.t_project p ON p.project_id = t.project_id "
                + (projectId == null ? "" : "WHERE t.project_id = ? ") + "ORDER BY t.tutorial_id DESC";
        Database.RowMapper<TutorialSummary> map = r -> new TutorialSummary(r.getInt(1), r.getInt(2), r.getString(3), r.getString(4),
                r.getInt(5), r.getInt(6), Database.getDateTime(r, "generated_at"));
        return projectId == null ? db.query(sql, map) : db.query(sql, map, projectId);
    }

    public TutorialDocument load(int tutorialId) throws SQLException {
        var doc = db.queryFirst("SELECT tutorial_id, project_id, title, subtitle, options_json, generated_at FROM dbo.t_tutorial WHERE tutorial_id = ?", r -> {
            var d = new TutorialDocument();
            d.tutorialId = r.getInt(1);
            d.projectId = r.getInt(2);
            d.title = r.getString(3);
            d.subtitle = r.getString(4);
            d.optionsJson = r.getString(5);
            d.generatedAt = Database.getDateTime(r, "generated_at");
            return d;
        }, tutorialId);
        if (doc == null) return null;
        doc.steps.addAll(db.query("SELECT tutorial_step_id, chapter_no, chapter_title, step_no, step_label, title, step_kind, target_path, source_file_id, "
                + "is_generated, goal, operations_title, operations, body, code_block, code_language, explanation, check_point, pitfalls "
                + "FROM dbo.t_tutorial_step WHERE tutorial_id = ? ORDER BY step_no", r -> {
            var s = new TutorialStep();
            s.tutorialStepId = r.getInt(1);
            s.tutorialId = tutorialId;
            s.chapterNo = r.getInt(2);
            s.chapterTitle = r.getString(3);
            s.stepNo = r.getInt(4);
            s.stepLabel = r.getString(5);
            s.title = r.getString(6);
            s.kind = StepKind.parse(r.getString(7));
            s.targetPath = r.getString(8);
            s.sourceFileId = Database.getIntOrNull(r, "source_file_id");
            s.generated = r.getBoolean(10);
            s.goal = r.getString(11);
            s.operationsTitle = r.getString(12) == null ? TutorialStep.VSCODE_OPERATIONS : r.getString(12);
            splitLines(r.getString(13), s.operations);
            s.body = r.getString(14);
            s.codeBlock = r.getString(15);
            s.codeLanguage = r.getString(16);
            s.explanation = r.getString(17);
            splitLines(r.getString(18), s.checkPoints);
            splitLines(r.getString(19), s.pitfalls);
            return s;
        }, tutorialId));
        doc.terms.addAll(db.query("SELECT term, category, description FROM dbo.t_tutorial_term WHERE tutorial_id = ? ORDER BY tutorial_term_id",
                r -> new GlossaryEntry(r.getString(1), r.getString(2), r.getString(3)), tutorialId));
        return doc;
    }

    public boolean delete(int tutorialId) throws SQLException {
        return db.execute("DELETE FROM dbo.t_tutorial WHERE tutorial_id = ?", tutorialId) > 0;
    }

    /** 1 行 1 項目を改行でつなぐ（項目の中の改行は区切りと区別するため   に置き換える）。 */
    static String joinLines(List<String> items) {
        if (items.isEmpty()) return null;
        var sb = new StringBuilder();
        for (var item : items) {
            if (!sb.isEmpty()) sb.append('\n');
            sb.append(item.replace("\r\n", " ").replace('\n', ' '));
        }
        return sb.toString();
    }

    static void splitLines(String text, List<String> into) {
        if (text == null || text.isEmpty()) return;
        for (var line : text.split("\n", -1)) into.add(line.replace(' ', '\n'));
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
