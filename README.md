# ソースコード解説手順書ジェネレーター (Java版)

指定したフォルダーの **Java（Maven）のソース** を読み込んで SQL Server に登録し、
**そのプログラムを VS Code + Maven + JDK でゼロから作り直すための手順書** を自動生成する Swing アプリです。
C# 版（`source-tutorial-generator`：C# / WinForms / Visual Studio）を、アプリ自体も読み込む対象も Java に置き換えて作り直したものです。

- Java 25 / Swing / Maven（依存は mssql-jdbc と JUnit 5 だけ。HTML・Markdown の生成と pom.xml の読み込みは JDK 標準）
- SQL Server 2022 Express（`.\SQLEXPRESS` の `SourceTutorJavaDb`、Windows 統合認証）
- テスト **324 件**（`mvn test`、全件合格）
- 公式から最新の仕様を取り込んで手順書に添える（JLS・OpenJDK の JEP・Java SE API・Maven Central）

## 読める対象

| 読み込むもの | 手順書での扱い |
| --- | --- |
| `pom.xml`（Maven のプロジェクト。マルチモジュールも可） | プロジェクトの作り方（archetype）・依存 1 件ずつの確認（執筆時点の版と公式の最新版）・プラグイン |
| `src/main/java` / `src/test/java` の `.java` | 1 ファイル 1 手順（VS Code の［New Java File］→ コード全文 → 逐条解説 → 確認 → つまずきやすい点） |
| `db/*.sql`（SQL Server） | データベースの章（SSMS / `sqlcmd -f 65001`）。テーブル・列・主キー・参照先の解説 |
| `src/main/resources` の設定・画像 | 設定は全文、画像・アイコンは「コピーするファイル」 |
| `build.ps1` など jpackage を呼ぶスクリプト | EXE にする章（`--type`・`--add-modules`・`--java-options`・配置・ショートカット） |
| `.ps1` / `.py` などの補助スクリプト・`.md` | 補助スクリプトの章（ドキュメントは指定したときだけ） |
| `target/`・`.class`・`native/*.dll`（maven-dependency-plugin が置くもの）・`.vscode/` など | **自動生成（手で作らない）** として説明だけする |

Java 専用です（C# / JavaScript は C# 版を使ってください）。Gradle のプロジェクトは `.java` だけを「ソースのみ」として読みます。

## 何が出てくるか（章構成）

素材 `expense-accounting-java`（Java 25 + Swing の基幹システム）から作った手順書の章立てです。層はパッケージ構成
（`kikan.app` / `app.win` / `app.forms` / `app.controls` / `core.data` / `core.models` / `core.services` / `core.navigation`）から決めます。

| 章 | 内容 |
| --- | --- |
| 1. この手順書で作るもの | 規模・層ごとのファイル数・作業の流れ・公式の最新情報（最新の GA の JDK・JLS） |
| 2. 開発環境を準備する | JDK（`winget install Microsoft.OpenJDK.25`・JAVA_HOME）・Maven・VS Code + Extension Pack for Java・SQL Server（TCP/IP と SQL Browser）・UTF-8 |
| 3. Maven のプロジェクトを作る | ［Java: Create Java Project...］または `mvn archetype:generate`、ひな形の片付け、pom.xml、依存 1 件ずつ、plugins |
| 4. パッケージ（フォルダー）を作る | パッケージ一覧と `New-Item` の 1 行 |
| 5. データベースを作る | `.sql` 13 本（SSMS / sqlcmd） |
| 6〜17. 層ごとのソース | 設定・リソース → 共通の道具 → データの型 → DB 接続 → 業務ロジック → メニュー構成 → 画面の土台（app.win）→ 画面共通 → 画面（69 画面）→ 起動 → テスト → 補助スクリプト |
| 18. 自動生成されるもの | target・lib・jpackage の出力・`.vscode`・`native` の DLL |
| 19〜21. ビルド・実行・テスト | `mvn compile`・エラーの読み方・`mvn package`・F5 / `java -cp`（`-Djava.library.path`）・`mvn test` |
| 22. EXE にする（jpackage） | build.ps1 の全文と解説（`--add-modules` の明示・読み取り専用の EXE と mvn clean） |
| 23. 用語集 | 用語・使っている Java のキーワード（JLS の分類）・演算子・書き方と正式化した JDK（JEP）・Java SE の API（モジュール別）・Maven の版 |

