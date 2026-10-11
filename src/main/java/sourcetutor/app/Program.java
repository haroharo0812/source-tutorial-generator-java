package sourcetutor.app;

import sourcetutor.app.forms.BulkRegisterDialog;
import sourcetutor.core.data.AppConfig;
import sourcetutor.core.services.AppServices;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;

/**
 * 起動の入口。
 *
 * <pre>
 *   （引数なし）        メイン画面
 *   --bulk              一括登録の画面だけを開く
 *   --shots &lt;フォルダー&gt; 全タブと一括登録・全消去の確認画面を順に開いて PNG に撮り、終了する（動作確認用）
 * </pre>
 */
public final class Program {
    private Program() { }

    public static void main(String[] args) {
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> logFatal(ex));
        var config = AppConfig.load();
        var services = new AppServices(config.connectionString());
        String shots = null;
        boolean bulk = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--shots") && i + 1 < args.length) shots = args[++i];
            if (args[i].equals("--bulk")) bulk = true;
        }
        final var shotDir = shots;
        final boolean bulkOnly = bulk;
        SwingUtilities.invokeLater(() -> {
            UiTheme.install();
            var error = services.db.testConnection();
            if (error != null) {
                JOptionPane.showMessageDialog(null, "データベースに接続できませんでした。\n\n" + error + "\n\n接続先: " + config.connectionString()
                                + "（" + config.source() + "）\n変えるときは appsettings.properties に connection=... を書きます。",
                        "ソースコード解説手順書ジェネレーター (Java版)", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
                return;
            }
            if (bulkOnly) {
                var d = new BulkRegisterDialog(null, services, false);
                d.setIconImages(AppIcon.images());
                d.setVisible(true);
                System.exit(0);
                return;
            }
            var frame = new MainFrame(services);
            frame.setVisible(true);
            if (shotDir != null) new ScreenshotRunner(frame, services, Path.of(shotDir)).start();
        });
    }

    /** 画面に出せない段階の例外をファイルに残す。 */
    static void logFatal(Throwable ex) {
        try {
            var dir = AppConfig.appDirectory();
            var path = (dir == null ? Path.of(".") : dir).resolve("error.log");
            var sw = new StringWriter();
            ex.printStackTrace(new PrintWriter(sw));
            Files.writeString(path, "---- " + LocalDateTime.now() + " ----\n" + sw + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            // 書けなくても続ける
        }
    }
}
