package sourcetutor.core.services;

import sourcetutor.core.analysis.ProjectAnalyzer;
import sourcetutor.core.analysis.SourceScanner;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.repositories.MasterRepository;
import sourcetutor.core.repositories.ProjectRepository;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** ① ソース登録の入口: フォルダーを読み込んで解析し、DB に登録する。 */
public final class RegistrationService {
    private final ProjectRepository projects;
    private final MasterRepository master;

    public RegistrationService(ProjectRepository projects, MasterRepository master) {
        this.projects = projects;
        this.master = master;
    }

    /** 設定（m_setting）から走査の条件を作る。DB に繋がらなければ既定値。 */
    public ScanOptions loadScanOptions() {
        var o = ScanOptions.defaults();
        try {
            var s = master.getSettings();
            if (s.containsKey("scan.include_extensions")) o.setExtensions(s.get("scan.include_extensions"));
            if (s.containsKey("scan.exclude_directories")) o.setExcludes(s.get("scan.exclude_directories"));
            if (s.containsKey("scan.binary_roots")) o.setBinaryRoots(s.get("scan.binary_roots"));
            o.maxFileKb = MasterRepository.getInt(s, "scan.max_file_kb", o.maxFileKb);
        } catch (SQLException ignored) {
            // 既定値のまま
        }
        return o;
    }

    /** 読み込んで解析する（DB にはまだ書かない）。 */
    public AnalysisResult scanAndAnalyze(Path folder, String projectName, ScanOptions options, Consumer<String> progress, AtomicBoolean cancel) {
        var scan = new SourceScanner(options).scan(folder, progress, cancel);
        if (progress != null) progress.accept("解析しています…（" + scan.files.size() + " 件）");
        var name = projectName == null || projectName.isBlank() ? folder.toAbsolutePath().normalize().getFileName().toString() : projectName.strip();
        return ProjectAnalyzer.analyze(scan, name);
    }

    /** 解析結果を登録する。戻り値はプロジェクトの番号。 */
    public int register(AnalysisResult result, String projectName, String note, Consumer<String> progress) throws SQLException {
        var name = projectName == null || projectName.isBlank() ? result.projectName : projectName.strip();
        return projects.save(result, name, note, progress);
    }

    /** 保存した本文から解析し直す（④ で手順書を作る前に呼ぶ）。 */
    public AnalysisResult rebuildFromDatabase(int projectId) throws SQLException {
        var project = projects.get(projectId);
        if (project == null) throw new IllegalArgumentException("プロジェクト " + projectId + " が見つかりません。");
        var files = projects.getFiles(projectId, true);
        var result = ProjectAnalyzer.analyze(files, project.projectName, project.rootPath);
        // 解析し直しても DB の番号は変わらない（手順から登録済みのファイルを指せるように）
        return result;
    }
}
