package sourcetutor.core.models;

/**
 * ファイルが担う役割。手順書の書き方（VS Code でどう作るか・手で書くのか）がここで決まる。
 */
public enum FileRole {
    UNKNOWN("その他のファイル"),
    /** pom.xml */
    POM("Maven のプロジェクト定義（pom.xml）"),
    /** main メソッドを持つ起動クラス */
    ENTRY_POINT("起動クラス（main メソッドを持つ）"),
    /** ふつうのクラス */
    CLASS("クラス"),
    /** interface */
    INTERFACE("インターフェイス"),
    /** enum */
    ENUM("列挙型（enum）"),
    /** record */
    RECORD("レコード（record）"),
    /** @interface */
    ANNOTATION("アノテーション型"),
    /** 例外クラス */
    EXCEPTION("例外クラス"),
    /** 画面（JFrame / JDialog などのウィンドウ） */
    SWING_WINDOW("画面（Swing のウィンドウ）"),
    /** 画面部品（JPanel / JComponent など） */
    SWING_COMPONENT("画面部品（Swing の部品）"),
    /** テストクラス */
    TEST("テストクラス"),
    /** module-info.java */
    MODULE_INFO("モジュール定義（module-info.java）"),
    /** package-info.java */
    PACKAGE_INFO("パッケージの説明（package-info.java）"),
    /** 設定ファイル（.properties / .json / .yml） */
    CONFIG("設定ファイル"),
    /** src/main/resources の画像などのバイナリ */
    BINARY_ASSET("コピーするだけのファイル（画像・DLL など）"),
    /** .sql */
    SQL_SCRIPT("データベースのスクリプト（.sql）"),
    /** jpackage などを呼ぶビルドスクリプト */
    BUILD_SCRIPT("ビルド・配布のスクリプト"),
    /** その他のスクリプト */
    SCRIPT("補助スクリプト"),
    /** .md / .txt */
    DOCUMENT("説明書き（ドキュメント）"),
    /** .gitignore など */
    VCS_CONFIG("Git の設定ファイル"),
    /** ビルドや IDE が作るもの */
    GENERATED("自動生成されるファイル");

    private final String description;

    FileRole(String description) {
        this.description = description;
    }

    /** 日本語の説明。 */
    public String description() { return description; }

    /** Java のソースか。 */
    public boolean isJavaType() {
        return switch (this) {
            case ENTRY_POINT, CLASS, INTERFACE, ENUM, RECORD, ANNOTATION, EXCEPTION, SWING_WINDOW, SWING_COMPONENT, TEST -> true;
            default -> false;
        };
    }

    public static FileRole parse(String value) {
        if (value == null) return UNKNOWN;
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            return UNKNOWN;
        }
    }
}
