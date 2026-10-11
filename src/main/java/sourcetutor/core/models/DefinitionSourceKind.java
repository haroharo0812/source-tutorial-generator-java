package sourcetutor.core.models;

/** 取得元の種別。種別ごとに解析器を切り替える。 */
public enum DefinitionSourceKind {
    /** 仕様書の版一覧（docs.oracle.com/javase/specs/）。 */
    SPEC_INDEX("仕様書の版一覧"),
    /** JDK のリリース一覧（openjdk.org/projects/jdk/）。 */
    JDK_RELEASES("JDK のリリース一覧"),
    /** JLS 第 3 章（キーワード・区切り子・演算子）。 */
    JLS_LEXICAL("JLS の字句構造"),
    /** JDK 各版の JEP 一覧（版ごとに取得）。 */
    JEP_LIST("JEP 一覧"),
    /** Java SE API のモジュールとパッケージ（element-list）。 */
    API_PACKAGES("API のパッケージ一覧"),
    /** Java SE API の全型（type-search-index.js）。 */
    API_TYPES("API の型一覧"),
    /** Maven Central の maven-metadata.xml（依存ごとに取得）。 */
    MAVEN_METADATA("Maven Central の版");

    private final String label;

    DefinitionSourceKind(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static DefinitionSourceKind parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return JLS_LEXICAL;
        }
    }
}
