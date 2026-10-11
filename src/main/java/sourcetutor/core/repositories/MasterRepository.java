package sourcetutor.core.repositories;

import sourcetutor.core.data.Database;
import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.ItemTemplate;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** マスタ（設定・作り方のテンプレート・用語集）の読み書き。 */
public final class MasterRepository {
    private final Database db;

    public MasterRepository(Database db) {
        this.db = db;
    }

    public Map<String, String> getSettings() throws SQLException {
        var map = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        for (var row : db.query("SELECT setting_key, setting_value FROM dbo.m_setting",
                r -> new String[]{r.getString(1), r.getString(2)})) {
            map.put(row[0], row[1] == null ? "" : row[1]);
        }
        return map;
    }

    public String getSetting(String key, String fallback) throws SQLException {
        var v = (String) db.scalar("SELECT setting_value FROM dbo.m_setting WHERE setting_key = ?", key);
        return v == null || v.isBlank() ? fallback : v;
    }

    public static int getInt(Map<String, String> settings, String key, int fallback) {
        var v = settings.get(key);
        if (v == null || v.isBlank()) return fallback;
        try {
            return Integer.parseInt(v.strip());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public void setSetting(String key, String value) throws SQLException {
        int n = db.execute("UPDATE dbo.m_setting SET setting_value = ?, updated_at = SYSDATETIME() WHERE setting_key = ?", value, key);
        if (n == 0) db.execute("INSERT INTO dbo.m_setting (setting_key, setting_value) VALUES (?, ?)", key, value);
    }

    public List<ItemTemplate> getItemTemplates() throws SQLException {
        return db.query("SELECT match_kind, match_value, language, template_name, dialog_path, priority, remarks "
                        + "FROM dbo.m_item_template ORDER BY priority, item_template_id",
                r -> new ItemTemplate(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getInt(6), r.getString(7)));
    }

    public List<GlossaryEntry> getGlossary() throws SQLException {
        return db.query("SELECT term, reading, category, description, detect_token FROM dbo.m_glossary ORDER BY glossary_id",
                r -> new GlossaryEntry(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5)));
    }
}
