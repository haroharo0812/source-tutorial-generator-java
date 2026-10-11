package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/** 手順 1 件。画面表示・Markdown・HTML・テキストはすべてこの内容から作る。 */
public final class TutorialStep {
    /** 操作欄の見出し（既定）。 */
    public static final String VSCODE_OPERATIONS = "VS Code での操作";
    /** ターミナル（PowerShell）の操作が中心の手順の見出し。 */
    public static final String TERMINAL_OPERATIONS = "ターミナル（PowerShell）での操作";
    /** SSMS の操作が中心の手順の見出し。 */
    public static final String SSMS_OPERATIONS = "SSMS / sqlcmd での操作";

    public int tutorialStepId;
    public int tutorialId;
    public int chapterNo;
    public String chapterTitle = "";
    public int stepNo;
    /** 「手順 12」のような表示用ラベル。 */
    public String stepLabel = "";
    public String title = "";
    public StepKind kind = StepKind.OVERVIEW;
    /** この手順で作る・触るファイルの相対パス。 */
    public String targetPath;
    public Integer sourceFileId;
    /** 自動生成されるファイルについての手順か（手で作らない）。 */
    public boolean generated;
    /** この手順のねらい。 */
    public String goal;
    /** 操作欄の見出し。 */
    public String operationsTitle = VSCODE_OPERATIONS;
    /** 操作（1 行 1 操作）。 */
    public final List<String> operations = new ArrayList<>();
    /** 説明本文。 */
    public String body;
    /** 入力するコード。 */
    public String codeBlock;
    /** コードの言語（Markdown のフェンス名）。 */
    public String codeLanguage;
    /** コードの逐条解説。 */
    public String explanation;
    /** ここまでで確認できること。 */
    public final List<String> checkPoints = new ArrayList<>();
    /** つまずきやすい点。 */
    public final List<String> pitfalls = new ArrayList<>();

    public String displayTitle() {
        return stepLabel + "　" + title;
    }

    @Override
    public String toString() {
        return displayTitle();
    }
}
