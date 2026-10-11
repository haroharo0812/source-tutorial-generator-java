package sourcetutor.app;

import sourcetutor.core.data.AppConfig;
import sourcetutor.core.export.ExportFormat;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.services.AppServices;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 画面を使わずに「登録 → 生成 → 書き出し」を 1 回で行うコマンド（samples/ の手順書を作るのに使う）。
 *
 * <pre>
 *   java -cp ... sourcetutor.app.SampleMaker --source &lt;フォルダー&gt; --name &lt;プロジェクト名&gt; --out &lt;書き出し先&gt; --file &lt;ファイル名&gt;
 *        [--exclude "samples;screenshots"]  中を見ないフォルダーを足す
 * </pre>
 * 同じフォルダーを登録済みなら、古い登録を消してから登録し直す。
 */
public final class SampleMaker {
    private SampleMaker() { }

    public static void main(String[] args) throws Exception {
        String source = null;
        String name = null;
        String out = "samples";
        String file = null;
        String exclude = "";
        for (int i = 0; i + 1 < args.length; i += 2) {
            switch (args[i]) {
                case "--source" -> source = args[i + 1];
                case "--name" -> name = args[i + 1];
                case "--out" -> out = args[i + 1];
                case "--file" -> file = args[i + 1];
                case "--exclude" -> exclude = args[i + 1];
                default -> throw new IllegalArgumentException("知らない引数: " + args[i]);
            }
        }
        if (source == null || name == null) {
            System.err.println("使い方: SampleMaker --source <フォルダー> --name <名前> [--out samples] [--file <ファイル名>] [--exclude a;b]");
            System.exit(2);
            return;
        }
        var app = new AppServices(AppConfig.load().connectionString());
        var error = app.db.testConnection();
        if (error != null) throw new IllegalStateException(error);
        var root = Path.of(source).toAbsolutePath().normalize();

        var existing = app.projects.findByRootPath(root.toString());
        while (existing != null) {
            app.projects.delete(existing.projectId);
            System.out.println("古い登録を消しました: " + existing.projectId);
            existing = app.projects.findByRootPath(root.toString());
        }

        var options = app.registration.loadScanOptions();
        if (!exclude.isBlank()) options.setExcludes(String.join(";", options.excludeDirectories) + ";" + exclude);
        long t0 = System.currentTimeMillis();
        var analysis = app.registration.scanAndAnalyze(root, name, options, null, null);
        long t1 = System.currentTimeMillis();
        int id = app.registration.register(analysis, name, "samples 用", null);
        long t2 = System.currentTimeMillis();
        var doc = app.tutorialService.generate(id, TutorialOptions.defaults(), null);
        long t3 = System.currentTimeMillis();
        var loaded = app.tutorials.load(doc.tutorialId);
        var dir = Path.of(out);
        var base = file == null ? "サンプル_" + name : file;
        var sizes = new StringBuilder();
        long t4 = System.currentTimeMillis();
        for (var f : ExportFormat.values()) {
            var p = f.write(loaded, dir, base);
            sizes.append(String.format("  %s %,d バイト%n", p.getFileName(), Files.size(p)));
        }
        long t5 = System.currentTimeMillis();
        System.out.printf("プロジェクト %d: %s（ファイル %,d 件 / %,d 行 / Java %,d 件）%n", id, name, analysis.files.size(), analysis.totalLines(), analysis.javaFileCount());
        System.out.printf("手順書 %d: %d 章 / %d 手順%n", doc.tutorialId, doc.chapterCount(), doc.stepCount());
        System.out.printf("時間: 読み込み+解析 %,d ms / 登録 %,d ms / 生成+保存 %,d ms / 書き出し 3 形式 %,d ms%n", t1 - t0, t2 - t1, t3 - t2, t5 - t4);
        System.out.print(sizes);
        for (var c : doc.chapters()) System.out.println("  " + c);
    }
}
