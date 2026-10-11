package sourcetutor.core.models;

/**
 * 「このファイルは VS Code でどう作るか」1 件（m_item_template 1 行）。
 *
 * @param matchKind    filename / role / extension
 * @param matchValue   突き合わせる値
 * @param language     言語
 * @param templateName [New Java File] で選ぶ種類（Class / Interface …）
 * @param dialogPath   操作の道筋（{folder} は置き場所に置き換える）
 * @param priority     小さいほど優先
 * @param remarks      補足
 */
public record ItemTemplate(String matchKind, String matchValue, String language, String templateName,
                           String dialogPath, int priority, String remarks) {

    /** マスタに何も無いときに使う既定（新しいファイルを作る）。 */
    public static ItemTemplate fallback() {
        return new ItemTemplate("extension", "*", "Text", "New File",
                "エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力", 999, "");
    }
}
