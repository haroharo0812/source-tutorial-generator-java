package sourcetutor.core.analysis;

import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.DependencyKind;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.FileDependency;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.LogEntry;
import sourcetutor.core.models.PomInfo;
import sourcetutor.core.models.ScanModels.ScanResult;
import sourcetutor.core.models.SourceFileRecord;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 読み込んだファイル一式を解析して {@link AnalysisResult} にまとめる入口。
 *
 * 流れ: 1 ファイルずつ解析（Java / pom.xml / .sql / ビルドスクリプト）→ 役割 → 継承をたどって画面かどうかを決める →
 * 自動生成の判定 → 層 → 依存 → 教える順番 → 全体の集計。
 */
public final class ProjectAnalyzer {
    private ProjectAnalyzer() { }

    /** 走査結果から解析する。 */
    public static AnalysisResult analyze(ScanResult scan, String projectName) {
        var records = new ArrayList<SourceFileRecord>();
        for (var s : scan.files) {
            var f = new SourceFileRecord();
            f.relativePath = s.relativePath;
            f.fileName = s.fileName;
            f.extension = s.extension;
            f.byteSize = s.byteSize;
            f.sha256 = s.sha256;
            f.content = s.content;
            f.lineCount = s.lineCount;
            records.add(f);
        }
        var result = analyze(records, projectName, scan.rootPath);
        result.logs.addAll(0, scan.logs);
        return result;
    }

