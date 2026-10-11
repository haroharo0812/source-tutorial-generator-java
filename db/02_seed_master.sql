/* =====================================================================
   マスタ初期データ
   実行: sqlcmd -S .\SQLEXPRESS -E -f 65001 -i db\02_seed_master.sql
   何度実行しても同じ結果になるように MERGE で「無いものだけ」入れる（手で直した値は上書きしない）
   ===================================================================== */
SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
GO

USE SourceTutorJavaDb;
GO

/* ------------------------------ m_setting ------------------------------ */
MERGE dbo.m_setting AS t
USING (VALUES
    (N'scan.include_extensions',
     N'.java;.xml;.sql;.properties;.json;.yml;.yaml;.md;.txt;.ps1;.psm1;.bat;.cmd;.sh;.py;.html;.css;.js;.mf;.gitignore;.gitattributes;.fxml',
     N'本文を読み込む拡張子（; 区切り）'),
    (N'scan.exclude_directories',
     N'target;.git;.idea;.vscode;.settings;node_modules;out;bin;.gradle',
     N'中を見ないフォルダー名（; 区切り）'),
    (N'scan.binary_roots', N'src;native;lib', N'画像や DLL を「コピーするファイル」として記録する、ルート直下のフォルダー名'),
    (N'scan.max_file_kb', N'1024', N'これより大きいファイルは本文を保存しない（KB）'),
    (N'tutorial.default_title_suffix', N' をゼロから作る手順書（VS Code + Maven + JDK）', N'手順書の既定タイトルの後ろに付ける文字'),
    (N'tutorial.long_file_lines', N'600', N'これより長いファイルには「一度に貼る」注意を付ける'),
    (N'export.default_folder', N'', N'書き出し先の既定フォルダー（空ならドキュメント\SourceTutorJava）'),
    (N'definition.timeout_seconds', N'60', N'公式から取得するときの待ち時間（秒）'),
    (N'definition.user_agent', N'SourceTutorJava/1.0 (+definition-updater)', N'公式から取得するときの User-Agent'),
    (N'definition.jep_from', N'10', N'JEP 一覧を取る最初の JDK の版（openjdk.org/projects/jdk/{N}/ は 10 から）'),
    (N'definition.default_jls', N'25', N'版一覧が取れなかったときに使う JLS の版'),
    (N'definition.maven_base',
     N'org.apache.maven.plugins:maven-compiler-plugin;org.apache.maven.plugins:maven-surefire-plugin;org.apache.maven.plugins:maven-jar-plugin;org.apache.maven.plugins:maven-dependency-plugin;org.apache.maven.archetypes:maven-archetype-quickstart;org.junit.jupiter:junit-jupiter',
     N'登録したソースの pom.xml に無くても最新版を調べる Maven の座標（; 区切り。手順書の新規作成の章で使う）')
) AS s (setting_key, setting_value, description)
ON t.setting_key = s.setting_key
WHEN NOT MATCHED THEN
    INSERT (setting_key, setting_value, description) VALUES (s.setting_key, s.setting_value, s.description);
GO

