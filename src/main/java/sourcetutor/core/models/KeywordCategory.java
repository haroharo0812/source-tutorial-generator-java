package sourcetutor.core.models;

/** キーワード・API の分類。 */
public enum KeywordCategory {
    RESERVED("予約語"),
    CONTEXTUAL("文脈キーワード"),
    SEPARATOR("区切り子"),
    OPERATOR("演算子"),
    LITERAL("リテラル"),
    MODULE("モジュール"),
    PACKAGE("パッケージ"),
    TYPE("型");

    private final String label;

    KeywordCategory(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static KeywordCategory parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return RESERVED;
        }
    }
}
