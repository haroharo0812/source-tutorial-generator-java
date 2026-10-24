/* =====================================================================
   ソースコード解説手順書ジェネレーター (Java版)  スキーマ定義
   対象: SQL Server 2022 Express (localhost\SQLEXPRESS)
   実行: sqlcmd -S .\SQLEXPRESS -E -f 65001 -i db\01_schema.sql
   ※ このファイルは BOM 無し UTF-8 のため -f 65001 を必ず付ける
   ※ 何度実行しても同じ結果になる（無い表だけ作る）
   ===================================================================== */
SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;
GO

IF DB_ID('SourceTutorJavaDb') IS NULL
BEGIN
    CREATE DATABASE SourceTutorJavaDb;
END
GO

/* SQL Server Express は新しい DB を AUTO_CLOSE ON で作る。使っていない間に DB が閉じ、
   アプリを起動するたびに開き直して数秒遅れるので OFF にする（既にある DB にも効く） */
IF EXISTS (SELECT 1 FROM sys.databases WHERE name = N'SourceTutorJavaDb' AND is_auto_close_on = 1)
    ALTER DATABASE [SourceTutorJavaDb] SET AUTO_CLOSE OFF;
GO

ALTER DATABASE SourceTutorJavaDb SET RECOVERY SIMPLE;
GO

USE SourceTutorJavaDb;
GO

/* ---------------------------------------------------------------
   マスタ
   --------------------------------------------------------------- */

/* 設定値（走査の条件・生成の既定値・定義の取得条件） */
IF OBJECT_ID('dbo.m_setting') IS NULL
BEGIN
    CREATE TABLE dbo.m_setting
    (
        setting_key   nvarchar(100)  NOT NULL,
        setting_value nvarchar(2000) NULL,
        description   nvarchar(400)  NULL,
        updated_at    datetime2(0)   NOT NULL CONSTRAINT DF_m_setting_updated DEFAULT SYSDATETIME(),
        CONSTRAINT PK_m_setting PRIMARY KEY (setting_key)
    );
END
GO

/* 役割・拡張子から「VS Code でどうやって作るか」を引く表 */
IF OBJECT_ID('dbo.m_item_template') IS NULL
BEGIN
    CREATE TABLE dbo.m_item_template
    (
        item_template_id int IDENTITY(1,1) NOT NULL,
        match_kind       nvarchar(20)  NOT NULL,   -- filename / role / extension
        match_value      nvarchar(120) NOT NULL,
        language         nvarchar(30)  NOT NULL,
        template_name    nvarchar(120) NOT NULL,   -- VS Code の [New Java File] で選ぶ種類（Class / Interface …）
        dialog_path      nvarchar(400) NOT NULL,   -- 操作の道筋
        priority         int           NOT NULL CONSTRAINT DF_m_item_template_pri DEFAULT 100,
        remarks          nvarchar(800) NULL,
        CONSTRAINT PK_m_item_template PRIMARY KEY (item_template_id)
    );
    CREATE INDEX IX_m_item_template_match ON dbo.m_item_template (match_kind, match_value);
END
GO

/* 初心者向け用語集のマスタ。detect_token がソースに出てきたときだけ手順書に載せる */
IF OBJECT_ID('dbo.m_glossary') IS NULL
BEGIN
    CREATE TABLE dbo.m_glossary
    (
        glossary_id  int IDENTITY(1,1) NOT NULL,
        term         nvarchar(200)  NOT NULL,
        reading      nvarchar(200)  NULL,
        category     nvarchar(60)   NOT NULL,
        description  nvarchar(2000) NOT NULL,
        detect_token nvarchar(200)  NULL,
        CONSTRAINT PK_m_glossary PRIMARY KEY (glossary_id),
        CONSTRAINT UQ_m_glossary_term UNIQUE (term)
    );
END
GO

/* ---------------------------------------------------------------
   取り込んだソースコード
   --------------------------------------------------------------- */