/* --------------------------- m_item_template --------------------------- */
/* VS Code（Extension Pack for Java）で 1 ファイルを作る操作。{folder} は置き場所のフォルダーに置き換える */
MERGE dbo.m_item_template AS t
USING (VALUES
    (N'filename',  N'module-info.java',  N'Java', N'New File', N'エクスプローラーで src/main/java を右クリック > [新しいファイル...] > module-info.java と入力', 10, N'モジュールを使うときだけ必要。使わないプロジェクトには無い。'),
    (N'filename',  N'package-info.java', N'Java', N'New File', N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > package-info.java と入力', 10, N'パッケージの説明（Javadoc）だけを書くファイル。'),
    (N'role',      N'CLASS',            N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 50, N'名前を入れて Enter を押すと、package 文とクラスの枠が入った状態で開く。'),
    (N'role',      N'INTERFACE',        N'Java', N'Interface',  N'エクスプローラーで {folder} を右クリック > [New Java File] > [Interface]', 50, N''),
    (N'role',      N'ENUM',             N'Java', N'Enum',       N'エクスプローラーで {folder} を右クリック > [New Java File] > [Enum]', 50, N''),
    (N'role',      N'RECORD',           N'Java', N'Record',     N'エクスプローラーで {folder} を右クリック > [New Java File] > [Record]', 50, N'record は JDK 16 以降。pom.xml の maven.compiler.release が 16 未満だと赤い波線になる。'),
    (N'role',      N'ANNOTATION',       N'Java', N'Annotation', N'エクスプローラーで {folder} を右クリック > [New Java File] > [Annotation]', 50, N''),
    (N'role',      N'EXCEPTION',        N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 50, N'例外クラスは Exception か RuntimeException を継承する。'),
    (N'role',      N'SWING_WINDOW',     N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 40, N'VS Code には画面デザイナーが無いので、画面の部品はコードで並べる（このファイルの中身がそのまま画面の設計図になる）。'),
    (N'role',      N'SWING_COMPONENT',  N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 40, N'画面部品もコードで組む。見た目は画面を開いて確かめる。'),
    (N'role',      N'ENTRY_POINT',      N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 30, N'クラスの中で main と入力して Ctrl+Space を押すと、main メソッドのひな形が入る。'),
    (N'role',      N'TEST',             N'Java', N'Class',      N'エクスプローラーで {folder} を右クリック > [New Java File] > [Class]', 30, N'テストは src/test/java の、テストする相手と同じパッケージに作る。'),
    (N'role',      N'BINARY_ASSET',     N'Binary', N'Copy',     N'元のファイルをエクスプローラー（Windows）でコピーし、VS Code のエクスプローラーの {folder} へ貼り付ける', 30, N'画像・アイコン・DLL は文字で書けないので、元のファイルをコピーする。'),
    (N'extension', N'.sql',             N'Sql',  N'New File',   N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N'拡張子は .sql。SSMS で開いて実行することもできる。'),
    (N'extension', N'.properties',      N'Properties', N'New File', N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N'src/main/resources に置いたものは JAR の中に入り、getResource で読める。'),
    (N'extension', N'.json',            N'Json', N'New File',   N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N''),
    (N'extension', N'.xml',             N'Xml',  N'New File',   N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N''),
    (N'extension', N'.md',              N'Markdown', N'New File', N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N'Ctrl+Shift+V でプレビューを見ながら書ける。'),
    (N'extension', N'.ps1',             N'PowerShell', N'New File', N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N'日本語を含む .ps1 は BOM 付き UTF-8 で保存すると Windows PowerShell 5.1 でも文字化けしない（右下の [UTF-8] をクリック > [エンコード付きで保存] > [UTF-8 with BOM]）。'),
    (N'extension', N'.txt',             N'Text', N'New File',   N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 100, N''),
    (N'extension', N'*',                N'Text', N'New File',   N'エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力', 999, N'')
) AS s (match_kind, match_value, language, template_name, dialog_path, priority, remarks)
ON t.match_kind = s.match_kind AND t.match_value = s.match_value
WHEN NOT MATCHED THEN
    INSERT (match_kind, match_value, language, template_name, dialog_path, priority, remarks)
    VALUES (s.match_kind, s.match_value, s.language, s.template_name, s.dialog_path, s.priority, s.remarks);
GO

/* ------------------------------ m_glossary ------------------------------ */
/* detect_token がソースのどこかに出てきたときだけ、その手順書の用語集に載せる（NULL は常に載せる） */
MERGE dbo.m_glossary AS t
USING (VALUES
    (N'JDK',               N'ジェイディーケー', N'開発環境', N'Java Development Kit。Java のプログラムをコンパイル（javac）・実行（java）・配布（jpackage）するための道具一式。', NULL),
    (N'Maven',             N'メイヴン', N'開発環境', N'Java のビルド道具。pom.xml に書いた依存ライブラリを Maven Central から取ってきて、コンパイル・テスト・JAR 作りまでを mvn コマンド 1 つで行う。', N'<project'),
    (N'pom.xml',           NULL, N'Maven', N'Maven のプロジェクトの設計図。groupId / artifactId / version と、依存（dependencies）・ビルドのしかた（build / plugins）を書く。', N'<project'),
    (N'groupId / artifactId / version', NULL, N'Maven', N'ライブラリの住所（座標）。groupId は組織、artifactId は部品の名前、version は版。3 つで 1 つのライブラリが決まる。', N'<groupId>'),
    (N'依存（dependency）', NULL, N'Maven', N'このプロジェクトが使う外部のライブラリ。pom.xml の dependencies に書くと、Maven が自動でダウンロードしてクラスパスに入れる。', N'<dependency>'),
    (N'scope',             NULL, N'Maven', N'依存を使う場面。compile（既定・本番でも使う）/ test（テストだけ）/ provided（実行環境が用意する）/ runtime（実行時だけ）。', N'<scope>'),
    (N'プラグイン（plugin）', NULL, N'Maven', N'Maven の仕事（コンパイル・テスト・JAR 作り・コピー）をする部品。build / plugins に書いて、版や設定を決める。', N'<plugin>'),
    (N'Maven Central',     NULL, N'Maven', N'Maven の公式の部品置き場（repo.maven.apache.org）。依存とプラグインは既定でここから取ってくる。', N'<dependency>'),
    (N'target フォルダー', NULL, N'Maven', N'mvn が作ったものを置くフォルダー（.class・JAR・テスト結果）。mvn clean で丸ごと消える。手で作ったり、Git に入れたりしない。', N'<project'),
    (N'パッケージ（package）', NULL, N'Java の基本', N'クラスを入れるフォルダーのようなもの。package kikan.core.models; と書いたファイルは src/main/java/kikan/core/models に置く（パッケージ名とフォルダーの並びは必ず一致させる）。', N'package '),
    (N'import',            NULL, N'Java の基本', N'別のパッケージのクラスを、パッケージ名を付けずに使えるようにする宣言。java.lang（String など）は書かなくても使える。', N'import '),
    (N'クラス（class）',   NULL, N'Java の基本', N'データ（フィールド）と処理（メソッド）をまとめた設計図。new で実体（インスタンス）を作って使う。public なクラスはファイル名と同じ名前にする。', N'class '),
    (N'メソッド',          NULL, N'Java の基本', N'クラスの中に書く処理のまとまり。戻り値の型・名前・引数で宣言する。', N'('),
    (N'フィールド',        NULL, N'Java の基本', N'クラスが持つ値（変数）。', N';'),
    (N'コンストラクター',  NULL, N'Java の基本', N'new でインスタンスを作るときに最初に動く処理。名前はクラス名と同じで、戻り値の型を書かない。', N'new '),
    (N'アクセス修飾子',    NULL, N'Java の基本', N'public（どこからでも）/ protected（同じパッケージと継承先）/ 何も書かない（同じパッケージ）/ private（そのクラスの中だけ）。', N'private '),
    (N'static',            NULL, N'Java の基本', N'インスタンスを作らずに「クラス名.名前」で使えるメンバー。', N'static '),
    (N'final',             NULL, N'Java の基本', N'一度入れたら変えられない変数、上書きできないメソッド、継承できないクラスに付ける印。', N'final '),
    (N'継承（extends）',   NULL, N'Java の基本', N'既にあるクラスの機能を受け継いで、新しいクラスを作ること。Java のクラスが継承できるのは 1 つだけ。', N'extends '),
    (N'実装（implements）', NULL, N'Java の基本', N'インターフェイスの約束（メソッド）を、そのクラスで中身を書いて満たすこと。複数書ける。', N'implements '),
    (N'@Override',         NULL, N'Java の基本', N'親クラスやインターフェイスのメソッドを上書きしている印。名前を打ち間違えるとコンパイルエラーで教えてくれる。', N'@Override'),
    (N'例外（Exception）', NULL, N'Java の基本', N'処理の途中で起きた問題を表すオブジェクト。throw で投げ、try / catch で受け止める。', N'catch'),
    (N'ジェネリクス',      NULL, N'Java の基本', N'List<String> のように、入れ物に入る型を < > で指定する書き方。', N'<'),
    (N'コレクション（List / Map / Set）', NULL, N'標準 API', N'複数の値を入れる入れ物。List は順番つき、Map は「キー → 値」、Set は重複なし。', N'List<'),
    (N'ラムダ式',          NULL, N'Java の書き方', N'(引数) -> 処理 の形で、処理そのものを値として渡す書き方。ボタンを押したときの処理などに使う。', N'->'),
    (N'Stream API',        NULL, N'標準 API', N'一覧に対して filter（絞り込み）/ map（変換）/ collect（集める）をつなげて書く仕組み。', N'.stream()'),
    (N'BigDecimal',        NULL, N'標準 API', N'お金の計算に使う、誤差の出ない 10 進数の数。+ - は使えず、add / subtract / multiply で計算する。', N'BigDecimal'),
    (N'LocalDate / LocalDateTime', NULL, N'標準 API', N'日付・日時を表す型（java.time）。', N'LocalDate'),
    (N'JDBC',              NULL, N'データベース', N'Java からデータベースへ接続して SQL を実行する標準の仕組み（java.sql）。データベースごとの JDBC ドライバー（SQL Server なら mssql-jdbc）を依存に入れて使う。', N'java.sql'),
    (N'Connection / PreparedStatement / ResultSet', NULL, N'データベース', N'JDBC の 3 つの主役。Connection は接続、PreparedStatement は ? に値を入れて実行する SQL、ResultSet は検索結果の行。', N'PreparedStatement'),
    (N'Windows 統合認証',  NULL, N'データベース', N'Windows にサインインした利用者のまま SQL Server へ接続する方式（integratedSecurity=true）。mssql-jdbc では mssql-jdbc_auth の DLL が要る。', N'integratedSecurity'),
    (N'トランザクション',  NULL, N'データベース', N'複数の更新を「全部成功」か「全部取り消し」のどちらかにまとめる仕組み。setAutoCommit(false) → commit / rollback。', N'commit'),
    (N'Swing',             N'スウィング', N'画面', N'Java 標準の画面部品（javax.swing）。JFrame（ウィンドウ）・JPanel（入れ物）・JButton（ボタン）などを組み合わせて画面を作る。', N'javax.swing'),
    (N'イベントディスパッチスレッド（EDT）', NULL, N'画面', N'Swing の画面を操作してよい唯一のスレッド。画面は SwingUtilities.invokeLater の中で作り、時間のかかる処理は SwingWorker で裏に回す。', N'invokeLater'),
    (N'レイアウトマネージャー', NULL, N'画面', N'画面部品の並べ方を決める部品（BorderLayout / FlowLayout / GridBagLayout など）。自作もできる（LayoutManager2 を実装する）。', N'Layout'),
    (N'リスナー（Listener）', NULL, N'画面', N'ボタンを押した・文字を入れたなどの出来事（イベント）を受け取る処理。addActionListener などで登録する。', N'Listener'),
    (N'SwingWorker',       NULL, N'画面', N'時間のかかる処理を裏のスレッドで動かし、終わったら画面へ結果を戻す Swing の道具。', N'SwingWorker'),
    (N'JUnit',             N'ジェーユニット', N'テスト', N'Java の単体テストの道具。@Test を付けたメソッドを mvn test で実行し、assertEquals などで結果を確かめる。', N'org.junit'),
    (N'アサーション（assert）', NULL, N'テスト', N'テストで「こうなっているはず」を確かめる命令（assertEquals / assertTrue / assertThrows）。違えばテストが失敗する。', N'assert'),
    (N'JAR',               N'ジャー', N'配布', N'コンパイルしたクラスとリソースを 1 つにまとめた ZIP 形式のファイル。java -jar や java -cp で実行する。', N'<packaging>'),
    (N'クラスパス',        NULL, N'配布', N'java がクラスを探す場所の一覧（-cp で指定）。依存ライブラリの JAR もここに並べる。', N'classpath'),
    (N'jpackage',          N'ジェイパッケージ', N'配布', N'JDK に付いている配布用の道具。Java の実行環境ごと EXE（app-image）やインストーラー（msi / exe）にまとめる。', N'jpackage'),
    (N'モジュール（jlink / --add-modules）', NULL, N'配布', N'JDK を機能ごとに分けた単位（java.base / java.desktop / java.sql …）。jpackage は必要なモジュールだけを同梱するので、足りないと実行時にクラスが見つからない。', N'--add-modules'),
    (N'文字コード（UTF-8）', NULL, N'開発環境', N'文字を数値に置き換える決まり。このプロジェクトのソースは UTF-8。pom.xml の project.build.sourceEncoding と VS Code の右下の表示をそろえる。', N'UTF-8'),
    (N'テキストブロック',  NULL, N'Java の書き方', N'"""（ダブルクォート 3 つ）で囲む、改行を含む文字列。SQL を見たままの形で書ける。', N'"""'),
    (N'record',            NULL, N'Java の書き方', N'値をまとめて持つだけのクラスを短く書く書き方（JDK 16 以降）。', N'record '),
    (N'var',               NULL, N'Java の書き方', N'右辺から型が分かるときに、変数の型名を省ける書き方（JDK 10 以降）。', N'var '),
    (N'switch 式',         NULL, N'Java の書き方', N'case X -> 値 の形で、switch を値を返す式として書く書き方（JDK 14 以降）。', N'->'),
    (N'Extension Pack for Java', NULL, N'開発環境', N'VS Code で Java を書くための拡張機能のまとめ（言語サポート・デバッガー・テスト・Maven・プロジェクト管理）。', NULL),
    (N'SSMS',              NULL, N'データベース', N'SQL Server Management Studio。SQL Server に接続して SQL を実行したり、テーブルの中身を見たりする画面の道具。', N'CREATE TABLE'),
    (N'sqlcmd',            NULL, N'データベース', N'SQL Server にコマンドで SQL を流す道具。-S（サーバー）-E（Windows 認証）-i（ファイル）-f 65001（UTF-8 として読む）。', N'CREATE TABLE')
) AS s (term, reading, category, description, detect_token)
ON t.term = s.term
WHEN NOT MATCHED THEN
    INSERT (term, reading, category, description, detect_token)
    VALUES (s.term, s.reading, s.category, s.description, s.detect_token);
GO

/* ------------------------- m_definition_source ------------------------- */
/* 取得の順番が大事（版一覧 → リリース一覧 → それを使って JLS・JEP・API の URL を決める） */
MERGE dbo.m_definition_source AS t
USING (VALUES
    (N'java-spec-index', N'Java SE 仕様書の版一覧（JLS / JVMS）',
     N'https://docs.oracle.com/javase/specs/', N'SPEC_INDEX', N'JAVA_SPEC', 10,
     N'最新の JLS の版を見つける。ここで見つけた版で {JLS} を置き換える。'),
    (N'openjdk-releases', N'OpenJDK のリリース一覧',
     N'https://openjdk.org/projects/jdk/', N'JDK_RELEASES', N'JDK', 20,
     N'JDK の版と GA 日。GA した最新の版で {API} を、GA した全版で {JDK} を置き換える。'),
    (N'jls-lexical', N'JLS 第 3 章 字句構造（キーワード・区切り子・演算子）',
     N'https://docs.oracle.com/javase/specs/jls/se{JLS}/html/jls-3.html', N'JLS_LEXICAL', N'JAVA', 30,
     N'§3.9 予約語・文脈キーワード / §3.11 区切り子 / §3.12 演算子。'),
    (N'openjdk-jeps', N'JDK 各版の JEP 一覧',
     N'https://openjdk.org/projects/jdk/{JDK}/', N'JEP_LIST', N'JEP', 40,
     N'JDK 10 から最新の GA まで、版ごとのページを取る。record・switch 式などが何版の JEP で正式になったかを手順書に添える。'),
    (N'javase-api-packages', N'Java SE API のモジュールとパッケージ（element-list）',
     N'https://docs.oracle.com/en/java/javase/{API}/docs/api/element-list', N'API_PACKAGES', N'JAVA_API', 50,
     N'パッケージがどのモジュールに属するか。jpackage の --add-modules の確認にも使う。'),
    (N'javase-api-types', N'Java SE API の全型（type-search-index.js）',
     N'https://docs.oracle.com/en/java/javase/{API}/docs/api/type-search-index.js', N'API_TYPES', N'JAVA_API', 60,
     N'import している型の説明ページ（Javadoc）の URL を手順書に載せる。'),
    (N'maven-central', N'Maven Central の最新版（maven-metadata.xml）',
     N'https://repo.maven.apache.org/maven2/{GROUP}/{ARTIFACT}/maven-metadata.xml', N'MAVEN_METADATA', N'MAVEN', 70,
     N'登録したソースの pom.xml の依存・プラグインと、設定 definition.maven_base の座標について、最新の安定版を調べる。')
) AS s (source_key, title, url, source_kind, tech, fetch_order, remarks)
ON t.source_key = s.source_key
WHEN NOT MATCHED THEN
    INSERT (source_key, title, url, source_kind, tech, fetch_order, remarks)
    VALUES (s.source_key, s.title, s.url, s.source_kind, s.tech, s.fetch_order, s.remarks);
GO

PRINT 'SourceTutorJavaDb master ready.';
GO
