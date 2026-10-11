package sourcetutor.core.models;

/** キーワード・演算子・API（パッケージ・型）1 件（m_language_keyword 1 行）。 */
public final class LanguageKeyword {
    public int languageKeywordId;
    public DefinitionTech tech = DefinitionTech.JAVA;
    public KeywordCategory category = KeywordCategory.RESERVED;
    public String keyword = "";
    /** 補足（API ならモジュール名、キーワードなら JLS の節など）。 */
    public String detail;
    public String docUrl;
    public String sourceKey = "";

    public LanguageKeyword() { }

    public LanguageKeyword(DefinitionTech tech, KeywordCategory category, String keyword, String detail, String docUrl, String sourceKey) {
        this.tech = tech;
        this.category = category;
        this.keyword = keyword;
        this.detail = detail;
        this.docUrl = docUrl;
        this.sourceKey = sourceKey;
    }

    /** 一意キー（技術 + 分類 + 語）。 */
    public String key() {
        return tech.name() + "|" + category.name() + "|" + keyword;
    }

    @Override
    public String toString() {
        return keyword + "（" + category.label() + "）";
    }
}