各ファイルの解説には、公式を取り込んでいれば次が添えられます。

- 「record … **JDK 16 の JEP 395「Records」で正式化**（それまでは JDK 14・JDK 15 でプレビュー）https://openjdk.org/jeps/395」
- import している Java SE の型の **Javadoc の URL と所属モジュール**（`javax.swing.JDialog（java.desktop）`）
- 依存の **執筆時点の版 / Maven Central の最新の安定版**（プレリリースは除く。`13.6.0.jre11` のような印は合わせる）

出力は Markdown / HTML（1 枚完結・目次・キーワード絞り込み・進捗チェック・コードのコピー）/ テキスト（行番号つき）。いずれも BOM 付き UTF-8。

## はじめかた

```powershell
powershell -ExecutionPolicy Bypass -File build\setup-database.ps1   # SourceTutorJavaDb を作る（何度実行してもよい）
pwsh -File build.ps1                                                # JAR → jpackage で EXE → 配置 → デスクトップにショートカット
```

デスクトップの **「ソースコード解説手順書ジェネレーター (Java版)」** から起動します
（配置先 `%LOCALAPPDATA%\Programs\SourceTutorJava\SourceTutorJava.exe`。Java の実行環境は同梱）。
開発中は `pwsh -File build\run-app.ps1` でビルドしてそのまま起動できます。

