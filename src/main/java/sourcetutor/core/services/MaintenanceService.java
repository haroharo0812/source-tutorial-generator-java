package sourcetutor.core.services;

import sourcetutor.core.data.Database;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 登録データをすべて消して、初期状態（setup-database.ps1 の直後）に戻す。
 *
 * 消すのは t_project / t_tutorial / t_scan_log（子の表は ON DELETE CASCADE で一緒に消える）。
 * マスタ（設定・作り方のテンプレート・用語集・定義の取得元）は残す。
 * ⑦ で取り込んだ定義は任意（取り直しに通信と時間がかかるので、既定は残す）。
 */
public final class MaintenanceService {
    private final Database db;

    public MaintenanceService(Database db) {
        this.db = db;
    }

    /** 消える表・残る表と件数。 */
    public Map<String, Integer> counts() throws SQLException {
        var map = new LinkedHashMap<String, Integer>();
        for (var t : List.of("t_project", "t_source_file", "t_code_element", "t_file_dependency", "t_project_package", "t_scan_log",
                "t_tutorial", "t_tutorial_step", "t_tutorial_term", "m_language_keyword", "m_language_feature", "t_definition_update_log",
                "m_setting", "m_item_template", "m_glossary", "m_definition_source")) {
            map.put(t, db.scalarInt("SELECT COUNT(*) FROM dbo." + t));
        }
        return map;
    }

    /** 表の日本語の説明。 */
    public static String describe(String table) {
        return switch (table) {
            case "t_project" -> "登録したプロジェクト";
            case "t_source_file" -> "登録したファイル（本文）";
            case "t_code_element" -> "構造（クラス・メソッド）";
            case "t_file_dependency" -> "ファイル間の依存";
            case "t_project_package" -> "pom.xml の依存・プラグイン";
            case "t_scan_log" -> "読み込みのログ";
            case "t_tutorial" -> "生成した手順書";
            case "t_tutorial_step" -> "手順書の手順";
            case "t_tutorial_term" -> "手順書の用語";
            case "m_language_keyword" -> "⑦ で取り込んだキーワード・API";
            case "m_language_feature" -> "⑦ で取り込んだ JEP・リリース・最新版";
            case "t_definition_update_log" -> "⑦ の更新履歴";
            case "m_setting" -> "設定（マスタ）";
            case "m_item_template" -> "作り方のテンプレート（マスタ）";
            case "m_glossary" -> "用語集（マスタ）";
            case "m_definition_source" -> "定義の取得元（マスタ）";
            default -> table;
        };
    }

    /** 全消去する。戻り値は消したプロジェクトの数。 */
    public int resetAll(boolean includeDefinitions) throws SQLException {
        return db.inTransaction(con -> {
            int projects = Database.execute(con, "DELETE FROM dbo.t_project");
            Database.execute(con, "DELETE FROM dbo.t_tutorial");
            Database.execute(con, "DELETE FROM dbo.t_scan_log");
            var reseed = new java.util.ArrayList<>(List.of("t_project", "t_source_file", "t_code_element", "t_file_dependency",
                    "t_project_package", "t_scan_log", "t_tutorial", "t_tutorial_step", "t_tutorial_term"));
            if (includeDefinitions) {
                Database.execute(con, "DELETE FROM dbo.m_language_keyword");
                Database.execute(con, "DELETE FROM dbo.m_language_feature");
                Database.execute(con, "DELETE FROM dbo.t_definition_update_log");
                Database.execute(con, "UPDATE dbo.m_definition_source SET last_fetched_at = NULL, last_status = NULL, last_content_hash = NULL, last_resolved_url = NULL");
                reseed.addAll(List.of("m_language_keyword", "m_language_feature", "t_definition_update_log"));
            }
            for (var t : reseed) {
                // 採番を 1 に戻す（次に入る行が 1 番になる）。
                // 一度も行を入れていない表で RESEED 0 をすると次が 0 番になるので、採番したことのある表だけ戻す
                Database.execute(con, "IF EXISTS (SELECT 1 FROM sys.identity_columns WHERE object_id = OBJECT_ID('dbo." + t + "') AND last_value IS NOT NULL) "
                        + "DBCC CHECKIDENT ('dbo." + t + "', RESEED, 0) WITH NO_INFOMSGS");
            }
            return projects;
        });
    }
}
