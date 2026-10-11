package sourcetutor.core.data;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 接続先などの設定。次の順に探し、最初に見つかったものを使う。
 * <ol>
 *   <li>起動オプション -Dsourcetutor.connection=...</li>
 *   <li>環境変数 SOURCETUTOR_CONNECTION</li>
 *   <li>作業フォルダー、またはアプリのフォルダーの appsettings.properties（connection=...）</li>
 *   <li>既定値（.\SQLEXPRESS の SourceTutorJavaDb に Windows 統合認証で接続）</li>
 * </ol>
 */
public final class AppConfig {
    public static final String FILE_NAME = "appsettings.properties";

    private final String connectionString;
    private final String source;

    private AppConfig(String connectionString, String source) {
        this.connectionString = connectionString;
        this.source = source;
    }

    public String connectionString() {
        return connectionString;
    }

    /** どこから読んだか（画面に出す）。 */
    public String source() {
        return source;
    }

    public static AppConfig of(String connectionString) {
        return new AppConfig(connectionString, "指定");
    }

    public static AppConfig load() {
        var prop = System.getProperty("sourcetutor.connection");
        if (prop != null && !prop.isBlank()) return new AppConfig(prop, "起動オプション");
        var env = System.getenv("SOURCETUTOR_CONNECTION");
        if (env != null && !env.isBlank()) return new AppConfig(env, "環境変数 SOURCETUTOR_CONNECTION");
        for (var dir : new Path[]{Path.of("").toAbsolutePath(), appDirectory()}) {
            if (dir == null) continue;
            var file = dir.resolve(FILE_NAME);
            if (!Files.isRegularFile(file)) continue;
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                var p = new Properties();
                p.load(r);
                var cs = p.getProperty("connection");
                if (cs != null && !cs.isBlank()) return new AppConfig(cs.strip(), file.toString());
            } catch (IOException ignored) {
                // 読めなければ既定値
            }
        }
        return new AppConfig(ConnectionStrings.DEFAULT, "既定値");
    }

    /** 実行中の JAR（または classes）の置き場所。 */
    public static Path appDirectory() {
        try {
            var location = AppConfig.class.getProtectionDomain().getCodeSource().getLocation();
            var path = Path.of(location.toURI());
            return Files.isDirectory(path) ? path : path.getParent();
        } catch (Exception ex) {
            return null;
        }
    }
}
