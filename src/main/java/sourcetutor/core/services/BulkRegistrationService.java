package sourcetutor.core.services;

import sourcetutor.core.models.BulkModels.Candidate;
import sourcetutor.core.models.BulkModels.CandidateKind;
import sourcetutor.core.models.BulkModels.Progress;
import sourcetutor.core.models.BulkModels.Result;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.repositories.ProjectRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 親フォルダーの下にあるプロジェクトをまとめて登録する。
 *
 * 候補の判定（フォルダー 1 つずつ）:
 * <ol>
 *   <li>直下に pom.xml がある → そこが 1 プロジェクト。その下は掘らない。</li>
 *   <li>無ければ、指定の深さまで子フォルダーを先に調べる。子が候補になったら親は候補にしない
 *       （repos\clientA\proj1 と proj2 をまとめた clientA を 1 プロジェクトにしないため）。</li>
 *   <li>子から何も見つからなければ、配下に .java があればそのフォルダーを候補にする（ソースのみ）。</li>
 * </ol>
 * 登録は 1 件ずつ独立したトランザクション。1 件失敗しても止めず、理由を残して次へ進む。
 */
public final class BulkRegistrationService {
    private final RegistrationService registration;
    private final ProjectRepository projects;

    public BulkRegistrationService(RegistrationService registration, ProjectRepository projects) {
        this.registration = registration;
        this.projects = projects;
    }

    /** 候補を探す。 */
    public List<Candidate> findCandidates(Path parent, int depth, ScanOptions options) throws IOException {
        var list = new ArrayList<Candidate>();
        if (!Files.isDirectory(parent)) throw new IOException("フォルダーが見つかりません: " + parent);
        if (Files.isRegularFile(parent.resolve("pom.xml"))) {
            list.add(candidate(parent, parent.getFileName().toString(), CandidateKind.MAVEN));
        } else {
            for (var child : children(parent, options)) search(child, child.getFileName().toString(), Math.max(1, depth), options, list);
        }
        for (var c : list) {
            try {
                var existing = projects == null ? null : projects.findByRootPath(c.path);
                if (existing != null) {
                    c.alreadyRegistered = true;
                    c.selected = false;
                    c.note = "登録済み（番号 " + existing.projectId + "）";
                }
            } catch (SQLException ex) {
                c.note = "登録済みかどうかを確かめられませんでした: " + ex.getMessage();
            }
        }
        return list;
    }

    private boolean search(Path folder, String name, int depthLeft, ScanOptions options, List<Candidate> into) throws IOException {
        if (Files.isRegularFile(folder.resolve("pom.xml"))) {
            into.add(candidate(folder, name, CandidateKind.MAVEN));
            return true;
        }
        boolean found = false;
        if (depthLeft > 1) {
            for (var child : children(folder, options)) {
                found |= search(child, name + "\\" + child.getFileName(), depthLeft - 1, options, into);
            }
        }
        if (!found && containsJava(folder, options)) {
            into.add(candidate(folder, name, CandidateKind.SOURCE_ONLY));
            return true;
        }
        return found;
    }

    private static Candidate candidate(Path folder, String name, CandidateKind kind) {
        var c = new Candidate();
        c.path = folder.toAbsolutePath().normalize().toString();
        c.projectName = name;
        c.kind = kind;
        return c;
    }

    private static List<Path> children(Path folder, ScanOptions options) throws IOException {
        try (var s = Files.list(folder)) {
            return s.filter(Files::isDirectory)
                    .filter(p -> !options.excludeDirectories.contains(p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .sorted().toList();
        }
    }

    /** 配下に .java があるか（除外フォルダー（target・node_modules など）の中は見ない。見つけた時点で打ち切る）。 */
    static boolean containsJava(Path folder, ScanOptions options) throws IOException {
        var found = new boolean[]{false};
        Files.walkFileTree(folder, java.util.EnumSet.noneOf(java.nio.file.FileVisitOption.class), 12, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) {
                var name = dir.getFileName() == null ? "" : dir.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!dir.equals(folder) && (options.excludeDirectories.contains(name) || name.startsWith("."))) {
                    return java.nio.file.FileVisitResult.SKIP_SUBTREE;
                }
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) {
                if (file.getFileName().toString().endsWith(".java")) {
                    found[0] = true;
                    return java.nio.file.FileVisitResult.TERMINATE;
                }
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFileFailed(Path file, IOException exc) {
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
        return found[0];
    }

    /** 選んだ候補を順に登録する。中止しても、それまでに登録した分は残る。 */
    public List<Result> registerAll(List<Candidate> candidates, ScanOptions options, Consumer<Progress> progress, AtomicBoolean cancel) {
        var selected = candidates.stream().filter(c -> c.selected).toList();
        var results = new ArrayList<Result>();
        int i = 0;
        for (var c : selected) {
            i++;
            var r = new Result();
            r.projectName = c.projectName;
            r.path = c.path;
            if (cancel != null && cancel.get()) {
                r.skipped = true;
                r.message = "中止したため登録していません。";
                results.add(r);
                continue;
            }
            final int index = i;
            try {
                if (progress != null) progress.accept(new Progress(index, selected.size(), c.projectName, "読み込み中"));
                var analysis = registration.scanAndAnalyze(Path.of(c.path), c.projectName, options,
                        msg -> { if (progress != null) progress.accept(new Progress(index, selected.size(), c.projectName, msg)); }, cancel);
                if (progress != null) progress.accept(new Progress(index, selected.size(), c.projectName, "登録中"));
                r.projectId = registration.register(analysis, c.projectName, c.kind == CandidateKind.SOURCE_ONLY ? "一括登録（ソースのみ）" : "一括登録", null);
                r.fileCount = analysis.files.size();
                r.totalLines = analysis.totalLines();
                r.succeeded = true;
                r.message = "ファイル " + r.fileCount + " 件 / " + String.format("%,d", r.totalLines) + " 行";
            } catch (Exception ex) {
                r.succeeded = false;
                r.message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            }
            if (progress != null) progress.accept(new Progress(index, selected.size(), c.projectName, r.succeeded ? "完了" : "失敗: " + r.message));
            results.add(r);
        }
        return results;
    }
}
