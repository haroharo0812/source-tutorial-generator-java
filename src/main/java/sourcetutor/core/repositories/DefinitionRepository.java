package sourcetutor.core.repositories;

import sourcetutor.core.data.Database;
import sourcetutor.core.models.DefinitionSource;
import sourcetutor.core.models.DefinitionSourceKind;
import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;

/** 公式から取り込んだ定義（取得元・キーワード・機能・更新履歴）の読み書き。 */
public final class DefinitionRepository {
    private final Database db;

    public DefinitionRepository(Database db) {
        this.db = db;
    }

    /**
     * 更新履歴 1 行。
     *
     * @param updatedAt 反映した日時
     * @param sourceKey 取得元
     * @param added     追加の件数
     * @param changed   変更の件数
     * @param removed   削除の件数
     * @param message   取得の状態など
     */
    public record UpdateLog(LocalDateTime updatedAt, String sourceKey, int added, int changed, int removed, String message) { }

    public List<DefinitionSource> getSources(boolean onlyEnabled) throws SQLException {
        return db.query("SELECT source_key, title, url, source_kind, tech, fetch_order, is_enabled, remarks, last_fetched_at, last_status, "
                + "last_content_hash, last_resolved_url FROM dbo.m_definition_source "
                + (onlyEnabled ? "WHERE is_enabled = 1 " : "") + "ORDER BY fetch_order, source_key", r -> {
            var s = new DefinitionSource();
            s.sourceKey = r.getString(1);
            s.title = r.getString(2);
            s.url = r.getString(3);
            s.kind = DefinitionSourceKind.parse(r.getString(4));
            s.tech = DefinitionTech.parse(r.getString(5));
            s.fetchOrder = r.getInt(6);
            s.enabled = r.getBoolean(7);
            s.remarks = r.getString(8);
            s.lastFetchedAt = Database.getDateTime(r, "last_fetched_at");
            s.lastStatus = r.getString(10);
            s.lastContentHash = r.getString(11);
            s.lastResolvedUrl = r.getString(12);
            return s;
        });
    }

    public void updateSourceStatus(DefinitionSource s) throws SQLException {
        db.execute("UPDATE dbo.m_definition_source SET last_fetched_at = ?, last_status = ?, last_content_hash = ?, last_resolved_url = ? WHERE source_key = ?",
                s.lastFetchedAt, cut(s.lastStatus, 1000), s.lastContentHash, cut(s.lastResolvedUrl, 600), s.sourceKey);
    }

    public List<LanguageKeyword> getKeywords() throws SQLException {
        return db.query("SELECT language_keyword_id, tech, category, keyword, detail, doc_url, source_key FROM dbo.m_language_keyword ORDER BY tech, category, keyword", r -> {
            var k = new LanguageKeyword(DefinitionTech.parse(r.getString(2)), KeywordCategory.parse(r.getString(3)), r.getString(4),
                    r.getString(5), r.getString(6), r.getString(7));
            k.languageKeywordId = r.getInt(1);
            return k;
        });
    }

    public List<LanguageFeature> getFeatures() throws SQLException {
        return db.query("SELECT language_feature_id, tech, version, version_label, feature_name, description, doc_url, keywords, source_key "
                + "FROM dbo.m_language_feature ORDER BY tech, version, feature_name", r -> {
            var f = new LanguageFeature(DefinitionTech.parse(r.getString(2)), r.getString(3), r.getString(4), r.getString(5),
                    r.getString(6), r.getString(7), r.getString(8), r.getString(9));
            f.languageFeatureId = r.getInt(1);
            return f;
        });
    }

    /** 件数（画面の帯に出す）。 */
    public int[] counts() throws SQLException {
        int k = db.scalarInt("SELECT COUNT(*) FROM dbo.m_language_keyword");
        int f = db.scalarInt("SELECT COUNT(*) FROM dbo.m_language_feature");
        return new int[]{k, f};
    }

