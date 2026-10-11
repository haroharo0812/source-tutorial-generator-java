package sourcetutor.core.analysis;

import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.DependencyKind;
import sourcetutor.core.models.FileDependency;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.LogEntry;
import sourcetutor.core.models.SourceFileRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * ファイル間の依存を作り、教える順番（teachOrder）を決める。
 *
 * 型の参照は「名前の一致」で推測する（コンパイラーではないので型の解決はしない）。
 * 次の順に探し、最初に見つかったものを採る。
 * <ol>
 *   <li>単独の import（import kikan.core.models.Request;）</li>
 *   <li>同じパッケージの型</li>
 *   <li>* の import（import kikan.core.models.*;）のパッケージの型</li>
 * </ol>
 * 教える順番は「層 → 層の中は依存先が先（トポロジカルソート）」。
 * 手順書の章は層単位で切るので、全体を 1 回でソートすると章と手順番号がねじれる。必ず層を優先する。
 */
public final class DependencyAnalyzer {
    private DependencyAnalyzer() { }

    /** 型の索引。 */
    public static final class TypeIndex {
        /** 完全修飾名 → ファイル。入れ子の型は Outer.Inner の形でも引ける。 */
        final Map<String, SourceFileRecord> byQualifiedName = new HashMap<>();
        /** パッケージ → そのパッケージの型の単純名 → ファイル。 */
        final Map<String, Map<String, SourceFileRecord>> byPackage = new HashMap<>();

        public SourceFileRecord find(String qualifiedName) {
            return byQualifiedName.get(qualifiedName);
        }

        public boolean isProjectPackage(String pkg) {
            return byPackage.containsKey(pkg);
        }

        public int size() {
            return byQualifiedName.size();
        }
    }

    public static TypeIndex buildIndex(List<SourceFileRecord> files) {
        var index = new TypeIndex();
        for (var f : files) {
            if (f.language != LanguageKind.JAVA || f.java == null || f.generated) continue;
            var pkg = f.java.packageName;
            for (var t : f.java.types) addType(index, f, pkg, "", t);
        }
        return index;
    }

    private static void addType(TypeIndex index, SourceFileRecord file, String pkg, String outer, CodeElement type) {
        if (!type.kind.isType()) return;
        var local = outer.isEmpty() ? type.name : outer + "." + type.name;
        index.byQualifiedName.putIfAbsent(pkg.isEmpty() ? local : pkg + "." + local, file);
        if (outer.isEmpty()) index.byPackage.computeIfAbsent(pkg, k -> new HashMap<>()).putIfAbsent(type.name, file);
        for (var c : type.children) addType(index, file, pkg, local, c);
    }

    /** Java の型参照の依存を作る。 */
    public static void buildTypeDependencies(AnalysisResult result, TypeIndex index) {
        for (var f : result.files) {
            if (f.language != LanguageKind.JAVA || f.java == null || f.generated) continue;
            var syntax = f.java;
            var resolved = new LinkedHashMap<SourceFileRecord, Set<String>>();
            var explicit = new HashMap<String, String>();
            var wildcards = new ArrayList<String>();
            for (var imp : syntax.imports) {
                if (imp.module()) continue;
                if (imp.isStatic()) {
                    // import static a.b.Type.member; → a.b.Type を使っている
                    var owner = imp.wildcard() ? imp.name() : imp.name().substring(0, Math.max(0, imp.name().lastIndexOf('.')));
                    var target = index.find(owner);
                    if (target != null && target != f) {
                        resolved.computeIfAbsent(target, k -> new LinkedHashSet<>()).add(FileClassifier.simpleTypeName(owner));
                    } else if (target == null) {
                        result.externalImports.merge(owner, 1, Integer::sum);
                    }
                    continue;
                }
                if (imp.wildcard()) {
                    wildcards.add(imp.name());
                    if (!index.isProjectPackage(imp.name()) && index.find(imp.name()) == null) {
                        result.externalImports.merge(imp.name() + ".*", 1, Integer::sum);
                    }
                    continue;
                }
                explicit.put(imp.simpleName(), imp.name());
                var target = index.find(imp.name());
                if (target == null) result.externalImports.merge(imp.name(), 1, Integer::sum);
            }
            var samePackage = index.byPackage.getOrDefault(syntax.packageName, Map.of());
            var ownNames = new LinkedHashSet<String>();
            for (var t : syntax.allTypes()) ownNames.add(t.name);

            for (var name : syntax.referencedNames) {
                SourceFileRecord target = null;
                var fq = explicit.get(name);
                if (fq != null) {
                    target = index.find(fq);
                    if (target == null) continue; // 外部の型
                } else if (ownNames.contains(name)) {
                    continue;
                } else {
                    target = samePackage.get(name);
                    if (target == null) {
                        for (var w : wildcards) {
                            target = index.find(w + "." + name);
                            if (target != null) break;
                        }
                    }
                }
                if (target == null || target == f) continue;
                resolved.computeIfAbsent(target, k -> new LinkedHashSet<>()).add(name);
            }
            for (var e : resolved.entrySet()) {
                result.dependencies.add(new FileDependency(f.relativePath, e.getKey().relativePath, DependencyKind.TYPE_REFERENCE,
                        String.join(", ", e.getValue())));
            }
        }
    }