    /** 登録済みのファイル（DB から読み戻したもの）を解析し直す。 */
    public static AnalysisResult analyze(List<SourceFileRecord> files, String projectName, String rootPath) {
        long started = System.currentTimeMillis();
        var result = new AnalysisResult();
        result.projectName = projectName == null ? "" : projectName;
        result.rootPath = rootPath == null ? "" : rootPath;
        result.files.addAll(files);

        // 1) 1 ファイルずつ解析（Java は数が多いので並列に）
        result.files.parallelStream().forEach(f -> {
            f.language = FileClassifier.languageOf(f.fileName);
            f.elements.clear();
            if (f.language == LanguageKind.JAVA && f.content != null) {
                try {
                    f.java = JavaParser.parse(f.content, f.fileName);
                } catch (RuntimeException ex) {
                    f.java = null;
                }
            }
        });
        for (var f : result.files) {
            if (f.language == LanguageKind.JAVA && f.content != null && f.java == null) {
                result.logs.add(LogEntry.error("解析", f.relativePath + " の構造を読み取れませんでした。本文はそのまま手順書に載せます。"));
            }
            if (f.java != null && !f.java.warnings.isEmpty()) {
                result.logs.add(LogEntry.warn("解析", f.relativePath + ": " + String.join(" / ", f.java.warnings)));
            }
        }

        // 2) pom.xml・SQL・ビルドスクリプト
        for (var f : result.files) {
            if (f.content == null) continue;
            if (f.fileName.equalsIgnoreCase("pom.xml")) {
                var pom = PomParser.parse(f.content, f.relativePath);
                result.poms.add(pom);
                if (pom.parseWarning != null) result.logs.add(LogEntry.warn("pom.xml", f.relativePath + ": " + pom.parseWarning));
            } else if (f.language == LanguageKind.SQL) {
                result.sqlScripts.add(SqlScriptParser.parse(f.content, f.relativePath));
            }
        }
        var buildScripts = new HashMap<String, Boolean>();
        for (var f : result.files) {
            if (f.content == null) continue;
            if (f.language == LanguageKind.POWERSHELL || f.language == LanguageKind.BATCH || f.language == LanguageKind.SHELL) {
                var info = BuildScriptParser.parse(f.content, f.relativePath);
                boolean isBuild = info.usesJpackage || !info.mavenGoals.isEmpty() && f.fileName.toLowerCase(Locale.ROOT).startsWith("build");
                if (isBuild) {
                    result.buildScripts.add(info);
                    buildScripts.put(f.relativePath, true);
                }
            }
        }

        // 3) 自動生成の判定（pom.xml の maven-dependency-plugin がコピーする先も含む）
        var copyTargets = dependencyCopyTargets(result.poms);
        for (var f : result.files) {
            var reason = FileClassifier.generatedReason(f.relativePath);
            if (reason == null) {
                for (var e : copyTargets.entrySet()) {
                    if (f.relativePath.startsWith(e.getKey() + "/") && f.language == LanguageKind.BINARY) {
                        reason = e.getValue();
                        break;
                    }
                }
            }
            f.generated = reason != null;
            f.generatedReason = reason;
        }

        // 4) 役割（継承をたどって、画面の土台を継承したものも画面とみなす）
        for (var f : result.files) {
            if (f.generated) {
                f.role = FileRole.GENERATED;
            } else if (f.language == LanguageKind.JAVA) {
                f.role = FileClassifier.javaRole(f);
            } else {
                f.role = FileClassifier.nonJavaRole(f, buildScripts.containsKey(f.relativePath));
            }
        }
        var index = DependencyAnalyzer.buildIndex(result.files);
        resolveInheritedRoles(result, index);

        // 5) 所属プロジェクト・層・構造・要約
        for (var f : result.files) {
            f.owningModule = owningModule(result.poms, f.relativePath, result.projectName);
            f.layer = FileClassifier.layerOf(f);
            if (f.java != null) {
                f.elements.addAll(f.java.types);
            } else if (f.language == LanguageKind.SQL) {
                for (var s : result.sqlScripts) {
                    if (!s.path.equals(f.relativePath)) continue;
                    for (var t : s.tables) {
                        var e = new CodeElement(ElementKind.SQL_TABLE, t.name);
                        e.startLine = t.startLine;
                        e.endLine = t.endLine;
                        e.signature = "CREATE TABLE " + t.name + "（列 " + t.columns.size() + "）";
                        for (var c : t.columns) {
                            var ce = new CodeElement(ElementKind.SQL_COLUMN, c.name);
                            ce.signature = c.name + " " + c.type + (c.nullable ? "" : " NOT NULL") + (c.identity ? " IDENTITY" : "");
                            ce.startLine = c.line;
                            ce.endLine = c.line;
                            ce.depth = 1;
                            e.children.add(ce);
                        }
                        f.elements.add(e);
                    }
                }
            }
            f.summary = FileClassifier.summarize(f);
        }

        // 6) 依存と教える順番
        DependencyAnalyzer.buildTypeDependencies(result, index);
        for (var pom : result.poms) {
            for (var d : pom.dependencies) {
                result.dependencies.add(new FileDependency(pom.path, null, DependencyKind.MAVEN_DEPENDENCY, d.gav() + "（" + d.scope + "）"));
            }
            for (var p : pom.plugins) {
                result.dependencies.add(new FileDependency(pom.path, null, DependencyKind.MAVEN_PLUGIN, p.toString()));
            }
        }
        DependencyAnalyzer.assignTeachOrder(result);

        // 7) 全体の集計
        aggregate(result);
        result.elapsedMillis = System.currentTimeMillis() - started;
        result.logs.add(LogEntry.info("解析", "ファイル " + result.files.size() + " 件（Java " + result.javaFileCount() + " 件・"
                + String.format("%,d", result.totalLines()) + " 行）・型 " + index.size() + " 個・依存 " + result.dependencies.size()
                + " 件を解析しました（" + result.elapsedMillis + " ミリ秒）。"));
        return result;
    }

    /** 継承元が「画面」「画面部品」なら、継承先も同じ役割にする（FormBase extends JDialog → XxxForm extends FormBase）。 */
    private static void resolveInheritedRoles(AnalysisResult result, DependencyAnalyzer.TypeIndex index) {
        boolean changed = true;
        for (int round = 0; round < 10 && changed; round++) {
            changed = false;
            for (var f : result.files) {
                if (f.java == null || f.role != FileRole.CLASS && f.role != FileRole.EXCEPTION) continue;
                var main = FileClassifier.mainType(f);
                if (main == null || main.kind != ElementKind.CLASS) continue;
                for (var b : main.baseTypes) {
                    var base = resolve(f, FileClassifier.simpleTypeName(b), index);
                    if (base == null || base == f) continue;
                    if (base.role == FileRole.SWING_WINDOW || base.role == FileRole.SWING_COMPONENT) {
                        f.role = base.role;
                        changed = true;
                        break;
                    }
                    if (base.role == FileRole.EXCEPTION && f.role != FileRole.EXCEPTION) {
                        f.role = FileRole.EXCEPTION;
                        changed = true;
                        break;
                    }
                }
            }
        }
    }

