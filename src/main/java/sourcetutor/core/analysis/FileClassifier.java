package sourcetutor.core.analysis;

import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.SourceFileRecord;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 言語・役割・自動生成かどうか・層を判定する。手順書の書き分けはすべてこの判定に従う。
 *
 * 名前から役割を推測するときは、語の切れ目まで見る（{@link #endsWithWord} / {@link #startsWithWord}）。
 * 例えば Platform を「…Form（画面）」と読まない、Isolation を「Is…（判定）」と読まない。
 */
public final class FileClassifier {
    private FileClassifier() { }

    /** Swing のウィンドウ（これを継承していれば画面）。 */
    static final Set<String> SWING_WINDOWS = Set.of("JFrame", "JDialog", "JWindow", "JInternalFrame", "Frame", "Dialog", "Window");

    // ---------------------------------------------------------------- 層の手がかり（パッケージの語）
    private static final Set<String> DATA_ACCESS = Set.of("data", "db", "dao", "daos", "jdbc", "persistence", "database", "sql");
    private static final Set<String> REPOSITORY = Set.of("repository", "repositories", "repo", "repos");
    private static final Set<String> SERVICE = Set.of("service", "services", "usecase", "usecases", "logic", "business",
            "analysis", "analyzer", "generation", "generator", "export", "exporter", "engine", "parser", "definitions", "processing");
    private static final Set<String> MODEL = Set.of("model", "models", "entity", "entities", "dto", "dtos", "domain", "bean", "beans", "vo", "records");
    private static final Set<String> NAVIGATION = Set.of("navigation", "nav", "menu", "menus", "routing", "route", "routes");
    private static final Set<String> UI_FOUNDATION = Set.of("win", "widget", "widgets", "toolkit", "framework", "uikit", "swingx", "base");
    private static final Set<String> UI_SUPPORT = Set.of("controls", "control", "components", "component", "parts", "printing", "print",
            "report", "reports", "renderer", "renderers", "theme", "themes", "icons");
    private static final Set<String> UI_FORM = Set.of("forms", "form", "views", "view", "screens", "screen", "pages", "page",
            "dialogs", "dialog", "frames", "frame", "windows", "panels");
    private static final Set<String> UI_ROOT = Set.of("app", "ui", "gui", "client", "desktop", "swing");
    private static final Set<String> UTILITY = Set.of("util", "utils", "common", "commons", "helper", "helpers", "support",
            "tools", "tool", "core", "shared", "lang", "text", "config", "configuration");

    /** 拡張子とファイル名から言語。 */
    public static LanguageKind languageOf(String fileName) {
        return LanguageKind.fromFileName(fileName);
    }

    /**
     * 自動生成されるファイルか（手で作らない）。理由を返す（違えば null）。
     * pom.xml の maven-dependency-plugin がコピーする先は、解析の後段（{@link ProjectAnalyzer}）で別に判定する。
     */
    public static String generatedReason(String relativePath) {
        var lower = relativePath.toLowerCase(Locale.ROOT);
        var name = lower.substring(lower.lastIndexOf('/') + 1);
        if (lower.startsWith("target/") || lower.contains("/target/")) {
            return "Maven のビルドが作る target フォルダーの中身（mvn clean で消える）。";
        }
        if (lower.endsWith(".class")) return "javac がコンパイルして作るクラスファイル。";
        if (name.equals(".classpath") || name.equals(".project") || name.equals(".factorypath") || lower.contains(".settings/")) {
            return "VS Code（Language Support for Java）や Eclipse が、pom.xml を読み込んだときに作る設定。";
        }
        if (name.endsWith(".iml") || lower.startsWith(".idea/")) return "IntelliJ IDEA が作るプロジェクト設定。";
        if (lower.startsWith(".vscode/")) return "VS Code が作る設定（ワークスペースの設定・起動構成）。";
        if (lower.startsWith(".mvn/wrapper/") || name.equals("mvnw") || name.equals("mvnw.cmd")) {
            return "mvn wrapper:wrapper で作られる Maven Wrapper（Maven を入れずにビルドするための道具）。";
        }
        if (name.equals("dependency-reduced-pom.xml")) return "maven-shade-plugin がビルドのたびに作る pom.xml。";
        return null;
    }

    /** Java のファイルの役割（継承関係の解決前の一次判定）。 */
    public static FileRole javaRole(SourceFileRecord file) {
        var name = file.fileName;
        if (name.equalsIgnoreCase("module-info.java")) return FileRole.MODULE_INFO;
        if (name.equalsIgnoreCase("package-info.java")) return FileRole.PACKAGE_INFO;
        var syntax = file.java;
        if (file.isTestSource() || syntax != null && hasTestAnnotation(syntax.flatten())) return FileRole.TEST;
        if (syntax != null && syntax.hasMain) return FileRole.ENTRY_POINT;
        var main = mainType(file);
        if (main == null) return FileRole.CLASS;
        switch (main.kind) {
            case INTERFACE: return FileRole.INTERFACE;
            case ENUM: return FileRole.ENUM;
            case RECORD: return FileRole.RECORD;
            case ANNOTATION_TYPE: return FileRole.ANNOTATION;
            default: break;
        }
        for (var b : main.baseTypes) {
            var simple = simpleTypeName(b);
            if (SWING_WINDOWS.contains(simple)) return FileRole.SWING_WINDOW;
            if (isSwingComponentName(simple)) return FileRole.SWING_COMPONENT;
            if (simple.endsWith("Exception") || simple.equals("Throwable") || simple.endsWith("Error")) return FileRole.EXCEPTION;
        }
        return FileRole.CLASS;
    }

    /** javax.swing の部品の名前か（JPanel / JComponent / JButton … J の次が大文字）。 */
    static boolean isSwingComponentName(String simple) {
        if (simple.length() >= 2 && simple.charAt(0) == 'J' && Character.isUpperCase(simple.charAt(1))) {
            return !SWING_WINDOWS.contains(simple);
        }
        return simple.equals("Component") || simple.equals("Container") || simple.equals("Panel") || simple.equals("Canvas");
    }

    private static boolean hasTestAnnotation(List<CodeElement> elements) {
        for (var e : elements) {
            for (var a : e.annotations) {
                if (a.equals("@Test") || a.equals("@ParameterizedTest") || a.equals("@org.junit.jupiter.api.Test")) return true;
            }
        }
        return false;
    }

    /** ファイル名と同じ名前の型（無ければ最初の型）。 */
    public static CodeElement mainType(SourceFileRecord file) {
        if (file.java == null || file.java.types.isEmpty()) return null;
        var base = file.baseName();
        for (var t : file.java.types) if (t.kind.isType() && t.name.equals(base)) return t;
        for (var t : file.java.types) if (t.kind.isType()) return t;
        return null;
    }

    /** Foo&lt;T&gt; や java.util.Foo から Foo を取り出す。 */
    public static String simpleTypeName(String typeText) {
        var t = typeText.strip();
        int lt = t.indexOf('<');
        if (lt >= 0) t = t.substring(0, lt);
        int dot = t.lastIndexOf('.');
        if (dot >= 0) t = t.substring(dot + 1);
        return t.strip();
    }

    /** Java 以外のファイルの役割。 */
    public static FileRole nonJavaRole(SourceFileRecord file, boolean buildScript) {
        var lower = file.relativePath.toLowerCase(Locale.ROOT);
        var name = file.fileName.toLowerCase(Locale.ROOT);
        if (name.equals("pom.xml")) return FileRole.POM;
        if (file.language == LanguageKind.BINARY) return FileRole.BINARY_ASSET;
        if (file.language == LanguageKind.SQL) return FileRole.SQL_SCRIPT;
        if (file.language == LanguageKind.GIT) return FileRole.VCS_CONFIG;
        if (buildScript) return FileRole.BUILD_SCRIPT;
        switch (file.language) {
            case POWERSHELL, BATCH, SHELL, PYTHON: return FileRole.SCRIPT;
            case MARKDOWN: return FileRole.DOCUMENT;
            case TEXT: return lower.contains("src/main/resources/") || lower.contains("src/test/resources/") ? FileRole.CONFIG : FileRole.DOCUMENT;
            case PROPERTIES, JSON, YAML, MANIFEST: return FileRole.CONFIG;
            case XML: return FileRole.CONFIG;
            case HTML, CSS, JAVASCRIPT: return lower.contains("src/main/resources/") ? FileRole.CONFIG : FileRole.DOCUMENT;
            default: return FileRole.UNKNOWN;
        }
    }

    /** 層を決める。 */
    public static CodeLayer layerOf(SourceFileRecord file) {
        var role = file.role;
        switch (role) {
            case POM: return CodeLayer.PROJECT_FILE;
            case CONFIG, BINARY_ASSET, VCS_CONFIG: return CodeLayer.CONFIGURATION;
            case SQL_SCRIPT: return CodeLayer.DATABASE;
            case BUILD_SCRIPT: return CodeLayer.BUILD_SCRIPT;
            case SCRIPT: return CodeLayer.SCRIPT;
            case DOCUMENT, UNKNOWN, GENERATED: return CodeLayer.DOCUMENT;
            case TEST: return CodeLayer.TEST;
            case ENTRY_POINT: return CodeLayer.ENTRY_POINT;
            case MODULE_INFO, PACKAGE_INFO: return CodeLayer.PROJECT_FILE;
            default: break;
        }
        var pkg = file.java == null ? "" : file.java.packageName;
        var segments = pkg.isEmpty() ? new String[0] : pkg.toLowerCase(Locale.ROOT).split("\\.");
        // 末尾の語から順に見る（kikan.app.forms なら forms → app → kikan）
        for (int i = segments.length - 1; i >= 0; i--) {
            var s = segments[i];
            if (UI_FORM.contains(s)) return role == FileRole.SWING_WINDOW || role == FileRole.SWING_COMPONENT || isUiName(file) ? CodeLayer.UI_FORM : CodeLayer.UI_SUPPORT;
            if (UI_FOUNDATION.contains(s)) return CodeLayer.UI_FOUNDATION;
            if (UI_SUPPORT.contains(s)) return CodeLayer.UI_SUPPORT;
            if (NAVIGATION.contains(s)) return CodeLayer.NAVIGATION;
            if (REPOSITORY.contains(s)) return CodeLayer.REPOSITORY;
            if (SERVICE.contains(s)) return CodeLayer.SERVICE;
            if (DATA_ACCESS.contains(s)) return CodeLayer.DATA_ACCESS;
            if (MODEL.contains(s)) return CodeLayer.MODEL;
            if (UI_ROOT.contains(s)) return role == FileRole.SWING_WINDOW ? CodeLayer.UI_FORM : CodeLayer.UI_SUPPORT;
            if (UTILITY.contains(s)) return CodeLayer.UTILITY;
        }
        // パッケージで決まらなければ名前で
        var name = file.baseName();
        if (endsWithWord(name, "Repository") || endsWithWord(name, "Dao")) return CodeLayer.REPOSITORY;
        if (endsWithWord(name, "Service") || endsWithWord(name, "Services")) return CodeLayer.SERVICE;
        if (role == FileRole.SWING_WINDOW) return CodeLayer.UI_FORM;
        if (role == FileRole.SWING_COMPONENT) return isUiName(file) ? CodeLayer.UI_FORM : CodeLayer.UI_SUPPORT;
        if (endsWithWord(name, "Util") || endsWithWord(name, "Utils") || endsWithWord(name, "Helper")) return CodeLayer.UTILITY;
        if (role == FileRole.RECORD || role == FileRole.ENUM) return CodeLayer.MODEL;
        return CodeLayer.OTHER;
    }

    private static boolean isUiName(SourceFileRecord file) {
        var name = file.baseName();
        for (var suffix : List.of("Form", "Frame", "Dialog", "Window", "View", "Screen", "Page")) {
            if (endsWithWord(name, suffix)) return true;
        }
        return false;
    }

    /**
     * 名前が「その語」で終わっているか（語の頭は大文字なので、キャメルケースの切れ目になる）。
     * Platform は Form で終わらない（form は小文字）、MainForm は終わる。
     */
    public static boolean endsWithWord(String name, String word) {
        return name.endsWith(word) && Character.isUpperCase(word.charAt(0));
    }

    /**
     * 名前が「その語」で始まっているか。語の切れ目（次が大文字・数字・_ か終端）まで見る。
     * isolation を is + olation と読まない、total を to + tal と読まない。
     */
    public static boolean startsWithWord(String name, String word) {
        if (!name.startsWith(word)) return false;
        if (name.length() == word.length()) return true;
        char next = name.charAt(word.length());
        return Character.isUpperCase(next) || Character.isDigit(next) || next == '_';
    }

    /** 1 行の要約。 */
    public static String summarize(SourceFileRecord file) {
        if (file.generated) return "自動生成（手で作らない）: " + (file.generatedReason == null ? "" : file.generatedReason);
        if (file.language == LanguageKind.JAVA && file.java != null) {
            var main = mainType(file);
            if (main != null) {
                var doc = main.docComment == null ? "" : "　" + main.docComment;
                return main.kind.label() + " " + main.name + doc;
            }
            if (file.role == FileRole.MODULE_INFO) return "モジュールの定義（requires / exports）";
            if (file.role == FileRole.PACKAGE_INFO) return "パッケージの説明（Javadoc）";
            return file.role.description();
        }
        return file.role.description();
    }

    /** 要素の種類が型か（テスト用の近道）。 */
    static boolean isType(ElementKind kind) {
        return kind.isType();
    }
}
