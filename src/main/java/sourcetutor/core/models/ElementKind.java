package sourcetutor.core.models;

/** ソースから取り出した構造の種類。 */
public enum ElementKind {
    PACKAGE("パッケージ"),
    IMPORT("import"),
    CLASS("クラス"),
    INTERFACE("インターフェイス"),
    ENUM("列挙型"),
    RECORD("レコード"),
    ANNOTATION_TYPE("アノテーション型"),
    CONSTRUCTOR("コンストラクター"),
    METHOD("メソッド"),
    FIELD("フィールド"),
    ENUM_CONSTANT("列挙子"),
    RECORD_COMPONENT("レコードの項目"),
    INITIALIZER("初期化ブロック"),
    SQL_TABLE("テーブル"),
    SQL_COLUMN("列");

    private final String label;

    ElementKind(String label) {
        this.label = label;
    }

    public String label() { return label; }

    /** 型の宣言か。 */
    public boolean isType() {
        return this == CLASS || this == INTERFACE || this == ENUM || this == RECORD || this == ANNOTATION_TYPE;
    }

    public static ElementKind parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return CLASS;
        }
    }
}
