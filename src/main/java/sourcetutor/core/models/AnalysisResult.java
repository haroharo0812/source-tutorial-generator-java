package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** ソースツリー全体を解析した結果。手順書の材料はすべてここに入る。 */
public final class AnalysisResult {
    public String projectName = "";
    public String rootPath = "";
    /** 「Java 25 / Swing / Maven / SQL Server」のような短い説明。 */
    public String detectedKind = "";
    public final List<SourceFileRecord> files = new ArrayList<>();
    public final List<FileDependency> dependencies = new ArrayList<>();
    public final List<PomInfo> poms = new ArrayList<>();
    public final List<SqlScriptInfo> sqlScripts = new ArrayList<>();
    public final List<BuildScriptInfo> buildScripts = new ArrayList<>();
    public final List<LogEntry> logs = new ArrayList<>();
    /** 使っている書き方 → 使っているファイル数。 */
    public final Map<JavaFeature, Integer> featureUsage = new LinkedHashMap<>();
    /** import している外部（自分のプロジェクト以外）の型・パッケージ → 使っているファイル数。 */
    public final Map<String, Integer> externalImports = new TreeMap<>();
    /** パッケージ名 → そのパッケージのファイル数。 */
    public final Map<String, Integer> packages = new TreeMap<>();
    /** 使っている Java のキーワード → 使っているファイル数。 */
    public final Map<String, Integer> keywordUsage = new TreeMap<>();
    /** 使っている演算子・区切り子 → 使っているファイル数。 */
    public final Map<String, Integer> operatorUsage = new TreeMap<>();
    /** Swing の画面を持つか。 */
    public boolean usesSwing;
    /** SQL Server（JDBC）を使うか。 */
    public boolean usesSqlServer;
    /** JUnit のテストを持つか。 */
    public boolean hasTests;
    public long elapsedMillis;

    /** 代表の pom.xml（ルートにあるもの。無ければ最初）。 */
    public PomInfo mainPom() {
        for (var p : poms) if (p.path.equals("pom.xml")) return p;
        return poms.isEmpty() ? null : poms.get(0);
    }

    /** 代表のビルドスクリプト（jpackage を使うもの）。 */
    public BuildScriptInfo jpackageScript() {
        for (var b : buildScripts) if (b.usesJpackage) return b;
        return null;
    }

    public SourceFileRecord file(String relativePath) {
        for (var f : files) if (f.relativePath.equalsIgnoreCase(relativePath)) return f;
        return null;
    }

    public int totalLines() {
        int n = 0;
        for (var f : files) n += f.lineCount;
        return n;
    }

    public long totalBytes() {
        long n = 0;
        for (var f : files) n += f.byteSize;
        return n;
    }

    /** Java のファイル数。 */
    public int javaFileCount() {
        int n = 0;
        for (var f : files) if (f.language == LanguageKind.JAVA) n++;
        return n;
    }

    /** Java の release（読めなければ 0）。 */
    public int javaRelease() {
        var pom = mainPom();
        return pom == null ? 0 : pom.javaReleaseNumber();
    }
}
