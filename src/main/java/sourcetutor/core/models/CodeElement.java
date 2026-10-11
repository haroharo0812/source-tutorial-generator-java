package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/**
 * ソースから取り出した構造 1 件（クラス・メソッド・フィールドなど）。
 * 子（クラスの中のメソッドなど）を {@link #children} に持つ木構造。
 */
public final class CodeElement {
    public ElementKind kind = ElementKind.CLASS;
    public String name = "";
    /** 宣言の 1 行目（読みやすく整えたもの）。 */
    public String signature = "";
    /** public static final など。 */
    public String modifiers = "";
    /** extends / implements / permits の相手。 */
    public final List<String> baseTypes = new ArrayList<>();
    /** 付いているアノテーション（@Override など。@ 付き）。 */
    public final List<String> annotations = new ArrayList<>();
    public int startLine;
    public int endLine;
    public int depth;
    /** Javadoc の 1 文目。 */
    public String docComment;
    public final List<CodeElement> children = new ArrayList<>();

    /** DB に保存するときのファイル内の通し番号。 */
    public int seq;
    /** 親の通し番号（無ければ 0）。 */
    public int parentSeq;

    public CodeElement() { }

    public CodeElement(ElementKind kind, String name) {
        this.kind = kind;
        this.name = name;
    }

    public boolean hasModifier(String modifier) {
        for (var m : modifiers.split(" ")) {
            if (m.equals(modifier)) return true;
        }
        return false;
    }

    /** 自分と子孫をすべて並べる（宣言順）。 */
    public void flatten(List<CodeElement> into) {
        into.add(this);
        for (var c : children) c.flatten(into);
    }

    @Override
    public String toString() {
        return kind.label() + " " + name;
    }
}
