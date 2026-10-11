package sourcetutor.core.models;

/**
 * 用語 1 件。
 *
 * @param term        用語
 * @param reading     読み（無ければ null）
 * @param category    分類
 * @param description 説明
 * @param detectToken ソースにこの文字列が出てきたときだけ採用する（null なら常に採用）
 */
public record GlossaryEntry(String term, String reading, String category, String description, String detectToken) {
    public GlossaryEntry(String term, String category, String description) {
        this(term, null, category, description, null);
    }
}
