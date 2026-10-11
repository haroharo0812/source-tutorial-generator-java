package sourcetutor.core.repositories;

import sourcetutor.core.data.Database;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.DependencyKind;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.FileDependency;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.LogEntry;
import sourcetutor.core.models.ProjectSummary;
import sourcetutor.core.models.SourceFileRecord;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** 登録したソース（プロジェクト・ファイル・構造・依存・Maven の依存・ログ）の読み書き。 */
public final class ProjectRepository {
    private static final int BATCH = 500;

    private final Database db;

    public ProjectRepository(Database db) {
        this.db = db;
    }

    /**
     * pom.xml の依存・プラグイン 1 行。
     *
     * @param pomPath    どの pom.xml か
     * @param kind       dependency / plugin
     * @param groupId    groupId
     * @param artifactId artifactId
     * @param version    解決した版
     * @param rawVersion 書かれたままの版
     * @param scope      scope（プラグインは null）
     * @param purpose    用途
     */
    public record PackageRow(String pomPath, String kind, String groupId, String artifactId, String version,
                             String rawVersion, String scope, String purpose) {
        public String coordinates() {
            return groupId + ":" + artifactId;
        }
    }

    /** 1 トランザクションで全部登録する。戻り値はプロジェクトの番号。 */
    public int save(AnalysisResult result, String projectName, String note, Consumer<String> progress) throws SQLException {
        return db.inTransaction(con -> {
            report(progress, "プロジェクトを登録しています…");
            int projectId = Database.insertReturningId(con,
                    "INSERT INTO dbo.t_project (project_name, root_path, note, detected_kind, file_count, total_lines, total_bytes) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    projectName, result.rootPath, note, result.detectedKind, result.files.size(), result.totalLines(), result.totalBytes());

            report(progress, "ファイル " + result.files.size() + " 件を登録しています…");
            try (var ps = con.prepareStatement("INSERT INTO dbo.t_source_file (project_id, relative_path, file_name, extension, language, file_role, "
                    + "is_generated, generated_reason, owning_module, package_name, line_count, byte_size, sha256, content, teach_order, layer, summary) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                int n = 0;
                for (var f : result.files) {
                    Database.bind(ps, projectId, f.relativePath, f.fileName, f.extension, f.language.name(), f.role.name(),
                            f.generated, cut(f.generatedReason, 600), cut(f.owningModule, 400), f.java == null ? null : cut(f.java.packageName, 600),
                            f.lineCount, f.byteSize, f.sha256, f.content, f.teachOrder, f.layer.name(), cut(f.summary, 2000));
                    ps.addBatch();
                    if (++n % 100 == 0) ps.executeBatch();
                }
                ps.executeBatch();
            }
            var ids = new HashMap<String, Integer>();
            for (var row : Database.query(con, "SELECT source_file_id, relative_path FROM dbo.t_source_file WHERE project_id = ?",
                    r -> new Object[]{r.getInt(1), r.getString(2)}, projectId)) {
                ids.put((String) row[1], (Integer) row[0]);
            }
            for (var f : result.files) {
                f.sourceFileId = ids.getOrDefault(f.relativePath, 0);
                f.projectId = projectId;
            }

            report(progress, "構造（クラス・メソッド）を登録しています…");
            try (var ps = con.prepareStatement("INSERT INTO dbo.t_code_element (source_file_id, element_seq, parent_seq, element_kind, element_name, "
                    + "signature, modifiers, base_types, annotations, start_line, end_line, depth, doc_comment) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                int n = 0;
                for (var f : result.files) {
                    var flat = numberElements(f.elements);
                    for (var e : flat) {
                        Database.bind(ps, f.sourceFileId, e.seq, e.parentSeq, e.kind.name(), cut(e.name, 400), cut(e.signature, 2000),
                                cut(e.modifiers, 200), cut(String.join(", ", e.baseTypes), 1000), cut(String.join(" ", e.annotations), 600),
                                e.startLine, e.endLine, e.depth, cut(e.docComment, 2000));
                        ps.addBatch();
                        if (++n % BATCH == 0) ps.executeBatch();
                    }
                }
                ps.executeBatch();
            }

            report(progress, "依存関係を登録しています…");
            try (var ps = con.prepareStatement("INSERT INTO dbo.t_file_dependency (project_id, from_file_id, to_file_id, dependency_kind, detail) VALUES (?, ?, ?, ?, ?)")) {
                int n = 0;
                for (var d : result.dependencies) {
                    var from = ids.get(d.fromPath());
                    if (from == null) continue;
                    Database.bind(ps, projectId, from, d.toPath() == null ? null : ids.get(d.toPath()), d.kind().name(), cut(d.detail(), 2000));
                    ps.addBatch();
                    if (++n % BATCH == 0) ps.executeBatch();
                }
                ps.executeBatch();
            }

            try (var ps = con.prepareStatement("INSERT INTO dbo.t_project_package (project_id, pom_path, package_kind, group_id, artifact_id, "
                    + "package_version, raw_version, scope, purpose) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                for (var pom : result.poms) {
                    for (var d : pom.dependencies) {
                        Database.bind(ps, projectId, pom.path, "dependency", d.groupId, d.artifactId, d.version, d.rawVersion, d.scope, d.purpose);
                        ps.addBatch();
                    }
                    for (var p : pom.plugins) {
                        Database.bind(ps, projectId, pom.path, "plugin", p.groupId, p.artifactId, p.version, p.version, null,
                                sourcetutor.core.analysis.PomParser.pluginPurposeOf(p.artifactId));
                        ps.addBatch();
                    }
                }
                ps.executeBatch();
            }

            try (var ps = con.prepareStatement("INSERT INTO dbo.t_scan_log (project_id, log_level, category, message) VALUES (?, ?, ?, ?)")) {
                int n = 0;
                for (var log : result.logs) {
                    Database.bind(ps, projectId, log.level(), cut(log.category(), 60), cut(log.message(), 4000));
                    ps.addBatch();
                    if (++n >= 2000) break;
                }
                ps.executeBatch();
            }
            return projectId;
        });
    }

    /** 要素に通し番号を振って平らに並べる。 */
    static List<CodeElement> numberElements(List<CodeElement> roots) {
        var list = new ArrayList<CodeElement>();
        int[] seq = {0};
        for (var r : roots) number(r, 0, list, seq);
        return list;
    }

    private static void number(CodeElement e, int parentSeq, List<CodeElement> into, int[] seq) {
        e.seq = ++seq[0];
        e.parentSeq = parentSeq;
        into.add(e);
        for (var c : e.children) number(c, e.seq, into, seq);
    }

    private static void report(Consumer<String> progress, String message) {
        if (progress != null) progress.accept(message);
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    // =====================================================================
    // 読み出し
    // =====================================================================

    private static final String PROJECT_COLUMNS = "p.project_id, p.project_name, p.root_path, p.note, p.detected_kind, p.file_count, p.total_lines, "
            + "p.total_bytes, p.scanned_at, (SELECT COUNT(*) FROM dbo.t_tutorial t WHERE t.project_id = p.project_id) AS tutorial_count";

    private static ProjectSummary mapProject(ResultSet r) throws SQLException {
        var p = new ProjectSummary();
        p.projectId = r.getInt(1);
        p.projectName = r.getString(2);
        p.rootPath = r.getString(3);
        p.note = r.getString(4);
        p.detectedKind = r.getString(5);
        p.fileCount = r.getInt(6);
        p.totalLines = r.getInt(7);
        p.totalBytes = r.getLong(8);
        p.scannedAt = Database.getDateTime(r, "scanned_at");
        p.tutorialCount = r.getInt(10);
        return p;
    }

    public List<ProjectSummary> list() throws SQLException {
        return db.query("SELECT " + PROJECT_COLUMNS + " FROM dbo.t_project p ORDER BY p.project_id DESC", ProjectRepository::mapProject);
    }

    public ProjectSummary get(int projectId) throws SQLException {
        return db.queryFirst("SELECT " + PROJECT_COLUMNS + " FROM dbo.t_project p WHERE p.project_id = ?", ProjectRepository::mapProject, projectId);
    }

    /** 同じルートパスで登録済みのもの（無ければ null）。 */
    public ProjectSummary findByRootPath(String rootPath) throws SQLException {
        return db.queryFirst("SELECT TOP 1 " + PROJECT_COLUMNS + " FROM dbo.t_project p WHERE p.root_path = ? ORDER BY p.project_id DESC",
                ProjectRepository::mapProject, rootPath);
    }

    /** ファイルの一覧（教える順）。includeContent が false なら本文は読まない（一覧表示を軽くする）。 */
    public List<SourceFileRecord> getFiles(int projectId, boolean includeContent) throws SQLException {
        var sql = "SELECT source_file_id, project_id, relative_path, file_name, extension, language, file_role, is_generated, generated_reason, "
                + "owning_module, line_count, byte_size, sha256, " + (includeContent ? "content" : "CAST(NULL AS nvarchar(max)) AS content")
                + ", teach_order, layer, summary FROM dbo.t_source_file WHERE project_id = ? ORDER BY teach_order, relative_path";
        return db.query(sql, r -> {
            var f = new SourceFileRecord();
            f.sourceFileId = r.getInt(1);
            f.projectId = r.getInt(2);
            f.relativePath = r.getString(3);
            f.fileName = r.getString(4);
            f.extension = r.getString(5);
            f.language = LanguageKind.parse(r.getString(6));
            f.role = FileRole.parse(r.getString(7));
            f.generated = r.getBoolean(8);
            f.generatedReason = r.getString(9);
            f.owningModule = r.getString(10);
            f.lineCount = r.getInt(11);
            f.byteSize = r.getLong(12);
            f.sha256 = r.getString(13);
            f.content = r.getString(14);
            f.teachOrder = r.getInt(15);
            f.layer = CodeLayer.parse(r.getString(16));
            f.summary = r.getString(17);
            return f;
        }, projectId);
    }

    public String getContent(int sourceFileId) throws SQLException {
        return (String) db.scalar("SELECT content FROM dbo.t_source_file WHERE source_file_id = ?", sourceFileId);
    }

    /** 1 ファイルの構造（木に組み直したもの）。 */
    public List<CodeElement> getElements(int sourceFileId) throws SQLException {
        var flat = db.query("SELECT element_seq, parent_seq, element_kind, element_name, signature, modifiers, base_types, annotations, "
                + "start_line, end_line, depth, doc_comment FROM dbo.t_code_element WHERE source_file_id = ? ORDER BY element_seq", r -> {
            var e = new CodeElement(ElementKind.parse(r.getString(3)), r.getString(4));
            e.seq = r.getInt(1);
            e.parentSeq = r.getInt(2);
            e.signature = r.getString(5);
            e.modifiers = r.getString(6) == null ? "" : r.getString(6);
            var bases = r.getString(7);
            if (bases != null && !bases.isBlank()) e.baseTypes.addAll(Arrays.asList(bases.split(",\\s*")));
            var ann = r.getString(8);
            if (ann != null && !ann.isBlank()) e.annotations.addAll(Arrays.asList(ann.split(" ")));
            e.startLine = r.getInt(9);
            e.endLine = r.getInt(10);
            e.depth = r.getInt(11);
            e.docComment = r.getString(12);
            return e;
        }, sourceFileId);
        var bySeq = new LinkedHashMap<Integer, CodeElement>();
        var roots = new ArrayList<CodeElement>();
        for (var e : flat) {
            bySeq.put(e.seq, e);
            var parent = bySeq.get(e.parentSeq);
            if (e.parentSeq == 0 || parent == null) roots.add(e);
            else parent.children.add(e);
        }
        return roots;
    }

    public int countElements(int projectId) throws SQLException {
        return db.scalarInt("SELECT COUNT(*) FROM dbo.t_code_element e JOIN dbo.t_source_file f ON f.source_file_id = e.source_file_id WHERE f.project_id = ?", projectId);
    }

    /** 依存（パスで返す）。 */
    public List<FileDependency> getDependencies(int projectId) throws SQLException {
        return db.query("SELECT f1.relative_path, f2.relative_path, d.dependency_kind, d.detail FROM dbo.t_file_dependency d "
                        + "JOIN dbo.t_source_file f1 ON f1.source_file_id = d.from_file_id "
                        + "LEFT JOIN dbo.t_source_file f2 ON f2.source_file_id = d.to_file_id "
                        + "WHERE d.project_id = ? ORDER BY f1.teach_order, f1.relative_path",
                r -> new FileDependency(r.getString(1), r.getString(2), DependencyKind.parse(r.getString(3)), r.getString(4)), projectId);
    }

    public List<PackageRow> getPackages(int projectId) throws SQLException {
        return db.query("SELECT pom_path, package_kind, group_id, artifact_id, package_version, raw_version, scope, purpose "
                        + "FROM dbo.t_project_package WHERE project_id = ? ORDER BY pom_path, package_kind, project_package_id",
                r -> new PackageRow(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
                        r.getString(6), r.getString(7), r.getString(8)), projectId);
    }

    /** すべての登録済みプロジェクトの Maven 座標（groupId:artifactId → 使っている版）。⑦ で最新版を調べる対象。 */
    public Map<String, String> allMavenCoordinates() throws SQLException {
        var map = new LinkedHashMap<String, String>();
        for (var row : db.query("SELECT DISTINCT group_id, artifact_id, package_version FROM dbo.t_project_package ORDER BY group_id, artifact_id",
                r -> new String[]{r.getString(1), r.getString(2), r.getString(3)})) {
            map.putIfAbsent(row[0] + ":" + row[1], row[2] == null ? "" : row[2]);
        }
        return map;
    }

    public List<LogEntry> getLogs(int projectId) throws SQLException {
        return db.query("SELECT log_level, category, message FROM dbo.t_scan_log WHERE project_id = ? ORDER BY scan_log_id",
                r -> new LogEntry(r.getString(1), r.getString(2), r.getString(3)), projectId);
    }

    /** プロジェクトを消す（配下は ON DELETE CASCADE で一緒に消える）。消したら true。 */
    public boolean delete(int projectId) throws SQLException {
        return db.inTransaction(con -> deleteProject(con, projectId) > 0);
    }

    static int deleteProject(Connection con, int projectId) throws SQLException {
        Database.execute(con, "DELETE FROM dbo.t_scan_log WHERE project_id = ?", projectId);
        return Database.execute(con, "DELETE FROM dbo.t_project WHERE project_id = ?", projectId);
    }
}
