package sourcetutor.core.models;

import java.time.LocalDateTime;

/**
 * 定義の取得元 1 件（m_definition_source 1 行）。
 *
 * URL には置き換え記号を書ける。
 * {JLS} … 版一覧で見つけた最新の JLS の版 / {JDK} … JDK の版（JEP 一覧は版ごとに取る）/
 * {API} … API 文書の版（最新の GA）/ {GROUP} {ARTIFACT} … Maven の座標（依存ごとに取る）。
 */
public final class DefinitionSource {
    public String sourceKey = "";
    public String title = "";
    public String url = "";
    public DefinitionSourceKind kind = DefinitionSourceKind.JLS_LEXICAL;
    public DefinitionTech tech = DefinitionTech.JAVA;
    public boolean enabled = true;
    /** 取得の順番（版一覧を先に取り、その結果で他の URL を決める）。 */
    public int fetchOrder;
    public String remarks;
    public LocalDateTime lastFetchedAt;
    public String lastStatus;
    /** 前回取得した本文の SHA-256。変わっていなければ内容は同じ。 */
    public String lastContentHash;
    /** 実際に取りに行った URL（置き換え後。複数なら代表）。 */
    public String lastResolvedUrl;

    @Override
    public String toString() {
        return title + "（" + kind.label() + "）";
    }
}