IF OBJECT_ID('dbo.t_project') IS NULL
BEGIN
    CREATE TABLE dbo.t_project
    (
        project_id     int IDENTITY(1,1) NOT NULL,
        project_name   nvarchar(400)  NOT NULL,
        root_path      nvarchar(1000) NOT NULL,
        note           nvarchar(2000) NULL,
        detected_kind  nvarchar(600)  NULL,
        file_count     int            NOT NULL CONSTRAINT DF_t_project_fc DEFAULT 0,
        total_lines    int            NOT NULL CONSTRAINT DF_t_project_tl DEFAULT 0,
        total_bytes    bigint         NOT NULL CONSTRAINT DF_t_project_tb DEFAULT 0,
        scanned_at     datetime2(0)   NOT NULL CONSTRAINT DF_t_project_sa DEFAULT SYSDATETIME(),
        created_at     datetime2(0)   NOT NULL CONSTRAINT DF_t_project_ca DEFAULT SYSDATETIME(),
        CONSTRAINT PK_t_project PRIMARY KEY (project_id)
    );
    CREATE INDEX IX_t_project_name ON dbo.t_project (project_name);
END
GO

/* relative_path は UNIQUE キーに含める。キーは 1,700 バイトまでなので nvarchar(800)（1,600 バイト）+ int に抑える */
IF OBJECT_ID('dbo.t_source_file') IS NULL
BEGIN
    CREATE TABLE dbo.t_source_file
    (
        source_file_id   int IDENTITY(1,1) NOT NULL,
        project_id       int            NOT NULL,
        relative_path    nvarchar(800)  NOT NULL,
        file_name        nvarchar(400)  NOT NULL,
        extension        nvarchar(60)   NOT NULL,
        language         nvarchar(30)   NOT NULL,
        file_role        nvarchar(40)   NOT NULL,
        is_generated     bit            NOT NULL CONSTRAINT DF_t_source_file_gen DEFAULT 0,
        generated_reason nvarchar(600)  NULL,
        owning_module    nvarchar(400)  NULL,
        package_name     nvarchar(600)  NULL,
        line_count       int            NOT NULL CONSTRAINT DF_t_source_file_lc DEFAULT 0,
        byte_size        bigint         NOT NULL CONSTRAINT DF_t_source_file_bs DEFAULT 0,
        sha256           char(64)       NULL,
        content          nvarchar(max)  NULL,
        teach_order      int            NOT NULL CONSTRAINT DF_t_source_file_to DEFAULT 0,
        layer            nvarchar(40)   NULL,
        summary          nvarchar(2000) NULL,
        registered_at    datetime2(0)   NOT NULL CONSTRAINT DF_t_source_file_ra DEFAULT SYSDATETIME(),
        CONSTRAINT PK_t_source_file PRIMARY KEY (source_file_id),
        CONSTRAINT FK_t_source_file_project FOREIGN KEY (project_id)
            REFERENCES dbo.t_project (project_id) ON DELETE CASCADE,
        CONSTRAINT UQ_t_source_file_path UNIQUE (project_id, relative_path)
    );
    CREATE INDEX IX_t_source_file_role  ON dbo.t_source_file (project_id, file_role);
    CREATE INDEX IX_t_source_file_order ON dbo.t_source_file (project_id, teach_order);
END
GO

/* クラス・メソッドなどの構造。親子はファイル内の通し番号（element_seq / parent_seq）でつなぐ
   （IDENTITY を親に使うと、まとめて登録したときに親の番号が分からないため） */