    public LocalDateTime lastFetchedAt() throws SQLException {
        var v = db.scalar("SELECT MAX(last_fetched_at) FROM dbo.m_definition_source");
        return v instanceof java.sql.Timestamp t ? t.toLocalDateTime() : null;
    }

    /**
     * 取得に成功した取得元の分だけ、定義を入れ替える（1 トランザクション）。失敗した取得元の行は触らない。
     */
    public void replace(Collection<String> sourceKeys, List<LanguageKeyword> keywords, List<LanguageFeature> features) throws SQLException {
        if (sourceKeys.isEmpty()) return;
        var keySet = new java.util.HashSet<>(sourceKeys);
        db.inTransaction(con -> {
            for (var key : sourceKeys) {
                Database.execute(con, "DELETE FROM dbo.m_language_keyword WHERE source_key = ?", key);
                Database.execute(con, "DELETE FROM dbo.m_language_feature WHERE source_key = ?", key);
            }
            // 一意キー（技術 + 分類 + 語 / 技術 + 版 + 機能名）で重複を落とす
            var uniqueKeywords = new LinkedHashMap<String, LanguageKeyword>();
            for (var k : keywords) if (keySet.contains(k.sourceKey)) uniqueKeywords.putIfAbsent(k.key(), k);
            var uniqueFeatures = new LinkedHashMap<String, LanguageFeature>();
            for (var f : features) if (keySet.contains(f.sourceKey)) uniqueFeatures.putIfAbsent(f.key(), f);
            // 技術・分類ごとに取得元は 1 つ（キーワードは JLS、型は API の索引…）なので、取得元で消せば一意キーはぶつからない
            insertKeywords(con, uniqueKeywords.values());
            insertFeatures(con, uniqueFeatures.values());
            return null;
        });
    }

    private static void insertKeywords(Connection con, Collection<LanguageKeyword> keywords) throws SQLException {
        try (var ps = con.prepareStatement("INSERT INTO dbo.m_language_keyword (tech, category, keyword, detail, doc_url, source_key) VALUES (?, ?, ?, ?, ?, ?)")) {
            int n = 0;
            for (var k : keywords) {
                Database.bind(ps, k.tech.name(), k.category.name(), cut(k.keyword, 380), cut(k.detail, 400), cut(k.docUrl, 1000), k.sourceKey);
                ps.addBatch();
                if (++n % 1000 == 0) ps.executeBatch();
            }
            ps.executeBatch();
        }
    }

    private static void insertFeatures(Connection con, Collection<LanguageFeature> features) throws SQLException {
        try (var ps = con.prepareStatement("INSERT INTO dbo.m_language_feature (tech, version, version_label, feature_name, description, doc_url, keywords, source_key) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            int n = 0;
            for (var f : features) {
                Database.bind(ps, f.tech.name(), cut(f.version, 40), cut(f.versionLabel, 200), cut(f.featureName, 600), cut(f.description, 2000),
                        cut(f.docUrl, 1000), cut(f.keywords, 600), f.sourceKey);
                ps.addBatch();
                if (++n % 1000 == 0) ps.executeBatch();
            }
            ps.executeBatch();
        }
    }

    public void addUpdateLog(String sourceKey, int added, int changed, int removed, String message) throws SQLException {
        db.execute("INSERT INTO dbo.t_definition_update_log (source_key, added_count, changed_count, removed_count, message) VALUES (?, ?, ?, ?, ?)",
                sourceKey, added, changed, removed, cut(message, 2000));
    }

    public List<UpdateLog> getUpdateLogs(int maxRows) throws SQLException {
        return db.query("SELECT TOP (" + Math.max(1, maxRows) + ") updated_at, source_key, added_count, changed_count, removed_count, message "
                        + "FROM dbo.t_definition_update_log ORDER BY definition_update_log_id DESC",
                r -> new UpdateLog(Database.getDateTime(r, "updated_at"), r.getString(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getString(6)));
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