    /** 教える順番を付ける（1 から）。 */
    public static void assignTeachOrder(AnalysisResult result) {
        var byPath = new HashMap<String, SourceFileRecord>();
        for (var f : result.files) byPath.put(f.relativePath, f);
        var deps = new HashMap<SourceFileRecord, Set<SourceFileRecord>>();
        for (var d : result.dependencies) {
            if (d.kind() != DependencyKind.TYPE_REFERENCE || d.toPath() == null) continue;
            var from = byPath.get(d.fromPath());
            var to = byPath.get(d.toPath());
            if (from == null || to == null || from == to) continue;
            deps.computeIfAbsent(from, k -> new LinkedHashSet<>()).add(to);
        }

        int order = 1;
        int cycles = 0;
        for (var layer : CodeLayer.values()) {
            var members = new ArrayList<SourceFileRecord>();
            for (var f : result.files) if (f.layer == layer) members.add(f);
            if (members.isEmpty()) continue;
            var memberSet = new LinkedHashSet<>(members);
            // 同じ層の中の依存だけで数える
            var remaining = new HashMap<SourceFileRecord, Integer>();
            var dependents = new HashMap<SourceFileRecord, List<SourceFileRecord>>();
            for (var f : members) {
                int count = 0;
                for (var to : deps.getOrDefault(f, Set.of())) {
                    if (!memberSet.contains(to)) continue;
                    count++;
                    dependents.computeIfAbsent(to, k -> new ArrayList<>()).add(f);
                }
                remaining.put(f, count);
            }
            Comparator<SourceFileRecord> byPathOrder = Comparator.comparing(f -> sortKey(f.relativePath));
            var ready = new TreeSet<>(byPathOrder);
            for (var f : members) if (remaining.get(f) == 0) ready.add(f);
            var done = new LinkedHashSet<SourceFileRecord>();
            while (done.size() < members.size()) {
                if (ready.isEmpty()) {
                    // 循環している（どれも何かを待っている）。残りのうち「まだ待っている数」が一番少ないものから進める
                    SourceFileRecord pick = null;
                    for (var m : members) {
                        if (done.contains(m)) continue;
                        if (pick == null || remaining.get(m) < remaining.get(pick)
                                || remaining.get(m).equals(remaining.get(pick)) && byPathOrder.compare(m, pick) < 0) pick = m;
                    }
                    if (pick == null) break;
                    remaining.put(pick, 0);
                    ready.add(pick);
                    cycles++;
                }
                var f = ready.pollFirst();
                if (!done.add(f)) continue;
                f.teachOrder = order++;
                for (var d : dependents.getOrDefault(f, List.of())) {
                    if (done.contains(d)) continue;
                    int left = remaining.merge(d, -1, Integer::sum);
                    if (left == 0) ready.add(d);
                }
            }
        }
        if (cycles > 0) {
            result.logs.add(LogEntry.warn("依存", "互いに参照し合う型（循環）が " + cycles + " か所ありました。待ちの少ないものから順に並べています。"));
        }
        result.files.sort(Comparator.comparingInt(f -> f.teachOrder));
    }

    /** 並べ替え用のキー（フォルダーの浅いものを先、同じフォルダーは名前順）。 */
    static String sortKey(String path) {
        var lower = path.toLowerCase();
        int depth = (int) lower.chars().filter(c -> c == '/').count();
        int slash = lower.lastIndexOf('/');
        var folder = slash < 0 ? "" : lower.substring(0, slash);
        return folder + "\u0000" + String.format("%03d", depth) + lower.substring(slash + 1);
    }

    /**
     * この手順の時点でまだ作っていない、依存先の型（後の手順で作るもの）。
     * 「確認」に「この時点ではエラーになる」と書くために使う。
     */
    public static List<String> findUnmet(AnalysisResult result, SourceFileRecord file) {
        var list = new ArrayList<String>();
        for (var d : result.dependencies) {
            if (d.kind() != DependencyKind.TYPE_REFERENCE || !d.fromPath().equals(file.relativePath)) continue;
            var to = result.file(d.toPath());
            if (to != null && to.teachOrder > file.teachOrder) list.add(d.detail());
        }
        return list;
    }
}
