package sourcetutor.core.export;

import sourcetutor.core.models.TutorialDocument;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 書き出しの形式と、ファイルへの保存（BOM 付き UTF-8。メモ帳や Excel で開いても化けない）。 */
public enum ExportFormat {
    MARKDOWN("Markdown", ".md"),
    HTML("HTML（1 枚完結・目次・検索・進捗チェック）", ".html"),
    TEXT("テキスト", ".txt");

    private final String label;
    private final String extension;

    ExportFormat(String label, String extension) {
        this.label = label;
        this.extension = extension;
    }

    public String label() { return label; }

    public String extension() { return extension; }

    public String render(TutorialDocument doc) {
        return switch (this) {
            case MARKDOWN -> MarkdownExporter.export(doc);
            case HTML -> HtmlExporter.export(doc);
            case TEXT -> TextExporter.export(doc);
        };
    }

    /** 書き出す。戻り値は書いたファイル。 */
    public Path write(TutorialDocument doc, Path folder, String baseName) throws IOException {
        Files.createDirectories(folder);
        var path = folder.resolve(safeFileName(baseName) + extension);
        var text = render(doc);
        Files.writeString(path, "﻿" + text, StandardCharsets.UTF_8);
        return path;
    }

    /** ファイル名に使えない文字を _ にする。 */
    public static String safeFileName(String name) {
        var s = name == null || name.isBlank() ? "手順書" : name.strip();
        s = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (s.length() > 120) s = s.substring(0, 120);
        return s;
    }
}
