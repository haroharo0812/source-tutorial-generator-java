package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Java のソース 1 ファイルを解析した結果。 */
public final class JavaSyntax {
    public String packageName = "";
    public int packageLine;
    public final List<ImportDecl> imports = new ArrayList<>();
    /** 一番外側の型。 */
    public final List<CodeElement> types = new ArrayList<>();
    /** main メソッド（static / インスタンスどちらも）を持つか。 */
    public boolean hasMain;
    /** クラスの外に main を書く「コンパクトなソースファイル」（JDK 25）か。 */
    public boolean compactSourceFile;
    /** マスク後の本文に出てくる、大文字で始まる名前（型の参照の候補）。 */
    public final Set<String> referencedNames = new LinkedHashSet<>();
    /** 使っている書き方（機能 → 最初に出た行）。 */
    public final Map<JavaFeature, Integer> features = new LinkedHashMap<>();
    /** 使っている Java のキーワード（JLS の予約語・文脈キーワード）。 */
    public final Set<String> keywords = new LinkedHashSet<>();
    /** 使っている演算子・区切り子。 */
    public final Set<String> operators = new LinkedHashSet<>();
    /** テキストブロック（"""）の数。 */
    public int textBlockCount;
    /** Markdown のドキュメントコメント（///）の数。 */
    public int markdownDocCount;
    /** 解析中に気づいたこと（閉じかっこが足りないなど）。 */
    public final List<String> warnings = new ArrayList<>();

    /** 型と、その中の型をすべて並べる。 */
    public List<CodeElement> allTypes() {
        var list = new ArrayList<CodeElement>();
        for (var t : types) collectTypes(t, list);
        return list;
    }

    private static void collectTypes(CodeElement e, List<CodeElement> into) {
        if (e.kind.isType()) into.add(e);
        for (var c : e.children) collectTypes(c, into);
    }

    /** すべての要素（宣言順）。 */
    public List<CodeElement> flatten() {
        var list = new ArrayList<CodeElement>();
        for (var t : types) t.flatten(list);
        return list;
    }

    /** 完全修飾名（パッケージ + 型名）。 */
    public String qualify(String simpleName) {
        return packageName.isEmpty() ? simpleName : packageName + "." + simpleName;
    }
}
