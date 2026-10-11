package sourcetutor.core.models;

/** 手順書を作るときの指定。 */
public final class TutorialOptions {
    /** 手順書のタイトル。空なら自動。 */
    public String title;
    public TeachingDepth depth = TeachingDepth.BEGINNER;
    /** 開発環境の準備の章を付ける。 */
    public boolean includeEnvironment = true;
    /** 自動生成されるものの章を付ける。 */
    public boolean includeGenerated = true;
    /** データベースの章を付ける（.sql がある場合）。 */
    public boolean includeDatabase = true;
    /** テストの手順を付ける。 */
    public boolean includeTests = true;
    /** 用語集を付ける。 */
    public boolean includeGlossary = true;
    /** EXE 化の章を付ける（jpackage を使うスクリプトがある場合）。 */
    public boolean includePackaging = true;
    /** 行ごとの読み進め方を付ける。 */
    public boolean includeWalkthrough = true;
    /** ドキュメント（.md / .txt）も手順に含める。 */
    public boolean includeDocuments;
    /** 補助スクリプト（.ps1 / .py など）も手順に含める。 */
    public boolean includeScripts = true;
    /** これより長いファイルには「一度に貼る」注意を付ける。 */
    public int longFileLines = 600;

    public static TutorialOptions defaults() {
        return new TutorialOptions();
    }

    /** DB に残す控え（JSON）。 */
    public String toJson() {
        return "{\"title\":" + quote(title)
                + ",\"depth\":\"" + depth.name() + "\""
                + ",\"includeEnvironment\":" + includeEnvironment
                + ",\"includeGenerated\":" + includeGenerated
                + ",\"includeDatabase\":" + includeDatabase
                + ",\"includeTests\":" + includeTests
                + ",\"includeGlossary\":" + includeGlossary
                + ",\"includePackaging\":" + includePackaging
                + ",\"includeWalkthrough\":" + includeWalkthrough
                + ",\"includeDocuments\":" + includeDocuments
                + ",\"includeScripts\":" + includeScripts
                + ",\"longFileLines\":" + longFileLines + "}";
    }

    private static String quote(String s) {
        if (s == null) return "null";
        var sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