IF OBJECT_ID('dbo.t_code_element') IS NULL
BEGIN
    CREATE TABLE dbo.t_code_element
    (
        code_element_id int IDENTITY(1,1) NOT NULL,
        source_file_id  int            NOT NULL,
        element_seq     int            NOT NULL,
        parent_seq      int            NOT NULL CONSTRAINT DF_t_code_element_ps DEFAULT 0,
        element_kind    nvarchar(30)   NOT NULL,
        element_name    nvarchar(400)  NOT NULL,
        signature       nvarchar(2000) NULL,
        modifiers       nvarchar(200)  NULL,
        base_types      nvarchar(1000) NULL,
        annotations     nvarchar(600)  NULL,
        start_line      int            NOT NULL CONSTRAINT DF_t_code_element_sl DEFAULT 0,
        end_line        int            NOT NULL CONSTRAINT DF_t_code_element_el DEFAULT 0,
        depth           int            NOT NULL CONSTRAINT DF_t_code_element_dp DEFAULT 0,
        doc_comment     nvarchar(2000) NULL,
        CONSTRAINT PK_t_code_element PRIMARY KEY (code_element_id),
        CONSTRAINT FK_t_code_element_file FOREIGN KEY (source_file_id)
            REFERENCES dbo.t_source_file (source_file_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_code_element_file ON dbo.t_code_element (source_file_id, element_seq);
END
GO

IF OBJECT_ID('dbo.t_file_dependency') IS NULL
BEGIN
    CREATE TABLE dbo.t_file_dependency
    (
        file_dependency_id int IDENTITY(1,1) NOT NULL,
        project_id         int            NOT NULL,
        from_file_id       int            NOT NULL,
        to_file_id         int            NULL,
        dependency_kind    nvarchar(30)   NOT NULL,
        detail             nvarchar(2000) NULL,
        CONSTRAINT PK_t_file_dependency PRIMARY KEY (file_dependency_id),
        CONSTRAINT FK_t_file_dependency_project FOREIGN KEY (project_id)
            REFERENCES dbo.t_project (project_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_file_dependency_from ON dbo.t_file_dependency (project_id, from_file_id);
END
GO

/* pom.xml の依存とプラグイン */
IF OBJECT_ID('dbo.t_project_package') IS NULL
BEGIN
    CREATE TABLE dbo.t_project_package
    (
        project_package_id int IDENTITY(1,1) NOT NULL,
        project_id         int            NOT NULL,
        pom_path           nvarchar(800)  NOT NULL,
        package_kind       nvarchar(20)   NOT NULL,   -- dependency / plugin
        group_id           nvarchar(300)  NOT NULL,
        artifact_id        nvarchar(300)  NOT NULL,
        package_version    nvarchar(200)  NULL,
        raw_version        nvarchar(200)  NULL,
        scope              nvarchar(40)   NULL,
        purpose            nvarchar(1000) NULL,
        CONSTRAINT PK_t_project_package PRIMARY KEY (project_package_id),
        CONSTRAINT FK_t_project_package_project FOREIGN KEY (project_id)
            REFERENCES dbo.t_project (project_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_project_package ON dbo.t_project_package (project_id);
END
GO

IF OBJECT_ID('dbo.t_scan_log') IS NULL
BEGIN
    CREATE TABLE dbo.t_scan_log
    (
        scan_log_id int IDENTITY(1,1) NOT NULL,
        project_id  int            NULL,
        logged_at   datetime2(0)   NOT NULL CONSTRAINT DF_t_scan_log_at DEFAULT SYSDATETIME(),
        log_level   nvarchar(20)   NOT NULL,
        category    nvarchar(60)   NOT NULL,
        message     nvarchar(4000) NOT NULL,
        CONSTRAINT PK_t_scan_log PRIMARY KEY (scan_log_id)
    );
    CREATE INDEX IX_t_scan_log_at ON dbo.t_scan_log (project_id, logged_at DESC);
END
GO

/* ---------------------------------------------------------------
   生成した手順書
   --------------------------------------------------------------- */

IF OBJECT_ID('dbo.t_tutorial') IS NULL
BEGIN
    CREATE TABLE dbo.t_tutorial
    (
        tutorial_id   int IDENTITY(1,1) NOT NULL,
        project_id    int            NOT NULL,
        title         nvarchar(600)  NOT NULL,
        subtitle      nvarchar(1000) NULL,
        options_json  nvarchar(max)  NULL,
        step_count    int            NOT NULL CONSTRAINT DF_t_tutorial_sc DEFAULT 0,
        chapter_count int            NOT NULL CONSTRAINT DF_t_tutorial_cc DEFAULT 0,
        generated_at  datetime2(0)   NOT NULL CONSTRAINT DF_t_tutorial_ga DEFAULT SYSDATETIME(),
        CONSTRAINT PK_t_tutorial PRIMARY KEY (tutorial_id),
        CONSTRAINT FK_t_tutorial_project FOREIGN KEY (project_id)
            REFERENCES dbo.t_project (project_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_tutorial_project ON dbo.t_tutorial (project_id, generated_at DESC);
END
GO

/* checkpoint は T-SQL の予約語なので列名は check_point にする */
IF OBJECT_ID('dbo.t_tutorial_step') IS NULL
BEGIN
    CREATE TABLE dbo.t_tutorial_step
    (
        tutorial_step_id int IDENTITY(1,1) NOT NULL,
        tutorial_id      int            NOT NULL,
        chapter_no       int            NOT NULL,
        chapter_title    nvarchar(600)  NOT NULL,
        step_no          int            NOT NULL,
        step_label       nvarchar(40)   NOT NULL,
        title            nvarchar(1000) NOT NULL,
        step_kind        nvarchar(40)   NOT NULL,
        target_path      nvarchar(1000) NULL,
        source_file_id   int            NULL,
        is_generated     bit            NOT NULL CONSTRAINT DF_t_tutorial_step_gen DEFAULT 0,
        goal             nvarchar(2000) NULL,
        operations_title nvarchar(60)   NULL,
        operations       nvarchar(max)  NULL,
        body             nvarchar(max)  NULL,
        code_block       nvarchar(max)  NULL,
        code_language    nvarchar(30)   NULL,
        explanation      nvarchar(max)  NULL,
        check_point      nvarchar(max)  NULL,
        pitfalls         nvarchar(max)  NULL,
        CONSTRAINT PK_t_tutorial_step PRIMARY KEY (tutorial_step_id),
        CONSTRAINT FK_t_tutorial_step_tutorial FOREIGN KEY (tutorial_id)
            REFERENCES dbo.t_tutorial (tutorial_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_tutorial_step_order ON dbo.t_tutorial_step (tutorial_id, step_no);
END
GO

IF OBJECT_ID('dbo.t_tutorial_term') IS NULL
BEGIN
    CREATE TABLE dbo.t_tutorial_term
    (
        tutorial_term_id int IDENTITY(1,1) NOT NULL,
        tutorial_id      int            NOT NULL,
        term             nvarchar(400)  NOT NULL,
        category         nvarchar(60)   NOT NULL,
        description      nvarchar(4000) NOT NULL,
        CONSTRAINT PK_t_tutorial_term PRIMARY KEY (tutorial_term_id),
        CONSTRAINT FK_t_tutorial_term_tutorial FOREIGN KEY (tutorial_id)
            REFERENCES dbo.t_tutorial (tutorial_id) ON DELETE CASCADE
    );
    CREATE INDEX IX_t_tutorial_term ON dbo.t_tutorial_term (tutorial_id);
END
GO

/* ---------------------------------------------------------------
   公式から取り込む定義（⑦ 定義の更新）
   --------------------------------------------------------------- */

/* 取得元。URL を変えたいときはこの表を直す。URL の {JLS} {JDK} {API} {GROUP} {ARTIFACT} は取得時に置き換える */
IF OBJECT_ID('dbo.m_definition_source') IS NULL
BEGIN
    CREATE TABLE dbo.m_definition_source
    (
        source_key        nvarchar(40)   NOT NULL,
        title             nvarchar(200)  NOT NULL,
        url               nvarchar(600)  NOT NULL,
        source_kind       nvarchar(30)   NOT NULL,
        tech              nvarchar(20)   NOT NULL,
        fetch_order       int            NOT NULL CONSTRAINT DF_m_definition_source_fo DEFAULT 100,
        is_enabled        bit            NOT NULL CONSTRAINT DF_m_definition_source_en DEFAULT 1,
        remarks           nvarchar(1000) NULL,
        last_fetched_at   datetime2(0)   NULL,
        last_status       nvarchar(1000) NULL,
        last_content_hash char(64)       NULL,
        last_resolved_url nvarchar(600)  NULL,
        CONSTRAINT PK_m_definition_source PRIMARY KEY (source_key)
    );
END
GO

/* キーワード・演算子・API（モジュール・パッケージ・型）。同じ綴りが技術をまたいで出るので 技術 + 分類 + 語 で一意
   UNIQUE キーは 1,700 バイトまで。nvarchar は 1 文字 2 バイトなので (20 + 30 + 380) × 2 = 860 バイトに収める
   （型の完全修飾名は長いもので 90 文字ほど） */
IF OBJECT_ID('dbo.m_language_keyword') IS NULL
BEGIN
    CREATE TABLE dbo.m_language_keyword
    (
        language_keyword_id int IDENTITY(1,1) NOT NULL,
        tech                nvarchar(20)   NOT NULL,
        category            nvarchar(30)   NOT NULL,
        keyword             nvarchar(380)  NOT NULL,
        detail              nvarchar(400)  NULL,
        doc_url             nvarchar(1000) NULL,
        source_key          nvarchar(40)   NOT NULL,
        updated_at          datetime2(0)   NOT NULL CONSTRAINT DF_m_language_keyword_ua DEFAULT SYSDATETIME(),
        CONSTRAINT PK_m_language_keyword PRIMARY KEY (language_keyword_id),
        CONSTRAINT UQ_m_language_keyword UNIQUE (tech, category, keyword)
    );
    CREATE INDEX IX_m_language_keyword_source ON dbo.m_language_keyword (source_key);
END
GO

/* 版ごとの機能（JEP・JDK のリリース・仕様書の版・Maven の最新版） */
IF OBJECT_ID('dbo.m_language_feature') IS NULL
BEGIN
    CREATE TABLE dbo.m_language_feature
    (
        language_feature_id int IDENTITY(1,1) NOT NULL,
        tech                nvarchar(20)   NOT NULL,
        version             nvarchar(40)   NOT NULL,
        version_label       nvarchar(200)  NULL,
        feature_name        nvarchar(600)  NOT NULL,
        description         nvarchar(2000) NULL,
        doc_url             nvarchar(1000) NULL,
        keywords            nvarchar(600)  NULL,
        source_key          nvarchar(40)   NOT NULL,
        updated_at          datetime2(0)   NOT NULL CONSTRAINT DF_m_language_feature_ua DEFAULT SYSDATETIME(),
        CONSTRAINT PK_m_language_feature PRIMARY KEY (language_feature_id),
        CONSTRAINT UQ_m_language_feature UNIQUE (tech, version, feature_name)
    );
    CREATE INDEX IX_m_language_feature_source ON dbo.m_language_feature (source_key);
END
GO

/* 更新の履歴（いつ・どこから・何件変わったか） */
IF OBJECT_ID('dbo.t_definition_update_log') IS NULL
BEGIN
    CREATE TABLE dbo.t_definition_update_log
    (
        definition_update_log_id int IDENTITY(1,1) NOT NULL,
        updated_at    datetime2(0)   NOT NULL CONSTRAINT DF_t_definition_update_log_ua DEFAULT SYSDATETIME(),
        source_key    nvarchar(40)   NOT NULL,
        added_count   int            NOT NULL CONSTRAINT DF_t_definition_update_log_ac DEFAULT 0,
        changed_count int            NOT NULL CONSTRAINT DF_t_definition_update_log_cc DEFAULT 0,
        removed_count int            NOT NULL CONSTRAINT DF_t_definition_update_log_rc DEFAULT 0,
        message       nvarchar(2000) NULL,
        CONSTRAINT PK_t_definition_update_log PRIMARY KEY (definition_update_log_id)
    );
    CREATE INDEX IX_t_definition_update_log_at ON dbo.t_definition_update_log (updated_at DESC);
END
GO

PRINT 'SourceTutorJavaDb schema ready.';
GO
