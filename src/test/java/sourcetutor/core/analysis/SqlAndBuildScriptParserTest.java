package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import sourcetutor.TestSupport;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlAndBuildScriptParserTest {

    private static final String SQL = """
            /* CREATE TABLE ghost (x int) */
            CREATE DATABASE DemoDb;
            GO
            USE DemoDb;
            GO
            -- CREATE TABLE commented (a int)
            CREATE TABLE dbo.m_user
            (
                user_id   int IDENTITY(1,1) NOT NULL,
                user_name nvarchar(100) NOT NULL,
                note      nvarchar(max) NULL,
                dept_id   int NULL REFERENCES dbo.m_dept(dept_id),
                CONSTRAINT PK_m_user PRIMARY KEY (user_id)
            );
            GO
            CREATE TABLE [dbo].[m_dept] (dept_id int NOT NULL PRIMARY KEY, name nvarchar(50) NOT NULL);
            INSERT INTO dbo.m_dept VALUES (1, N'CREATE TABLE in string');
            CREATE OR ALTER VIEW dbo.v_user AS SELECT * FROM dbo.m_user;
            GO
            CREATE UNIQUE NONCLUSTERED INDEX IX_a ON dbo.m_user(user_name);
            """;

    @Test
    void tablesColumnsAndKeys() {
        var info = SqlScriptParser.parse(SQL, "db/01.sql");
        assertEquals(List.of("DemoDb"), info.databases);
        assertEquals(List.of("DemoDb"), info.usedDatabases);
        assertEquals(2, info.tables.size());
        var user = info.tables.get(0);
        assertEquals("dbo.m_user", user.name);
        assertEquals(4, user.columns.size());
        assertTrue(user.columns.get(0).identity);
        assertFalse(user.columns.get(0).nullable);
        assertEquals("nvarchar(max)", user.columns.get(2).type);
        assertEquals(List.of("user_id"), user.primaryKey);
        assertEquals(List.of("dbo.m_dept"), user.references);
        assertEquals(List.of("dept_id"), info.tables.get(1).primaryKey);
    }

    @Test
    void commentsAndStringsAreIgnored() {
        var info = SqlScriptParser.parse(SQL, "db/01.sql");
        assertTrue(info.tables.stream().noneMatch(t -> t.name.contains("ghost") || t.name.contains("commented")));
    }

    @Test
    void countsViewsIndexesInsertsAndBatches() {
        var info = SqlScriptParser.parse(SQL, "db/01.sql");
        assertEquals(List.of("dbo.v_user"), info.views);
        assertEquals(1, info.indexCount);
        assertEquals(1, info.insertCount);
        assertEquals(4, info.batchCount);
    }

    @Test
    void lineNumbers() {
        var info = SqlScriptParser.parse(SQL, "db/01.sql");
        assertEquals(7, info.tables.get(0).startLine);
        assertEquals(14, info.tables.get(0).endLine);
        assertEquals(9, info.tables.get(0).columns.get(0).line);
    }

    @Test
    void maskSqlKeepsLength() {
        var s = "SELECT 'a--b' -- c\n/* d */ x";
        assertEquals(s.length(), SqlScriptParser.maskSql(s).length());
        assertFalse(SqlScriptParser.maskSql(s).contains("d"));
    }

    @Test
    void materialSqlScripts() throws Exception {
        var info = SqlScriptParser.parse(Files.readString(TestSupport.MATERIAL.resolve("db/01_schema.sql")), "db/01_schema.sql");
        assertTrue(info.tables.size() > 10, "テーブルが少なすぎる: " + info.tables.size());
    }

    @Test
    void buildScriptJpackageOptions() {
        var info = BuildScriptParser.parse(TestSupport.sampleProject().get("build.ps1"), "build.ps1");
        assertTrue(info.usesJpackage);
        assertEquals("app-image", info.jpackageType);
        assertEquals("SampleApp", info.appName);
        assertEquals("com.example.app.Program", info.mainClass);
        assertEquals(List.of("java.base", "java.desktop", "java.sql", "jdk.localedata"), info.addModules);
        assertTrue(info.javaOptions.contains("-Dfile.encoding=UTF-8"));
        assertTrue(info.createsShortcut);
        assertTrue(info.mavenGoals.containsAll(List.of("clean", "package", "-DskipTests")));
        assertTrue(info.removesDistBeforeClean);
    }

    @Test
    void materialBuildScript() throws Exception {
        var info = BuildScriptParser.parse(Files.readString(TestSupport.MATERIAL.resolve("build.ps1")), "build.ps1");
        assertTrue(info.usesJpackage);
        assertEquals("app-image", info.jpackageType);
        assertEquals("WorkflowKikanJava", info.appName);
        assertTrue(info.addModules.contains("jdk.localedata"));
        assertTrue(info.addModules.contains("jdk.charsets"));
        assertTrue(info.addModules.contains("java.sql"));
        assertTrue(info.removesDistBeforeClean);
        assertTrue(info.createsShortcut);
        assertEquals("%LOCALAPPDATA%\\Programs\\WorkflowKikanJava", info.installDirectory);
        assertTrue(info.javaOptions.contains("-Djava.library.path=$APPDIR"));
    }

    @Test
    void commentsInPowerShellAreIgnored() {
        var info = BuildScriptParser.parse("# jpackage --type msi\nWrite-Host 'hi # not comment'", "x.ps1");
        assertFalse(info.usesJpackage);
        assertTrue(BuildScriptParser.stripComments("Write-Host 'a#b' # c").contains("a#b"));
    }

    @Test
    void scriptWithoutJpackage() {
        var info = BuildScriptParser.parse("mvn -q test", "test.ps1");
        assertFalse(info.usesJpackage);
        assertTrue(info.mavenGoals.contains("test"));
    }
}