    private static SourceFileRecord resolve(SourceFileRecord from, String simple, DependencyAnalyzer.TypeIndex index) {
        var syntax = from.java;
        for (var imp : syntax.imports) {
            if (!imp.wildcard() && !imp.isStatic() && !imp.module() && imp.simpleName().equals(simple)) return index.find(imp.name());
        }
        var same = index.byPackage.getOrDefault(syntax.packageName, Map.of()).get(simple);
        if (same != null) return same;
        for (var imp : syntax.imports) {
            if (imp.wildcard()) {
                var t = index.find(imp.name() + "." + simple);
                if (t != null) return t;
            }
        }
        return null;
    }

    /**
     * maven-dependency-plugin の copy / copy-dependencies が書き出す先（プロジェクト内のフォルダー）。
     * ${project.basedir}/native のように書かれていれば native の中身はビルドが取ってくるもの。
     */
    static Map<String, String> dependencyCopyTargets(List<PomInfo> poms) {
        var map = new HashMap<String, String>();
        for (var pom : poms) {
            var p = pom.plugin("maven-dependency-plugin");
            if (p == null) continue;
            var outs = p.notableConfig.get("outputDirectory");
            if (outs == null) continue;
            for (var out : outs.split(";")) {
                var rel = out.replace("${project.basedir}", "").replace("${basedir}", "").replace('\\', '/');
                if (rel.contains("${project.build.directory}") || rel.contains("target")) continue;
                rel = rel.replaceAll("^/+", "").replaceAll("/+$", "");
                if (rel.isEmpty()) continue;
                var folder = pom.folder().isEmpty() ? rel : pom.folder() + "/" + rel;
                map.put(folder, "pom.xml の maven-dependency-plugin（copy）が Maven Central から取ってきて置くファイル。手で作らない。");
            }
        }
        return map;
    }

    private static String owningModule(List<PomInfo> poms, String path, String fallback) {
        PomInfo best = null;
        for (var pom : poms) {
            var folder = pom.folder();
            if (folder.isEmpty() || path.startsWith(folder + "/")) {
                if (best == null || folder.length() > best.folder().length()) best = pom;
            }
        }
        return best == null || best.artifactId.isEmpty() ? fallback : best.artifactId;
    }

    private static void aggregate(AnalysisResult result) {
        boolean swing = false;
        boolean junit = false;
        for (var f : result.files) {
            if (f.java == null || f.generated) continue;
            if (!f.java.packageName.isEmpty()) result.packages.merge(f.java.packageName, 1, Integer::sum);
            for (var feature : f.java.features.keySet()) result.featureUsage.merge(feature, 1, Integer::sum);
            for (var k : f.java.keywords) result.keywordUsage.merge(k, 1, Integer::sum);
            for (var o : f.java.operators) result.operatorUsage.merge(o, 1, Integer::sum);
            for (var imp : f.java.imports) {
                if (imp.name().startsWith("javax.swing") || imp.name().startsWith("java.awt")) swing = true;
                if (imp.name().startsWith("org.junit")) junit = true;
            }
            if (f.role == FileRole.TEST) junit = true;
        }
        result.usesSwing = swing;
        result.hasTests = junit;
        boolean sqlServer = false;
        for (var pom : result.poms) if (pom.hasDependency("mssql-jdbc")) sqlServer = true;
        result.usesSqlServer = sqlServer || !result.sqlScripts.isEmpty();

        var parts = new ArrayList<String>();
        int release = result.javaRelease();
        parts.add(release > 0 ? "Java " + release : "Java");
        if (result.usesSwing) parts.add("Swing");
        if (!result.poms.isEmpty()) parts.add(result.poms.size() > 1 ? "Maven（" + result.poms.size() + " モジュール）" : "Maven");
        if (sqlServer) parts.add("SQL Server（JDBC）");
        else if (!result.sqlScripts.isEmpty()) parts.add("SQL");
        if (result.hasTests) parts.add("JUnit");
        if (result.jpackageScript() != null) parts.add("jpackage");
        result.detectedKind = String.join(" / ", parts);
    }
}
