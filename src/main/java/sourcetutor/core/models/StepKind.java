package sourcetutor.core.models;

/** 手順 1 件の種類。閲覧画面の色分けと出力の書式に使う。 */
public enum StepKind {
    OVERVIEW("概要"),
    ENVIRONMENT("環境準備"),
    CREATE_PROJECT("プロジェクト作成"),
    CONFIGURE_PROJECT("プロジェクト設定"),
    ADD_DEPENDENCY("依存の追加"),
    CREATE_FOLDER("フォルダー作成"),
    DATABASE("データベース"),
    ADD_FILE("ファイル作成"),
    COPY_FILE("ファイルのコピー"),
    GENERATED("自動生成"),
    BUILD("ビルド"),
    RUN("実行"),
    TEST("テスト"),
    PACKAGE_EXE("EXE 化"),
    TROUBLESHOOT("トラブル対処"),
    GLOSSARY("用語集");

    private final String label;

    StepKind(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static StepKind parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return OVERVIEW;
        }
    }
}
