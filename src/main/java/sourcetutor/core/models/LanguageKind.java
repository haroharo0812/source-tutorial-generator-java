package sourcetutor.core.models;

import java.util.Locale;

/** ファイルの記述言語。拡張子から決める。 */
public enum LanguageKind {
    UNKNOWN("不明", "text"),
    JAVA("Java", "java"),
    SQL("SQL", "sql"),
    XML("XML", "xml"),
    PROPERTIES("プロパティ", "properties"),
    JSON("JSON", "json"),
    YAML("YAML", "yaml"),
    MARKDOWN("Markdown", "markdown"),
    TEXT("テキスト", "text"),
    POWERSHELL("PowerShell", "powershell"),
    BATCH("バッチ", "bat"),
    SHELL("シェル", "bash"),
    PYTHON("Python", "python"),
    HTML("HTML", "html"),
    CSS("CSS", "css"),
    JAVASCRIPT("JavaScript", "javascript"),
    MANIFEST("マニフェスト", "text"),
    GIT("Git 設定", "text"),
    BINARY("バイナリ", "");

    private final String label;
    private final String fence;

    LanguageKind(String label, String fence) {
        this.label = label;
        this.fence = fence;
    }

    /** 画面に出す名前。 */
    public String label() { return label; }

    /** Markdown のコードフェンスに付ける言語名。 */
    public String fence() { return fence; }

    /** 拡張子（先頭の . あり・なしどちらでも）から言語を決める。 */
    public static LanguageKind fromFileName(String fileName) {
        var lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.equals(".gitignore") || lower.equals(".gitattributes")) return GIT;
        int dot = lower.lastIndexOf('.');
        var ext = dot < 0 ? "" : lower.substring(dot);
        return switch (ext) {
            case ".java" -> JAVA;
            case ".sql" -> SQL;
            case ".xml", ".fxml", ".xsd", ".wsdl" -> XML;
            case ".properties" -> PROPERTIES;
            case ".json" -> JSON;
            case ".yml", ".yaml" -> YAML;
            case ".md", ".markdown" -> MARKDOWN;
            case ".txt", ".csv", ".log" -> TEXT;
            case ".ps1", ".psm1" -> POWERSHELL;
            case ".bat", ".cmd" -> BATCH;
            case ".sh" -> SHELL;
            case ".py" -> PYTHON;
            case ".html", ".htm" -> HTML;
            case ".css" -> CSS;
            case ".js", ".mjs" -> JAVASCRIPT;
            case ".mf" -> MANIFEST;
            case ".png", ".ico", ".jpg", ".jpeg", ".gif", ".bmp", ".dll", ".jar", ".class", ".ttf", ".otf", ".svg", ".pdf", ".zip", ".exe" -> BINARY;
            default -> UNKNOWN;
        };
    }

    public static LanguageKind parse(String value) {
        if (value == null) return UNKNOWN;
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            return UNKNOWN;
        }
    }
}