- JDBC は TCP でしか繋がらないので、SQL Server 構成マネージャーで **TCP/IP を有効** にし、**SQL Server Browser** を開始しておきます。
- 統合認証の DLL（`mssql-jdbc_auth-13.6.0.x64.dll`）は pom.xml の maven-dependency-plugin が `native\` に置きます（手で置かない）。
- 接続先を変えるときは、配置先の `app\appsettings.properties` に `connection=Data Source=...;Initial Catalog=...;Integrated Security=True` を書きます。

起動オプション: `--bulk`（一括登録の画面だけ開く）/ `--shots <フォルダー>`（全画面を撮って終了。動作確認用）。

## 進め方（① → ④ → ⑥）

**登録しただけでは手順書のファイルはできません。** 各タブの一番下の「次にやること」の帯から次へ進めます。

| 段階 | タブ | 押すボタン |
| --- | --- | --- |
| ソースを取り込む | ① ソース登録 | ［読み込んで解析］→［データベースへ登録］（複数なら［一括登録…］） |
| 手順書を作る | ④ 手順書を作る | ［手順書を生成する］ |
| ファイルにする | ⑥ 書き出し | ［書き出す］ |

公式の最新の仕様は、画面の一番上の帯（「いまの定義: …　最終取得: …」）の［⑦ 最新の仕様を公式から取り込む］から
**STEP 1 取得して差分を見る → STEP 2 反映する** の 2 段階で取り込みます。取り込んだあとに ④ で作り直すと手順書に反映されます。
試した登録は ① の［すべて消して初期状態に戻す…］で消せます（マスタは残る。⑦ の定義を消すかは選べる。元に戻せません）。

詳しくは [docs/利用手順書.md](docs/利用手順書.md)、設計は [docs/設計書.md](docs/設計書.md)。

## 公式の取得元（⑦）と取り込んだ件数

2026-10-11 に ⑦ で実際に取得・反映した結果です（取得 1 回 約 9〜11 秒・合計 36 ページ 約 77 万文字）。

| 取得元 | URL | 取り込んだもの | 件数 |
| --- | --- | --- | --- |
| Java SE 仕様書の版一覧 | https://docs.oracle.com/javase/specs/ | JLS / JVMS の版（SE 6〜27）。**最新の JLS = Java SE 27** を見つけて JLS の URL に使う | 42 |
| OpenJDK のリリース一覧 | https://openjdk.org/projects/jdk/ | JDK 10〜28 の GA 日（**最新の GA = JDK 27（2026/09/15）**、28 は開発中） | 19 |
| JLS 第 3 章 字句構造 | https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html | §3.9 予約語 51・文脈キーワード 17、§3.11 区切り子 12、§3.12 演算子 38、リテラル 3 | 121 |
| JDK 各版の JEP 一覧 | https://openjdk.org/projects/jdk/{10〜27}/（18 ページ） | JEP 番号・題名・状態（正式／プレビュー…）。書き方（record・switch 式・var …）と結びつける | 227 |
| Java SE API のモジュールとパッケージ | https://docs.oracle.com/en/java/javase/27/docs/api/element-list | モジュール 57・パッケージ 227 | 284 |
| Java SE API の全型 | https://docs.oracle.com/en/java/javase/27/docs/api/type-search-index.js | 型の完全修飾名・モジュール・Javadoc の URL | 4,981 |
| Maven Central | https://repo.maven.apache.org/maven2/{group}/{artifact}/maven-metadata.xml | 登録したソースの依存・プラグインと既定の 6 座標の最新の安定版 | 13 |
| 合計 | | 語・API 5,386 件 / 機能・版 301 件 | 5,687 |

- 2 回目以降は差分だけが出ます（1 回目 5,687 件追加 → 素材を登録してから 2 回目 Maven 7 件追加 → 3 回目 差分 0 件で反映不要）。
- **取得できても解析結果が 0 件なら失敗として扱い、その取得元の定義は消しません。** 実際に JLS は SE 27 から目印が
  `<a name="jls-ReservedKeyword">` から `<div id="jls-ReservedKeyword">` に変わっていて、最初の取得で 0 件 → 失敗として止まりました（両方を読むよう直し済み）。
- 公式のキーワードのうち、解析器（`JavaParser.REVIEWED_KEYWORDS`）が知らない語は［解析器が知らない語］に出ます（Java SE 27 時点では 0 語）。

## 実物のサンプル（samples/）

| サンプル | 元にしたソース | 手順書 |
| --- | --- | --- |
| `サンプル_ExpenseAccountingJava.*` | 素材 `expense-accounting-java`（680 ファイル / 143,842 行、Java 643 ファイル） | **23 章 / 724 手順** |
| `サンプル_SourceTutorialGeneratorJava.*` | **このアプリ自身**（samples と screenshots を除く 163 ファイル / 28,051 行） | **21 章 / 179 手順**（HTML 2.7 MB） |

どちらも ⑦ で公式の定義を取り込んだ後に `build\make-samples.ps1` で作りました。素材のフォルダーには書き込んでいません。
秘密情報は載っていません。`Password=secret;` という文字列が 2 か所出ますが、どちらもテストコードの中のダミー値です
（素材の `BiTests.java` が接続文字列の組み立てを確かめる値と、このアプリの `MaterialTest.java` がそれを「ダミーとして除く」ための値）。
手順書は「貼れば元のソースと同じになる」ことを優先し、伏字にはしていません。

### 実測値（素材 13.5 万行、このパソコンで計測）

| 処理 | 時間 |
| --- | --- |
| 読み込み + 解析（680 ファイル、ファイル間の依存 5,232 件） | 3.4 秒 |
| 登録（構造 17,377 件・依存・本文を 1 トランザクション） | 1.8 秒 |
| 生成 + 保存（724 手順） | 3.0 秒 |
| 書き出し 3 形式 | 1.4 秒 |

| 形式 | 大きさ |
| --- | --- |
| HTML | 15.8 MB（ブラウザーでそのまま開ける。行番号は 1 行ずつのタグにせず番号の列を別にし、手順の箱は `content-visibility:auto` で見えている部分だけ描く） |
| Markdown | 13.9 MB |
| テキスト | 14.6 MB |

大きさのほとんどはコード全文（13.5 万行）です。HTML が重いときは、④ で［補助スクリプト］を外す・解説の細かさを「標準」にすると軽くなります。

## 画面

`build/screenshots/` にアプリが自分で撮った全画面があります（`--shots`）。

| ファイル | 画面 |
| --- | --- |
| `01_register.png` | ① ソース登録（素材を読み込んで解析した状態・登録済みの一覧） |
| `02_browse.png` | ② ソース閲覧（作る順の一覧・行番号つきの本文・構造の木） |
| `03_analysis_order.png` / `03_analysis_maven.png` | ③ 解析結果（作る順番 / Maven の依存） |
| `04_generate.png` | ④ 手順書を作る（生成の指定・章の一覧） |
| `05_reader.png` | ⑤ 手順書を読む（章と手順の木・1 手順の表示） |
| `06_export.png` | ⑥ 書き出し |
| `07_definitions*.png` | ⑦ 定義の更新（取得元・差分・解析器が知らない語・版ごとの機能・更新履歴） |
| `08_bulk.png` | 一括登録 |
| `09_reset.png` | すべて消して初期状態に戻す（確認画面） |

## テスト（324 件）

```powershell
mvn test
```

| 区分 | 件数 | 主な確認 |
| --- | ---: | --- |
| マスカー・パーサー（JavaCodeMasker / JavaParser / JavaFeatureDetector） | 85 | コメント・文字列・テキストブロック・文字リテラルのマスク、型・メンバー・enum・record・注釈・ラムダの初期化子、書き方の検出 |
| pom.xml・SQL・ビルドスクリプト・分類・走査・解析の通し | 61 | `${prop}` の解決、copy の出力先、jpackage の引数、層・役割（語の切れ目）、継承をたどる画面判定、作る順番と循環 |
| 公式のページの解析（実ページの控え 28 枚） | 57 | JLS SE 25 / 27（目印の違い）、JDK 10〜27 の JEP、element-list・type-search-index、Maven の最新の安定版 |
| 手順の組み立て・解説・書き出し | 56 | 章立て・1 ファイル 1 手順・オプション・JEP / API / Maven の補足・HTML のリンク・BOM |
| DB（SourceTutorJavaDb_Test を毎回作り直す） | 35 | 登録 → 読み戻し → 生成 → 保存 → 削除、⑦ の取得 → 差分 → 反映（失敗時に消さない・0 件は失敗）、一括登録、全消去 |
| 素材の実データ・自己解析・画面 | 22 | 素材 13.5 万行の層と章、公式の補足、秘密情報が無いこと、画面の組み立て |
| 接続文字列 | 8 | |

DB を使うテストは SQL Server に繋がらないと飛ばさずに失敗します（理由を表示）。公式のページは `src/test/resources/official` の控えで解析を確かめ、通信はしません。

## 構成

| パッケージ | 内容 |
| --- | --- |
| `sourcetutor.core.models` | データの型 |
| `sourcetutor.core.analysis` | 走査・マスク・Java の構造・pom.xml・SQL・ビルドスクリプト・分類・依存・作る順番 |
| `sourcetutor.core.definitions` | 公式のページの取得と解析（JLS・OpenJDK・Javadoc の索引・Maven Central）と、手順書から引く索引 |
| `sourcetutor.core.generation` | 手順書の組み立て（TutorialBuilder）・解説（CodeExplainer）・VS Code の操作文 |
| `sourcetutor.core.export` | Markdown / HTML / テキスト |
| `sourcetutor.core.data` / `repositories` / `services` | JDBC・DB の読み書き・画面から呼ぶ入口 |
| `sourcetutor.app` / `views` / `forms` / `controls` | Swing の画面（7 タブ・一括登録・全消去・行番号つきコード表示・進み具合） |

## 既知の制約

- Java の解析はコンパイラーではなく軽量パーサーです。型は名前の一致で推測します（同名の型が複数あると最初に見つかった方）。
- メソッドの中のローカルクラス・匿名クラスは構造として取り出しません（本文と解説には載ります）。
- 名前からの役割の推測（「値を取り出す処理」など）は決まった型に当てはめたものです。業務的な意味までは書けません。
- JEP 一覧は OpenJDK の JDK 10 以降のページだけを読みます（ラムダ式・ジェネリクスなど JDK 9 以前の書き方には JEP を添えません）。
- Java SE API の説明ページは公式の最新の GA（取得時は Java SE 27）を指します。ソースの release（25）とは版が違うことがあります。
- 画面のデザインを再現する手順（レイアウトの組み立て方の説明）は作りません。画面はコードの全文を貼る案内です。
- VS Code の拡張機能のメニュー名（New Java File など）は英語の表示に合わせています。拡張機能の更新で名前が変わることがあります。
