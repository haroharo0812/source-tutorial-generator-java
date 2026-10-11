package sourcetutor.core.models;

/**
 * どの技術の定義か。
 * Java は「言語仕様（JLS）・実装（OpenJDK の JEP）・標準 API（Javadoc）・依存の配布元（Maven Central）」で
 * 一次情報の場所が分かれているので、取得元と定義の両方にこの区分を持たせる。
 */
public enum DefinitionTech {
    /** Java 言語（JLS のキーワード・演算子・区切り子）。 */
    JAVA("Java 言語"),
    /** Java SE の仕様書（JLS / JVMS）の版。 */
    JAVA_SPEC("Java SE 仕様"),
    /** OpenJDK のリリース（版と GA 日）。 */
    JDK("JDK リリース"),
    /** JDK 各版の JEP。 */
    JEP("JEP"),
    /** Java SE の API（モジュール・パッケージ・型）。 */
    JAVA_API("Java SE API"),
    /** Maven Central の最新版。 */
    MAVEN("Maven Central");

    private final String label;

    DefinitionTech(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static DefinitionTech parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return JAVA;
        }
    }
}
