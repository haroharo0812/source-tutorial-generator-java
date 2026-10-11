package sourcetutor.core.generation;

import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.ItemTemplate;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.SourceFileRecord;

import java.util.ArrayList;
import java.util.List;

/**
 * VS Code（Extension Pack for Java）と Maven の操作文。
 *
 * メニュー名は VS Code の日本語表示（日本語の言語パックを入れた状態）に合わせ、
 * 拡張機能が足すメニュー（New Java File / Java: Create Java Project...）は英語のまま書く（拡張機能は英語で表示されるため）。
 */
public final class VsCodeGuide {
    private VsCodeGuide() { }

    public static final String PRODUCT = "Visual Studio Code";
    public static final String EXTENSION_PACK = "Extension Pack for Java";
    public static final String EXTENSION_ID = "vscjava.vscode-java-pack";
    /** 日本語キーボードでターミナルを開くキー（英語配列では Ctrl+`）。 */
    public static final String TERMINAL_KEY = "Ctrl+@（英語キーボードは Ctrl+`）";

    /** 1 ファイルを作る操作。 */
    public static List<String> addFile(SourceFileRecord file, ItemTemplate template) {
        var ops = new ArrayList<String>();
        var folder = file.folder().isEmpty() ? "プロジェクトのフォルダー（一番上）" : file.folder();
        ops.add(template.dialogPath().replace("{folder}", folder));
        if (file.role == FileRole.BINARY_ASSET) {
            ops.add("元のファイル: " + file.relativePath + "（" + String.format("%,d", file.byteSize) + " バイト）");
            return ops;
        }
        if (file.language == LanguageKind.JAVA && !template.templateName().equals("New File")) {
            ops.add("名前に「" + file.baseName() + "」と入力して Enter を押す（.java は付けない）。");
            ops.add("開いたファイルの中身をすべて選んで消し（Ctrl+A → Delete）、下のコードを貼り付ける（Ctrl+V）。");
        } else {
            ops.add("ファイル名に「" + file.fileName + "」と入力して Enter を押す。");
            ops.add("下の内容を貼り付ける（Ctrl+V）。");
        }
        ops.add("Ctrl+S で保存する。");
        return ops;
    }

    /** ターミナルを開く操作。 */
    public static String openTerminal() {
        return "VS Code のメニュー [表示] > [ターミナル]（" + TERMINAL_KEY + "）でターミナルを開く。プロジェクトのフォルダーで開く。";
    }

    /** パッケージ（フォルダー）を作る PowerShell の 1 行。 */
    public static String mkdirCommand(List<String> folders) {
        var sb = new StringBuilder("New-Item -ItemType Directory -Force -Path ");
        for (int i = 0; i < folders.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append('"').append(folders.get(i)).append('"');
        }
        return sb.toString();
    }
}
