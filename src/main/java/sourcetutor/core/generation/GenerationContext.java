package sourcetutor.core.generation;

import sourcetutor.core.definitions.DefinitionCatalog;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.DependencyKind;
import sourcetutor.core.models.FileDependency;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.models.TutorialOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 手順書を作る間に何度も引く情報をまとめたもの（ファイル・依存の索引、公式の定義、指定）。 */
public final class GenerationContext {
    public final AnalysisResult analysis;
    public final DefinitionCatalog catalog;
    public final TutorialOptions options;
    private final Map<String, SourceFileRecord> files = new HashMap<>();
    private final Map<String, List<FileDependency>> dependenciesFrom = new HashMap<>();
    /** groupId の頭 → artifactId（import がどの依存の型かを見分ける）。 */
    private final Map<String, String> libraryPrefixes = new HashMap<>();

    public GenerationContext(AnalysisResult analysis, DefinitionCatalog catalog, TutorialOptions options) {
        this.analysis = analysis;
        this.catalog = catalog == null ? DefinitionCatalog.empty() : catalog;
        this.options = options == null ? TutorialOptions.defaults() : options;
        for (var f : analysis.files) files.put(f.relativePath, f);
        for (var d : analysis.dependencies) {
            if (d.kind() == DependencyKind.TYPE_REFERENCE) dependenciesFrom.computeIfAbsent(d.fromPath(), k -> new ArrayList<>()).add(d);
        }
        for (var pom : analysis.poms) {
            for (var d : pom.dependencies) libraryPrefixes.putIfAbsent(d.groupId, d.artifactId);
        }
        // groupId と Java のパッケージ名が違う代表的なもの
        libraryPrefixes.putIfAbsent("com.microsoft.aad.msal4j", "msal4j");
        libraryPrefixes.putIfAbsent("jakarta.mail", "angus-mail（Jakarta Mail）");
        libraryPrefixes.putIfAbsent("com.microsoft.sqlserver.jdbc", "mssql-jdbc");
        libraryPrefixes.putIfAbsent("org.junit.jupiter", "junit-jupiter");
        libraryPrefixes.putIfAbsent("com.fasterxml.jackson", "jackson");
    }

    public SourceFileRecord file(String path) {
        return files.get(path);
    }

    public List<FileDependency> dependenciesFrom(String path) {
        return dependenciesFrom.getOrDefault(path, List.of());
    }

    /** import した名前が、pom.xml のどの依存のものか（分からなければ null）。 */
    public String libraryOf(String importName) {
        String best = null;
        int bestLen = -1;
        for (var e : libraryPrefixes.entrySet()) {
            var prefix = e.getKey();
            if ((importName.equals(prefix) || importName.startsWith(prefix + ".")) && prefix.length() > bestLen) {
                best = e.getValue();
                bestLen = prefix.length();
            }
        }
        return best;
    }

    /** 教える順番でこのファイルより後に作る、依存先の型（この時点では未作成）。 */
    public List<String> unmetDependencies(SourceFileRecord file) {
        var list = new ArrayList<String>();
        for (var d : dependenciesFrom(file.relativePath)) {
            var to = files.get(d.toPath());
            if (to != null && to.teachOrder > file.teachOrder) list.add(d.detail());
        }
        return list;
    }
}
