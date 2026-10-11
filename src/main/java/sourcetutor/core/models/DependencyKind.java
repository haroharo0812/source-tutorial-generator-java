package sourcetutor.core.models;

/** ファイル間の依存の種類。 */
public enum DependencyKind {
    /** import またはパッケージ内の名前で、別ファイルの型を使っている */
    TYPE_REFERENCE("型の参照"),
    /** pom.xml の dependency */
    MAVEN_DEPENDENCY("Maven の依存"),
    /** pom.xml の plugin */
    MAVEN_PLUGIN("Maven のプラグイン"),
    /** SQL のテーブルを参照している */
    SQL_REFERENCE("テーブルの参照");

    private final String label;

    DependencyKind(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static DependencyKind parse(String value) {
        try {
            return valueOf(value);
        } catch (Exception ex) {
            return TYPE_REFERENCE;
        }
    }
}
