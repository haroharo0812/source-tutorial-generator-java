package sourcetutor;

import sourcetutor.core.data.ConnectionStrings;
import sourcetutor.core.data.SqlScriptRunner;
import sourcetutor.core.services.AppServices;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * DB を使うテストの土台。本番（SourceTutorJavaDb）には触れず、SourceTutorJavaDb_Test を作り直して使う。
 * SQL Server に繋がらないときは、テストを飛ばさずに「失敗」として理由を出す（黙って通らないように）。
 */
public final class TestDb {
    private TestDb() { }

    public static final String NAME = "SourceTutorJavaDb_Test";

    public static String connectionString() {
        return ConnectionStrings.withDatabase(ConnectionStrings.DEFAULT, NAME);
    }

    /** DB を作り直して、サービス一式を返す。 */
    public static synchronized AppServices recreate() {
        try {
            SqlScriptRunner.dropDatabase(ConnectionStrings.DEFAULT, NAME);
            SqlScriptRunner.run(ConnectionStrings.DEFAULT, NAME, List.of(Path.of("db", "01_schema.sql"), Path.of("db", "02_seed_master.sql")));
        } catch (Exception ex) {
            fail("テスト用のデータベース " + NAME + " を作れませんでした（SQL Server 2022 Express の .\\SQLEXPRESS・TCP/IP・SQL Server Browser・"
                    + "統合認証の DLL（native フォルダー）を確かめてください）: " + ex.getMessage(), ex);
        }
        return new AppServices(connectionString());
    }
}
