package sourcetutor.core.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * db/*.sql を GO で区切って順に流す（sqlcmd を使わずにデータベースを作るため。テストと初期設定で使う）。
 *
 * スクリプトの中のデータベース名（SourceTutorJavaDb）は、渡した名前に置き換えて流せる。
 * テストでは SourceTutorJavaDb_Test に置き換えて、本番のデータベースに触れないようにする。
 */
public final class SqlScriptRunner {
    private SqlScriptRunner() { }

    public static final String PRODUCTION_DB = "SourceTutorJavaDb";

    /** GO だけの行で区切る。 */
    public static List<String> splitBatches(String script) {
        var list = new ArrayList<String>();
        var sb = new StringBuilder();
        for (var line : script.split("\\R", -1)) {
            if (line.strip().equalsIgnoreCase("GO")) {
                if (!sb.toString().isBlank()) list.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(line).append('\n');
            }
        }
        if (!sb.toString().isBlank()) list.add(sb.toString());
        return list;
    }

    /**
     * スクリプトを流す。
     *
     * @param connectionString 接続先（データベース名は master に差し替えて接続する）
     * @param databaseName     作る・使うデータベースの名前
     * @param scripts          流すファイル（順番どおり）
     */
    public static void run(String connectionString, String databaseName, List<Path> scripts) throws IOException, SQLException {
        var url = ConnectionStrings.toJdbcUrl(ConnectionStrings.withDatabase(connectionString, "master"));
        try (Connection con = DriverManager.getConnection(url)) {
            for (var path : scripts) {
                var text = Files.readString(path, StandardCharsets.UTF_8);
                if (!text.isEmpty() && text.charAt(0) == '﻿') text = text.substring(1);
                if (!databaseName.equals(PRODUCTION_DB)) text = text.replace(PRODUCTION_DB, databaseName);
                for (var batch : splitBatches(text)) {
                    try (var st = con.createStatement()) {
                        st.setQueryTimeout(Database.COMMAND_TIMEOUT_SECONDS);
                        st.execute(batch);
                    }
                }
            }
        }
    }

    /** データベースを消す（テストの後片付け用。使用中の接続は切る）。 */
    public static void dropDatabase(String connectionString, String databaseName) throws SQLException {
        if (databaseName.equals(PRODUCTION_DB)) throw new IllegalArgumentException("本番のデータベースは消せません。");
        var url = ConnectionStrings.toJdbcUrl(ConnectionStrings.withDatabase(connectionString, "master"));
        try (var con = DriverManager.getConnection(url); var st = con.createStatement()) {
            st.execute("IF DB_ID('" + databaseName.replace("'", "''") + "') IS NOT NULL BEGIN "
                    + "ALTER DATABASE [" + databaseName.replace("]", "]]") + "] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; "
                    + "DROP DATABASE [" + databaseName.replace("]", "]]") + "]; END");
        }
    }
}
