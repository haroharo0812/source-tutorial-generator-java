package sourcetutor;

import sourcetutor.core.analysis.ProjectAnalyzer;
import sourcetutor.core.analysis.SourceScanner;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.ScanModels.ScanOptions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** テストで使う小さな道具（公式の控え・小さなプロジェクトの組み立て）。 */
public final class TestSupport {
    private TestSupport() { }

    /** 素材（読み込みの題材）の場所。 */
    public static final Path MATERIAL = Path.of("C:\\Users\\HideoA\\Desktop\\Calude\\expense-accounting-java");

    /** src/test/resources/official の控え。 */
    public static String official(String name) {
        try (var in = TestSupport.class.getResourceAsStream("/official/" + name)) {
            if (in == null) throw new IllegalStateException("控えが見つかりません: " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** パス → 本文 のファイルを一時フォルダーに書いて返す。 */
    public static Path writeProject(Path root, Map<String, String> files) {
        try {
            for (var e : files.entrySet()) {
                var p = root.resolve(e.getKey());
                Files.createDirectories(p.getParent());
                Files.writeString(p, e.getValue(), StandardCharsets.UTF_8);
            }
            return root;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** 書いて、読み込んで、解析する。 */
    public static AnalysisResult analyze(Path root, Map<String, String> files) {
        writeProject(root, files);
        var scan = new SourceScanner(ScanOptions.defaults()).scan(root, null, null);
        return ProjectAnalyzer.analyze(scan, "Sample");
    }

    /** 小さな Swing + JDBC の Maven プロジェクト。 */
    public static Map<String, String> sampleProject() {
        var m = new LinkedHashMap<String, String>();
        m.put("pom.xml", SAMPLE_POM);
        m.put("src/main/java/com/example/app/Program.java", """
                package com.example.app;

                import com.example.app.forms.MainForm;
                import javax.swing.SwingUtilities;

                /** アプリの入口。 */
                public final class Program {
                    private Program() { }

                    public static void main(String[] args) {
                        SwingUtilities.invokeLater(() -> new MainForm().setVisible(true));
                    }
                }
                """);
        m.put("src/main/java/com/example/app/forms/MainForm.java", """
                package com.example.app.forms;

                import com.example.app.win.FormBase;
                import com.example.core.services.OrderService;
                import com.example.core.models.Order;

                /** 注文の一覧画面。 */
                public class MainForm extends FormBase {
                    private final OrderService service = new OrderService();

                    public MainForm() {
                        setTitle("注文");
                        for (var o : service.list()) {
                            System.out.println(o.name());
                        }
                    }
                }
                """);
        m.put("src/main/java/com/example/app/win/FormBase.java", """
                package com.example.app.win;

                import javax.swing.JDialog;

                /** ダイアログの土台。 */
                public class FormBase extends JDialog {
                    public FormBase() {
                        setModal(true);
                    }
                }
                """);
        m.put("src/main/java/com/example/core/models/Order.java", """
                package com.example.core.models;

                import java.math.BigDecimal;

                /** 注文 1 件。 */
                public record Order(int id, String name, BigDecimal amount) { }
                """);
        m.put("src/main/java/com/example/core/models/Status.java", """
                package com.example.core.models;

                public enum Status { DRAFT, APPROVED, REJECTED }
                """);
        m.put("src/main/java/com/example/core/data/Database.java", """
                package com.example.core.data;

                import java.sql.Connection;
                import java.sql.DriverManager;
                import java.sql.SQLException;

                /** DB 接続。 */
                public final class Database {
                    private final String url;

                    public Database(String url) {
                        this.url = url;
                    }

                    public Connection open() throws SQLException {
                        return DriverManager.getConnection(url);
                    }
                }
                """);
        m.put("src/main/java/com/example/core/services/OrderService.java", """
                package com.example.core.services;

                import com.example.core.data.Database;
                import com.example.core.models.Order;
                import java.math.BigDecimal;
                import java.util.List;

                /** 注文の業務ロジック。 */
                public class OrderService {
                    private static final String SQL = \"""
                            SELECT id, name, amount
                            FROM dbo.t_order
                            \""";

                    public List<Order> list() {
                        return List.of(new Order(1, "A", BigDecimal.ONE));
                    }

                    public String describe(Object o) {
                        return switch (o) {
                            case Order x -> x.name();
                            default -> "?";
                        };
                    }
                }
                """);
        m.put("src/test/java/com/example/core/services/OrderServiceTest.java", """
                package com.example.core.services;

                import org.junit.jupiter.api.Test;

                import static org.junit.jupiter.api.Assertions.assertEquals;

                class OrderServiceTest {
                    @Test
                    void listReturnsOne() {
                        assertEquals(1, new OrderService().list().size());
                    }
                }
                """);
        m.put("src/main/resources/app.properties", "title=注文\nversion=1\n");
        m.put("db/01_schema.sql", """
                CREATE DATABASE SampleDb;
                GO
                USE SampleDb;
                GO
                CREATE TABLE dbo.t_order
                (
                    id     int IDENTITY(1,1) NOT NULL,
                    name   nvarchar(100) NOT NULL,
                    amount decimal(18, 2) NULL,
                    CONSTRAINT PK_t_order PRIMARY KEY (id)
                );
                GO
                """);
        m.put("build.ps1", """
                $mvn = 'mvn.cmd'
                & $mvn -q clean package -DskipTests
                Remove-Item 'target\\dist' -Recurse -Force
                $jp = @('--type', 'app-image', '--name', 'SampleApp', '--main-jar', 'sample.jar', '--main-class', 'com.example.app.Program')
                $jp += @('--add-modules', 'java.base,java.desktop,java.sql,jdk.localedata')
                & jpackage @jp --java-options '-Dfile.encoding=UTF-8'
                $shell = New-Object -ComObject WScript.Shell
                $lnk = $shell.CreateShortcut("$env:USERPROFILE\\Desktop\\Sample.lnk")
                """);
        m.put("README.md", "# Sample\n\n説明\n");
        m.put(".gitignore", "target/\n");
        return m;
    }

    public static final String SAMPLE_POM = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>sample-app</artifactId>
              <version>1.0.0</version>
              <name>サンプル</name>
              <properties>
                <maven.compiler.release>21</maven.compiler.release>
                <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
                <mssql.version>13.6.0</mssql.version>
              </properties>
              <dependencies>
                <dependency>
                  <groupId>com.microsoft.sqlserver</groupId>
                  <artifactId>mssql-jdbc</artifactId>
                  <version>${mssql.version}.jre11</version>
                </dependency>
                <dependency>
                  <groupId>org.junit.jupiter</groupId>
                  <artifactId>junit-jupiter</artifactId>
                  <version>5.13.4</version>
                  <scope>test</scope>
                </dependency>
              </dependencies>
              <build>
                <finalName>sample</finalName>
                <plugins>
                  <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <version>3.14.0</version>
                  </plugin>
                  <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-jar-plugin</artifactId>
                    <version>3.4.2</version>
                    <configuration>
                      <archive><manifest><mainClass>com.example.app.Program</mainClass></manifest></archive>
                    </configuration>
                  </plugin>
                </plugins>
              </build>
            </project>
            """;
}
