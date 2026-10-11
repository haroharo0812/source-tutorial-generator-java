package sourcetutor.core.models;

/**
 * import 宣言 1 件。
 *
 * @param name     import した名前（{@code java.util.List} / {@code java.util} / {@code java.base}）
 * @param isStatic {@code import static}
 * @param wildcard 末尾が {@code .*}
 * @param module   {@code import module java.base;}（JDK 25 のモジュール import）
 * @param line     行番号
 */
public record ImportDecl(String name, boolean isStatic, boolean wildcard, boolean module, int line) {

    /** 単純名（最後の . より後ろ）。 */
    public String simpleName() {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }

    /** パッケージ部分（型の import のとき）。 */
    public String packageName() {
        if (wildcard || module) return name;
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(0, dot);
    }

    /** ソースに書く形。 */
    public String toSource() {
        if (module) return "import module " + name + ";";
        return "import " + (isStatic ? "static " : "") + name + (wildcard ? ".*" : "") + ";";
    }
}
