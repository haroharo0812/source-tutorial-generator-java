package sourcetutor.core.data;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionStringsTest {

    @Test
    void namedInstanceWithIntegratedSecurity() {
        var url = ConnectionStrings.toJdbcUrl(ConnectionStrings.DEFAULT);
        assertTrue(url.startsWith("jdbc:sqlserver://localhost;instanceName=SQLEXPRESS;"));
        assertTrue(url.contains("databaseName={SourceTutorJavaDb};"));
        assertTrue(url.contains("integratedSecurity=true;"));
        assertFalse(url.contains("password"));
    }

    @Test
    void portAndSqlLogin() {
        var url = ConnectionStrings.toJdbcUrl("Server=tcp:db.example,1433;Database=X;User ID=u;Password=p;Encrypt=True");
        assertTrue(url.startsWith("jdbc:sqlserver://db.example:1433;"));
        assertTrue(url.contains("user={u};password={p};"));
        assertTrue(url.contains("encrypt=true;"));
        assertFalse(url.contains("instanceName"));
    }

    @Test
    void aliasesAndQuotes() {
        var m = ConnectionStrings.parse("data source=(local); initial catalog=\"a;b\"; Trusted_Connection=yes");
        assertEquals("(local)", m.get("Data Source"));
        assertEquals("a;b", m.get("Initial Catalog"));
        assertEquals("yes", m.get("Integrated Security"));
    }

    @Test
    void withDatabaseAndDescribe() {
        var cs = ConnectionStrings.withDatabase(ConnectionStrings.DEFAULT, "Other");
        assertEquals("Other", ConnectionStrings.databaseOf(cs));
        assertEquals(".\\SQLEXPRESS / Other", ConnectionStrings.describe(cs));
    }

    @Test
    void explainHints() {
        assertTrue(Database.explain(new java.sql.SQLException("No suitable driver found for jdbc:x")).contains("JDBC ドライバー"));
        assertTrue(Database.explain(new java.sql.SQLException("This driver is not configured for integrated authentication. no mssql-jdbc_auth in java.library.path")).contains("DLL"));
        assertTrue(Database.explain(new java.sql.SQLException("The TCP/IP connection to the host localhost has failed.")).contains("TCP/IP"));
        assertTrue(Database.explain(new java.sql.SQLException("Cannot open database \"X\" requested by the login.")).contains("setup-database.ps1"));
    }

    @Test
    void splitBatches() {
        var batches = SqlScriptRunner.splitBatches("A\nGO\nB\n go \nC\nGOTO x\n");
        assertEquals(List.of("A\n", "B\n", "C\nGOTO x\n\n"), batches);
    }

    @Test
    void productionDatabaseCannotBeDropped() {
        assertThrows(IllegalArgumentException.class, () -> SqlScriptRunner.dropDatabase(ConnectionStrings.DEFAULT, SqlScriptRunner.PRODUCTION_DB));
    }

    @Test
    void appConfigDefault() {
        var c = AppConfig.of("Data Source=x;Initial Catalog=y");
        assertEquals("指定", c.source());
        assertTrue(AppConfig.load().connectionString().contains("Initial Catalog"));
    }
}
