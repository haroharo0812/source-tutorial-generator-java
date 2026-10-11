package sourcetutor.core.generation;

import sourcetutor.core.analysis.FileClassifier;
import sourcetutor.core.definitions.DefinitionCatalog;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.KeywordCategory;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.MavenDependency;
import sourcetutor.core.models.PomInfo;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.models.StepKind;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.models.TutorialStep;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 解析結果から手順書を組み立てる。手順番号はここだけで振る。
 *
 * 章立て:
 * <ol>
 *   <li>この手順書で作るもの</li>
 *   <li>開発環境を準備する（JDK・Maven・VS Code・SQL Server）</li>
 *   <li>Maven のプロジェクトを作る（ひな形 → pom.xml → 依存を 1 つずつ確かめる）</li>
 *   <li>パッケージ（フォルダー）を作る</li>
 *   <li>データベースを作る（.sql があるとき）</li>
 *   <li>層ごとにソースを作る（1 ファイル 1 手順: 追加操作 → コード全文 → 逐条解説 → 確認 → つまずきやすい点）</li>
 *   <li>自動生成されるもの（手で作らない）</li>
 *   <li>ビルドする・実行する・テストする</li>
 *   <li>EXE にする（jpackage を使うスクリプトがあるとき）</li>
 *   <li>用語集（キーワード・書き方と JEP・Java SE の API・Maven の最新版）</li>
 * </ol>
 */
public final class TutorialBuilder {
    private final ItemTemplateResolver templates;
    private final List<GlossaryEntry> glossary;
    private final DefinitionCatalog catalog;

    private GenerationContext ctx;
    private CodeExplainer explainer;
    private int chapterNo;
    private String chapterTitle = "";
    private int stepNo;

    public TutorialBuilder(ItemTemplateResolver templates, List<GlossaryEntry> glossary, DefinitionCatalog catalog) {
        this.templates = templates == null ? new ItemTemplateResolver() : templates;
        this.glossary = glossary == null ? List.of() : glossary;
        this.catalog = catalog == null ? DefinitionCatalog.empty() : catalog;
    }

    public TutorialBuilder() {
        this(null, null, null);
    }

    public TutorialDocument build(AnalysisResult analysis, TutorialOptions options) {
        long started = System.currentTimeMillis();
        var opt = options == null ? TutorialOptions.defaults() : options;
        ctx = new GenerationContext(analysis, catalog, opt);
        explainer = new CodeExplainer(ctx);
        chapterNo = 0;
        stepNo = 0;

        var doc = new TutorialDocument();
        doc.title = opt.title == null || opt.title.isBlank() ? analysis.projectName + " をゼロから作る手順書（VS Code + Maven + JDK）" : opt.title.strip();
        doc.subtitle = VsCodeGuide.PRODUCT + "（" + VsCodeGuide.EXTENSION_PACK + "）+ Maven + JDK / " + analysis.detectedKind;
        doc.optionsJson = opt.toJson();
        doc.generatedAt = LocalDateTime.now();

        var flow = buildOverview(doc);
        if (opt.includeEnvironment) buildEnvironment(doc);
        buildProject(doc);
        buildFolders(doc);
        if (opt.includeDatabase) buildDatabase(doc);
        buildSourceChapters(doc);
        if (opt.includeGenerated) buildGenerated(doc);
        buildBuild(doc);
        buildRun(doc);
        if (opt.includeTests && hasTests()) buildTest(doc);
        if (opt.includePackaging && analysis.jpackageScript() != null) buildPackaging(doc);
        if (opt.includeGlossary) buildGlossary(doc);

        // 「作業の流れ」は全部の章が決まってから書く
        flow.body = flowBody(doc);
        doc.elapsedMillis = System.currentTimeMillis() - started;
        return doc;
    }

    // =====================================================================
    // 第 1 章 この手順書で作るもの
    // =====================================================================

    private TutorialStep buildOverview(TutorialDocument doc) {
        var a = ctx.analysis;
        startChapter("この手順書で作るもの");
        var s = addStep(doc, "完成するプログラム", StepKind.OVERVIEW);
        s.goal = a.projectName + " を、何も無い状態から同じものになるまで作ります。";
        var sb = new StringBuilder();
        sb.append("■ 作るもの\n");
        sb.append("・名前: ").append(a.projectName).append('\n');
        sb.append("・種類: ").append(a.detectedKind).append('\n');
        var pom = a.mainPom();
        if (pom != null) {
            if (!pom.name.isEmpty()) sb.append("・pom.xml の名前: ").append(pom.name).append('\n');
            if (pom.javaRelease != null) sb.append("・Java の版（maven.compiler.release）: ").append(pom.javaRelease).append('\n');
        }
        sb.append("・ファイル: ").append(a.files.size()).append(" 件（Java ").append(a.javaFileCount()).append(" 件）／")
                .append(String.format("%,d", a.totalLines())).append(" 行\n");
        sb.append("・パッケージ: ").append(a.packages.size()).append(" 個\n");
        if (!a.sqlScripts.isEmpty()) {
            int tables = a.sqlScripts.stream().mapToInt(x -> x.tables.size()).sum();
            sb.append("・データベースのスクリプト: ").append(a.sqlScripts.size()).append(" 本（テーブル ").append(tables).append(" 個）\n");
        }
        sb.append("\n■ 層ごとのファイル数（この順に作ります）\n");
        var counts = new LinkedHashMap<CodeLayer, Integer>();
        for (var layer : CodeLayer.values()) counts.put(layer, 0);
        for (var f : a.files) if (!f.generated) counts.merge(f.layer, 1, Integer::sum);
        for (var e : counts.entrySet()) {
            if (e.getValue() == 0) continue;
            sb.append("・").append(e.getKey().chapterTitle()).append("　").append(e.getValue()).append(" 件\n");
        }
        sb.append("\n■ 手順の読み方\n");
        sb.append("ファイルを作る手順は、どれも次の順に書いてあります。\n");
        sb.append("1. 操作（").append(TutorialStep.VSCODE_OPERATIONS).append("）… どこを右クリックして何を選ぶか\n");
        sb.append("2. コード … ファイルの中身の全文。そのまま貼り付ければ元のソースと同じになる\n");
        sb.append("3. 解説 … このファイルの役割、import、型とメンバー、行ごとの読み進め方、出てくる Java の書き方（公式の JEP つき）\n");
        sb.append("4. 確認 … 保存したあとに確かめること\n");
        sb.append("5. つまずきやすい点\n");
        sb.append("「自動生成（手で作らない）」と書いた手順は、Maven や VS Code が作るファイルの説明です。自分で作る必要はありません。");
        s.body = sb.toString();
        s.checkPoints.add("作るものの種類と、使う道具（JDK・Maven・VS Code" + (a.usesSqlServer ? "・SQL Server" : "") + "）が分かった。");

        var flow = addStep(doc, "作業の流れ（全体の地図）", StepKind.OVERVIEW);
        flow.goal = "どの章で何をするかを先に見ておきます。";

        var official = addStep(doc, "公式の最新情報について", StepKind.OVERVIEW);
        official.goal = "この手順書に添えた「公式」の補足がどこから来たかを確かめます。";
        if (catalog.isEmpty()) {
            official.body = "この手順書は、公式の定義（JLS のキーワード・JEP・Java SE API・Maven Central の最新版）を取り込む前に作りました。\n"
                    + "アプリの ⑦ 定義の更新 で公式から取り込んでから作り直すと、各手順に「この書き方は JDK xx の JEP nnn で正式化」"
                    + "「この型の説明ページ」「依存の最新版」が添えられます。";
        } else {
            var sb2 = new StringBuilder("次の公式の情報を取り込んで、手順書に添えています（取り込んだ時点の内容です）。\n");
            var jdk = catalog.latestGaJdk();
            if (jdk != null) sb2.append("・JDK の最新の GA: JDK ").append(jdk.version).append("（").append(jdk.description).append("）… ").append(jdk.docUrl).append('\n');
            var dev = catalog.developmentJdk();
            if (dev != null) sb2.append("・開発中の JDK: JDK ").append(dev.version).append(" … ").append(dev.docUrl).append('\n');
            var jls = catalog.latestJls();
            if (jls != null) sb2.append("・最新の Java 言語仕様: ").append(jls.featureName).append(" … ").append(jls.docUrl).append('\n');
            if (catalog.hasKeywords()) sb2.append("・キーワード・演算子: JLS 第 3 章（Java SE ").append(catalog.keywordSpecVersion()).append("）\n");
            if (catalog.hasJeps()) sb2.append("・JEP: OpenJDK の JDK 各版のページ\n");
            if (catalog.hasApi()) sb2.append("・Java SE の API: Java SE ").append(catalog.apiVersion()).append(" の API 文書（型 ").append(String.format("%,d", catalog.apiTypeCount())).append(" 個）\n");
            if (catalog.hasMaven()) sb2.append("・依存の最新版: Maven Central の maven-metadata.xml\n");
            official.body = sb2.toString().strip();
        }
        return flow;
    }

    private String flowBody(TutorialDocument doc) {
        var sb = new StringBuilder();
        for (var c : doc.chapters()) {
            int first = Integer.MAX_VALUE;
            int last = 0;
            for (var s : doc.steps) {
                if (s.chapterNo != c.chapterNo()) continue;
                first = Math.min(first, s.stepNo);
                last = Math.max(last, s.stepNo);
            }
            sb.append("第 ").append(c.chapterNo()).append(" 章　").append(c.title()).append("（手順 ").append(first)
                    .append(first == last ? "" : " 〜 " + last).append("）\n");
        }
        return sb.toString().strip();
    }

    // =====================================================================
    // 第 2 章 開発環境
    // =====================================================================

    private void buildEnvironment(TutorialDocument doc) {
        var a = ctx.analysis;
        int release = a.javaRelease() > 0 ? a.javaRelease() : 25;
        startChapter("開発環境を準備する");

        var jdk = addStep(doc, "JDK（Java の開発キット）を入れる", StepKind.ENVIRONMENT);
        jdk.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        jdk.goal = "Java のプログラムをコンパイル・実行するための JDK " + release + " 以上を入れます。";
        jdk.operations.add("スタートボタンを右クリック > [ターミナル] を開く。");
        jdk.operations.add("winget install Microsoft.OpenJDK." + release + " を実行する（Microsoft Build of OpenJDK）。");
        jdk.operations.add("[設定] > [システム] > [バージョン情報] > [システムの詳細設定] > [環境変数] で、システム環境変数 JAVA_HOME に JDK のフォルダー（例: C:\\Program Files\\Microsoft\\jdk-" + release + "…）を設定する。");
        jdk.operations.add("ターミナルを開き直し、java -version と javac -version を実行する。");
        jdk.codeBlock = "java -version\njavac -version\necho $env:JAVA_HOME";
        jdk.codeLanguage = "powershell";
        var body = new StringBuilder();
        body.append("pom.xml の maven.compiler.release が ").append(release).append(" なので、JDK は ").append(release).append(" 以上が必要です。");
        body.append("それより古い JDK でビルドすると「release version ").append(release).append(" not supported」で止まります。");
        var latest = catalog.latestGaJdk();
        if (latest != null) {
            body.append("\n\n公式（OpenJDK）の最新の GA は JDK ").append(latest.version).append("（").append(latest.description).append("）です。");
            body.append(latest.version.equals(String.valueOf(release)) ? "このソースと同じ版です。" : "このソースは JDK " + release + " 向けに書かれていますが、それ以降の JDK でもビルドできます。");
            var rel = catalog.jdk(release);
            if (rel != null) body.append("（JDK ").append(release).append(" は ").append(rel.description).append("）");
        }
        jdk.body = body.toString();
        jdk.checkPoints.add("java -version に \"" + release + "\" 以上の版が表示される。");
        jdk.checkPoints.add("echo $env:JAVA_HOME で JDK のフォルダーが表示される。");
        jdk.pitfalls.add("java は見つかるのに javac が見つからないときは、JRE（実行環境だけ）が入っている。JDK を入れ直す。");
        jdk.pitfalls.add("環境変数を変えたら、VS Code とターミナルを開き直さないと反映されない。");

        var maven = addStep(doc, "Maven を入れる", StepKind.ENVIRONMENT);
        maven.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        maven.goal = "pom.xml を読んでビルドする Maven を入れます。";
        maven.operations.add("https://maven.apache.org/download.cgi から「Binary zip archive」（apache-maven-3.9.x-bin.zip）をダウンロードする。");
        maven.operations.add("%LOCALAPPDATA%\\Programs\\Maven に展開する（管理者権限が要らない場所）。");
        maven.operations.add("ユーザー環境変数 MAVEN_HOME に展開したフォルダー（apache-maven-3.9.x）を設定し、Path に %MAVEN_HOME%\\bin を追加する。");
        maven.operations.add("ターミナルを開き直し、mvn -v を実行する。");
        maven.codeBlock = "mvn -v";
        maven.codeLanguage = "powershell";
        maven.body = "Maven は pom.xml に書かれた依存ライブラリを Maven Central（https://repo.maven.apache.org/maven2/）から取ってきて、"
                + "%USERPROFILE%\\.m2\\repository に貯めます。初めてのビルドはダウンロードの分だけ時間がかかります。";
        maven.checkPoints.add("mvn -v に Maven の版と、使っている Java の版（JAVA_HOME）が表示される。");
        maven.pitfalls.add("mvn -v の「Java version」が古い JDK を指しているときは、JAVA_HOME が古い JDK のままになっている。");

        var code = addStep(doc, "VS Code と " + VsCodeGuide.EXTENSION_PACK + " を入れる", StepKind.ENVIRONMENT);
        code.goal = "Java を書く・実行する・デバッグするための VS Code の拡張機能を入れます。";
        code.operations.add("https://code.visualstudio.com/ から VS Code をインストールする（日本語にするには拡張機能「Japanese Language Pack」を入れる）。");
        code.operations.add("拡張機能（Ctrl+Shift+X）で「" + VsCodeGuide.EXTENSION_PACK + "」を検索し、[インストール] を押す（ID: " + VsCodeGuide.EXTENSION_ID + "）。");
        code.operations.add("Ctrl+Shift+P > [Java: Configure Java Runtime] を開き、JDK " + release + " が選ばれていることを確かめる。");
        code.body = VsCodeGuide.EXTENSION_PACK + " には次が入っています。\n"
                + "・Language Support for Java（コードの補完・赤い波線でのエラー表示）\n"
                + "・Debugger for Java（F5 での実行とデバッグ）\n"
                + "・Test Runner for Java（JUnit のテストをビーカーのアイコンから実行）\n"
                + "・Maven for Java（エクスプローラーの [MAVEN] ビューと、依存の追加）\n"
                + "・Project Manager for Java（エクスプローラーの [JAVA PROJECTS] ビュー）";
        code.checkPoints.add("拡張機能の一覧に " + VsCodeGuide.EXTENSION_PACK + " が [インストール済み] と出ている。");

        if (a.usesSqlServer) {
            var sql = addStep(doc, "SQL Server Express と SSMS を入れる", StepKind.ENVIRONMENT);
            sql.operationsTitle = TutorialStep.SSMS_OPERATIONS;
            sql.goal = "アプリが使うデータベース（SQL Server 2022 Express）と、それを操作する SSMS を入れます。";
            sql.operations.add("SQL Server 2022 Express をインストールする（インスタンス名は SQLEXPRESS のまま）。");
            sql.operations.add("SQL Server Management Studio（SSMS）をインストールする。");
            sql.operations.add("[SQL Server 構成マネージャー] > [SQL Server ネットワークの構成] > [SQLEXPRESS のプロトコル] で [TCP/IP] を [有効] にする。");
            sql.operations.add("[SQL Server のサービス] で [SQL Server (SQLEXPRESS)] を再起動し、[SQL Server Browser] を [開始]（自動）にする。");
            sql.body = "JDBC（mssql-jdbc）は TCP/IP でしか SQL Server に接続できません。Express は初期状態で TCP/IP が無効なので、必ず有効にします。"
                    + "名前付きインスタンス（.\\SQLEXPRESS）のポート番号は SQL Server Browser が教えるので、こちらも開始しておきます。";
            if (a.mainPom() != null && a.mainPom().hasDependency("mssql-jdbc_auth")) {
                sql.body += "\n\nこのソースは Windows 統合認証（integratedSecurity=true）で接続します。"
                        + "そのために mssql-jdbc_auth の DLL（x64）を pom.xml の依存に入れ、実行時に -Djava.library.path で DLL の場所を教えます。";
            }
            sql.checkPoints.add("SSMS で サーバー名「.\\SQLEXPRESS」、認証「Windows 認証」で接続できる。");
            sql.pitfalls.add("「TCP/IP connection to the host localhost, port 1433 has failed」は TCP/IP が無効か、SQL Server Browser が止まっている。");
        }

        var enc = addStep(doc, "文字コードを UTF-8 にそろえる", StepKind.ENVIRONMENT);
        enc.goal = "日本語のコメントや文字列が化けないように、VS Code と Maven の文字コードを UTF-8 にそろえます。";
        enc.operations.add("VS Code の右下に「UTF-8」と出ていることを確かめる（違うときはクリック > [エンコード付きで保存] > [UTF-8]）。");
        enc.operations.add("pom.xml の properties に project.build.sourceEncoding = UTF-8 を書く（次の章の pom.xml に入っている）。");
        var utf8 = catalog.jepByTitle("UTF-8 by Default");
        enc.body = "Java のソースに日本語を書くときは、保存する文字コードと、コンパイラーが読む文字コードを同じにする必要があります。"
                + (utf8 != null ? "\nJDK " + utf8.version + " 以降は、ファイルの読み書きの既定の文字コードも UTF-8 です（公式: "
                + DefinitionCatalog.numberOf(utf8) + "「" + DefinitionCatalog.titleOf(utf8) + "」 " + utf8.docUrl + "）。" : "");
        enc.pitfalls.add("「エンコーディング MS932 のマップできない文字」は、コンパイラーが UTF-8 のソースを Shift_JIS として読んでいる。sourceEncoding を確かめる。");
    }

    // =====================================================================
    // 第 3 章 Maven のプロジェクト
    // =====================================================================

    private void buildProject(TutorialDocument doc) {
        var a = ctx.analysis;
        var pom = a.mainPom();
        startChapter("Maven のプロジェクトを作る");
        var groupId = pom == null || pom.groupId.isEmpty() ? "local.example" : pom.groupId;
        var artifactId = pom == null || pom.artifactId.isEmpty() ? a.projectName.replaceAll("[^A-Za-z0-9_.-]", "-").toLowerCase() : pom.artifactId;
        var archetypeVersion = mavenLatest("org.apache.maven.archetypes:maven-archetype-quickstart", "1.5");

        var create = addStep(doc, "プロジェクトのひな形を作る", StepKind.CREATE_PROJECT);
        create.goal = "Maven の標準のフォルダー構成（src/main/java・src/test/java・pom.xml）を作ります。";
        create.operations.add("VS Code で Ctrl+Shift+P を押し、[Java: Create Java Project...] を選ぶ。");
        create.operations.add("[Maven]（create from archetype）を選ぶ。");
        create.operations.add("archetype は [maven-archetype-quickstart] を選び、版は一覧の一番新しいものを選ぶ。");
        create.operations.add("group Id に「" + groupId + "」、artifact Id に「" + artifactId + "」と入力する。");
        create.operations.add("作る場所のフォルダーを選ぶ（その下に " + artifactId + " フォルダーができる）。");
        create.operations.add("途中でターミナルに「Define value for property 'version'」などと聞かれたら Enter を押し、最後に Y を入力する。");
        create.operations.add("できたフォルダーを [ファイル] > [フォルダーを開く] で開く。");
        create.body = "コマンドで作る場合は、ターミナルで次を実行します（-DarchetypeVersion は Maven Central の最新版"
                + (catalog.maven("org.apache.maven.archetypes:maven-archetype-quickstart") != null ? "（⑦ で取り込んだ値）" : "") + "）。";
        create.codeBlock = "mvn archetype:generate `\n  -DgroupId=" + groupId + " `\n  -DartifactId=" + artifactId
                + " `\n  -DarchetypeArtifactId=maven-archetype-quickstart `\n  -DarchetypeVersion=" + archetypeVersion
                + " `\n  -DinteractiveMode=false\ncd " + artifactId + "\ncode .";
        create.codeLanguage = "powershell";
        create.operationsTitle = TutorialStep.VSCODE_OPERATIONS;
        create.checkPoints.add("エクスプローラーに pom.xml・src/main/java・src/test/java が見える。");
        create.checkPoints.add("左下の [JAVA PROJECTS] に " + artifactId + " が出ている。");
        create.pitfalls.add("artifactId に日本語や空白を使わない（フォルダー名と JAR の名前になる）。");

        var cleanup = addStep(doc, "ひな形のファイルを片付ける", StepKind.CONFIGURE_PROJECT);
        cleanup.goal = "archetype が作ったサンプル（App.java / AppTest.java）を消して、空の状態にします。";
        var pkgPath = groupId.replace('.', '/');
        cleanup.operations.add("エクスプローラーで src/main/java/" + pkgPath + "/App.java を右クリック > [削除]。");
        cleanup.operations.add("同じように src/test/java/" + pkgPath + "/AppTest.java を削除する。");
        cleanup.body = "このソースの中に App.java という名前のファイルは"
                + (a.files.stream().anyMatch(f -> f.fileName.equals("App.java")) ? "あります。消さずに、後の手順で中身を置き換えてください。" : "ありません。サンプルは不要なので消します。");
        cleanup.checkPoints.add("src/main/java と src/test/java の下に .java ファイルが無い（フォルダーは残っていてよい）。");

        for (var p : a.poms) addPomSteps(doc, p);
    }

    private void addPomSteps(TutorialDocument doc, PomInfo pom) {
        var file = ctx.analysis.file(pom.path);
        var step = addStep(doc, pom.path + " を元のソースと同じにする", StepKind.CONFIGURE_PROJECT);
        step.targetPath = pom.path;
        if (file != null) step.sourceFileId = file.sourceFileId;
        step.goal = "依存ライブラリ・Java の版・ビルドのしかたを、元のソースと同じにします。";
        step.operations.add("エクスプローラーで " + pom.path + " を開く。");
        step.operations.add("中身をすべて選んで消し（Ctrl+A → Delete）、下の内容を貼り付けて Ctrl+S で保存する。");
        step.operations.add("右下に「Do you want to synchronize the Java classpath/configuration?」と出たら [Always]（または [Yes]）を押す。出ないときは Ctrl+Shift+P > [Java: Reload Projects]。");
        step.operations.add(VsCodeGuide.openTerminal());
        step.operations.add("mvn -q dependency:resolve を実行し、依存ライブラリをダウンロードする。");
        step.body = "pom.xml は Maven のプロジェクトの設計図です。依存（dependencies）を書くと、Maven が Maven Central から取ってきて"
                + "クラスパス（コンパイラーが型を探す場所）に入れます。ここで入れておかないと、import した外部の型が見つかりません。";
        if (file != null && file.content != null) {
            step.codeBlock = file.content;
            step.codeLanguage = "xml";
            step.explanation = explainer.explain(file);
        }
        step.checkPoints.add("mvn -q dependency:resolve がエラーなく終わる（初回はダウンロードに時間がかかる）。");
        step.checkPoints.add("[MAVEN] ビューの [Dependencies] に、依存が " + pom.dependencies.size() + " 件並んでいる。");
        if (pom.parseWarning != null) step.pitfalls.add("元の pom.xml は XML として読めなかった（" + pom.parseWarning + "）。貼り付けた後に赤い波線が無いかを確かめる。");
        step.pitfalls.add("pom.xml を保存しても VS Code が読み直さないときは、Ctrl+Shift+P > [Java: Clean Java Language Server Workspace] を実行する。");
        if (pom.sourceEncoding == null) step.pitfalls.add("project.build.sourceEncoding が無いので、日本語のソースが化けることがある。UTF-8 を指定する。");

        // 依存を 1 つずつ確かめる
        for (var d : pom.dependencies) addDependencyStep(doc, pom, d);
        if (!pom.plugins.isEmpty()) addPluginStep(doc, pom);
    }

    private void addDependencyStep(TutorialDocument doc, PomInfo pom, MavenDependency d) {
        var s = addStep(doc, "依存を確かめる: " + d.coordinates(), StepKind.ADD_DEPENDENCY);
        s.targetPath = pom.path;
        s.goal = d.purpose.isEmpty() ? d.artifactId + " を使えるようにします。" : d.purpose + "を使えるようにします。";
        s.operations.add("前の手順の pom.xml に入っているので、書き足す必要はない。下の部分が dependencies の中にあることを確かめる。");
        s.operations.add("（新しく足すときは）[MAVEN] ビューでプロジェクトを右クリック > [Add a dependency...] > 「" + d.artifactId + "」で検索 > 選ぶ。");
        var xml = new StringBuilder("<dependency>\n  <groupId>").append(d.groupId).append("</groupId>\n  <artifactId>").append(d.artifactId)
                .append("</artifactId>\n");
        if (!d.rawVersion.isEmpty()) xml.append("  <version>").append(d.rawVersion).append("</version>\n");
        if (!d.type.equals("jar")) xml.append("  <type>").append(d.type).append("</type>\n");
        if (!d.scope.equals("compile")) xml.append("  <scope>").append(d.scope).append("</scope>\n");
        xml.append("</dependency>");
        s.codeBlock = xml.toString();
        s.codeLanguage = "xml";
        var body = new StringBuilder();
        body.append("■ 何のための依存か\n").append(d.purpose.isEmpty() ? "（用途は pom.xml のコメントや、この依存を import しているファイルで確かめてください）" : d.purpose).append("\n\n");
        body.append("■ 版\n");
        body.append("・執筆時点（このソース）: ").append(d.version.isEmpty() ? "（指定なし）" : d.version);
        if (!d.rawVersion.equals(d.version) && !d.rawVersion.isEmpty()) body.append("（pom.xml には ").append(d.rawVersion).append(" と書かれ、properties の値で決まる）");
        body.append('\n');
        var latest = catalog.maven(d.coordinates());
        if (latest != null) {
            body.append("・公式の最新（Maven Central）: ").append(latest.description).append('\n');
            if (latest.keywords != null && !latest.keywords.isEmpty() && !latest.keywords.equals(d.version)) {
                body.append("　執筆時点の版と違います。手順どおりに作るなら執筆時点の版のまま、新しい版にするなら動作を確かめてから上げてください。\n");
            }
            body.append("・説明ページ: ").append(latest.docUrl).append('\n');
        } else {
            body.append("・公式の最新: ⑦ 定義の更新 で Maven Central から取り込むと、ここに最新の安定版が載ります。\n");
        }
        body.append("\n■ scope\n").append(describeScope(d.scope));
        if (d.type.equals("dll")) body.append("\n\n■ type が dll\nJAR ではなく DLL（Windows のネイティブのライブラリ）を取ってくる指定です。コンパイルには使わないので scope は provided にし、maven-dependency-plugin でフォルダーへコピーして使います。");
        s.body = body.toString();
        s.checkPoints.add("[MAVEN] ビュー > [Dependencies] に " + d.artifactId + " がある。");
        var users = importersOf(d);
        if (!users.isEmpty()) s.checkPoints.add("この依存を import しているファイル: " + String.join("、", users.subList(0, Math.min(5, users.size()))) + (users.size() > 5 ? " ほか" : ""));
    }

    private List<String> importersOf(MavenDependency d) {
        var list = new ArrayList<String>();
        for (var f : ctx.analysis.files) {
            if (f.java == null) continue;
            for (var imp : f.java.imports) {
                var lib = ctx.libraryOf(imp.name());
                if (lib != null && lib.equals(d.artifactId)) {
                    list.add(f.fileName);
                    break;
                }
            }
        }
        return list;
    }

    static String describeScope(String scope) {
        return switch (scope) {
            case "test" -> "test … テストのコンパイルと実行のときだけ使う（アプリの JAR や lib には入らない）。";
            case "provided" -> "provided … コンパイルには使うが、実行時は別に用意される（JAR に入れない）。";
            case "runtime" -> "runtime … 実行するときだけ使う（コンパイルには使わない）。";
            case "system" -> "system … 自分のパソコンの決まった場所のファイルを使う（勧められない）。";
            default -> "compile（既定）… コンパイルにも実行にも使う。";
        };
    }

    private void addPluginStep(TutorialDocument doc, PomInfo pom) {
        var s = addStep(doc, "ビルドのしかた（plugins）を確かめる", StepKind.CONFIGURE_PROJECT);
        s.targetPath = pom.path;
        s.goal = "mvn がコンパイル・テスト・JAR 作り・コピーをどう行うかを確かめます。";
        s.operations.add("pom.xml の build > plugins を見て、下の表と同じプラグインが並んでいることを確かめる。");
        var sb = new StringBuilder();
        for (var p : pom.plugins) {
            sb.append("■ ").append(p.artifactId).append(p.version.isEmpty() ? "" : " " + p.version).append('\n');
            var purpose = sourcetutor.core.analysis.PomParser.pluginPurposeOf(p.artifactId);
            if (!purpose.isEmpty()) sb.append(purpose).append('\n');
            for (var e : p.executions.entrySet()) sb.append("・execution ").append(e.getKey()).append(e.getValue().isEmpty() ? "" : "（phase: " + e.getValue() + "）").append('\n');
            for (var e : p.notableConfig.entrySet()) sb.append("・").append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
            var latest = catalog.maven(p.coordinates());
            if (latest != null) sb.append("・公式の最新（Maven Central）: ").append(latest.description).append('\n');
            sb.append('\n');
        }
        s.body = sb.toString().strip();
        var dep = pom.plugin("maven-dependency-plugin");
        if (dep != null && dep.notableConfig.containsKey("outputDirectory") && dep.notableConfig.get("outputDirectory").contains("basedir")) {
            s.pitfalls.add("maven-dependency-plugin が " + dep.notableConfig.get("outputDirectory") + " へファイルを置く。そのフォルダーのファイルは手で作らない（mvn が置く）。");
        }
        var jar = pom.plugin("maven-jar-plugin");
        if (jar != null && jar.notableConfig.containsKey("mainClass")) {
            s.checkPoints.add("maven-jar-plugin の mainClass（" + jar.notableConfig.get("mainClass") + "）が、main を持つクラスの完全修飾名と一致している。");
        }
    }

    private String mavenLatest(String coordinates, String fallback) {
        var f = catalog.maven(coordinates);
        return f == null || f.keywords == null || f.keywords.isEmpty() ? fallback : f.keywords;
    }

    // =====================================================================
    // 第 4 章 パッケージ（フォルダー）
    // =====================================================================

    private void buildFolders(TutorialDocument doc) {
        var a = ctx.analysis;
        startChapter("パッケージ（フォルダー）を作る");
        var mainFolders = new TreeMap<String, Integer>();
        var testFolders = new TreeMap<String, Integer>();
        var otherFolders = new TreeSet<String>();
        for (var f : a.files) {
            if (f.generated || f.folder().isEmpty()) continue;
            if (f.language == LanguageKind.JAVA) {
                (f.isTestSource() ? testFolders : mainFolders).merge(f.folder(), 1, Integer::sum);
            } else if (!f.fileName.equalsIgnoreCase("pom.xml")) {
                otherFolders.add(f.folder());
            }
        }
        addFolderStep(doc, "src/main/java のパッケージを作る", mainFolders, "アプリ本体のクラスを入れるパッケージ");
        if (!testFolders.isEmpty() && ctx.options.includeTests) addFolderStep(doc, "src/test/java のパッケージを作る", testFolders, "テストのクラスを入れるパッケージ（本体と同じ並びにする）");
        if (!otherFolders.isEmpty()) {
            var s = addStep(doc, "Java 以外のファイルを置くフォルダーを作る", StepKind.CREATE_FOLDER);
            s.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
            s.goal = "設定・SQL・スクリプト・画像などを置くフォルダーを作ります。";
            s.operations.add("エクスプローラーでプロジェクトの一番上を右クリック > [新しいフォルダー...] で、下のフォルダーを作る。");
            s.operations.add("まとめて作るなら、ターミナルで下のコマンドを実行する。");
            var list = new ArrayList<>(otherFolders);
            s.body = "・" + String.join("\n・", list);
            s.codeBlock = VsCodeGuide.mkdirCommand(list);
            s.codeLanguage = "powershell";
        }
    }

    private void addFolderStep(TutorialDocument doc, String title, Map<String, Integer> folders, String goal) {
        if (folders.isEmpty()) return;
        var s = addStep(doc, title + "（" + folders.size() + " 個）", StepKind.CREATE_FOLDER);
        s.goal = goal + "を作ります。Java ではパッケージ名の . がフォルダーの区切りになります。";
        s.operations.add("[JAVA PROJECTS] ビューでプロジェクトの [src/main/java]（テストは [src/test/java]）の右の [+]（New Package）を押し、パッケージ名（例: "
                + toPackage(folders.keySet().iterator().next()) + "）を入れる。");
        s.operations.add("または、エクスプローラーで src/main/java を右クリック > [新しいフォルダー...] で、パッケージ名の . を / に変えて入れる。");
        s.operations.add("まとめて作るなら、ターミナルで下のコマンドを実行する。");
        var sb = new StringBuilder();
        for (var e : folders.entrySet()) {
            sb.append("・").append(toPackage(e.getKey())).append("（").append(e.getKey()).append("、ファイル ").append(e.getValue()).append(" 件）\n");
        }
        s.body = sb.toString().strip();
        s.codeBlock = VsCodeGuide.mkdirCommand(new ArrayList<>(folders.keySet()));
        s.codeLanguage = "powershell";
        s.checkPoints.add("[JAVA PROJECTS] ビューに、パッケージが " + folders.size() + " 個並んでいる（空のパッケージは表示されないことがある）。");
        s.pitfalls.add("パッケージ名は小文字にする（Windows はフォルダー名の大文字・小文字を区別しないが、JAR の中では区別される）。");
    }

    /** src/main/java/kikan/core → kikan.core */
    static String toPackage(String folder) {
        var f = folder;
        for (var root : List.of("src/main/java/", "src/test/java/")) {
            int i = f.indexOf(root);
            if (i >= 0) return f.substring(i + root.length()).replace('/', '.');
        }
        return f.replace('/', '.');
    }

    // =====================================================================
    // 第 5 章 データベース
    // =====================================================================

    private void buildDatabase(TutorialDocument doc) {
        var sqlFiles = ctx.analysis.files.stream().filter(f -> f.role == FileRole.SQL_SCRIPT && !f.generated)
                .sorted(Comparator.comparing(f -> f.relativePath)).toList();
        if (sqlFiles.isEmpty()) return;
        startChapter("データベースを作る");
        var intro = addStep(doc, "この章で作る SQL（" + sqlFiles.size() + " 本）", StepKind.OVERVIEW);
        intro.goal = CodeLayer.DATABASE.goal();
        var sb = new StringBuilder("ファイル名の番号の順に作って、その順に実行します。\n");
        for (var f : sqlFiles) sb.append("・").append(f.relativePath).append("　").append(f.summary).append('\n');
        intro.body = sb.toString().strip();
        for (var f : sqlFiles) {
            var s = addFileStep(doc, f);
            s.kind = StepKind.DATABASE;
            s.operations.add("SSMS で実行する: [ファイル] > [開く] > [ファイル] で " + f.fileName + " を開き、[実行]（F5）。");
            s.operations.add("コマンドで実行する: sqlcmd -S .\\SQLEXPRESS -E -f 65001 -i " + f.relativePath.replace('/', '\\'));
            s.checkPoints.add("SSMS の [オブジェクト エクスプローラー] で [データベース] を右クリック > [最新の情報に更新] し、テーブルができている。");
            s.pitfalls.add("sqlcmd に -f 65001 を付けないと、UTF-8 の日本語コメントが Shift_JIS として読まれて構文エラーになる。");
        }
    }

    // =====================================================================
    // ソースの章（層ごと）
    // =====================================================================

    private boolean isSourceStepTarget(SourceFileRecord f) {
        if (f.generated) return false;
        switch (f.layer) {
            case PROJECT_FILE:
                return f.role == FileRole.MODULE_INFO || f.role == FileRole.PACKAGE_INFO;
            case DATABASE:
                return !ctx.options.includeDatabase;
            case TEST:
                return ctx.options.includeTests;
            case DOCUMENT:
                return ctx.options.includeDocuments;
            case SCRIPT:
                return ctx.options.includeScripts;
            case BUILD_SCRIPT:
                return !(ctx.options.includePackaging && ctx.analysis.jpackageScript() != null);
            default:
                return true;
        }
    }

    private void buildSourceChapters(TutorialDocument doc) {
        var byLayer = new LinkedHashMap<CodeLayer, List<SourceFileRecord>>();
        for (var layer : CodeLayer.values()) byLayer.put(layer, new ArrayList<>());
        for (var f : ctx.analysis.files) if (isSourceStepTarget(f)) byLayer.get(f.layer).add(f);
        for (var e : byLayer.entrySet()) {
            var files = e.getValue();
            if (files.isEmpty()) continue;
            files.sort(Comparator.comparingInt(f -> f.teachOrder));
            var layer = e.getKey();
            startChapter(layer.chapterTitle());
            var intro = addStep(doc, "この章で作るファイル（" + files.size() + " 件）", StepKind.OVERVIEW);
            intro.goal = layer.goal();
            var sb = new StringBuilder();
            if (layer == CodeLayer.TEST) {
                sb.append("テストは src/test/java に置きます。VS Code の左の [テスト]（ビーカーのアイコン）から 1 つずつ実行できます。\n\n");
            }
            for (var f : files) sb.append("・").append(f.relativePath).append("\n　　").append(f.summary).append('\n');
            intro.body = sb.toString().strip();
            for (var f : files) addFileStep(doc, f);
        }
    }

    /** ファイル 1 件の手順（追加操作 → コード全文 → 逐条解説 → 確認 → つまずきやすい点）。 */
    private TutorialStep addFileStep(TutorialDocument doc, SourceFileRecord file) {
        var template = templates.resolve(file);
        boolean copy = file.role == FileRole.BINARY_ASSET;
        var s = addStep(doc, file.relativePath + (copy ? " をコピーする" : " を作る"), copy ? StepKind.COPY_FILE : StepKind.ADD_FILE);
        s.targetPath = file.relativePath;
        s.sourceFileId = file.sourceFileId > 0 ? file.sourceFileId : null;
        s.goal = file.summary == null || file.summary.isEmpty() ? file.role.description() : file.summary;
        s.operations.addAll(VsCodeGuide.addFile(file, template));
        if (template.remarks() != null && !template.remarks().isBlank()) s.operations.add("※ " + template.remarks());

        var body = new StringBuilder();
        body.append("・置き場所: ").append(file.folder().isEmpty() ? "（プロジェクトの一番上）" : file.folder()).append('\n');
        body.append("・役割: ").append(file.role.description()).append("（").append(file.layer.chapterTitle()).append("）\n");
        if (!copy) body.append("・行数: ").append(String.format("%,d", file.lineCount)).append(" 行\n");
        else body.append("・大きさ: ").append(String.format("%,d", file.byteSize)).append(" バイト\n");
        if (file.java != null && !file.java.packageName.isEmpty()) body.append("・パッケージ: ").append(file.java.packageName).append('\n');
        s.body = body.toString().strip();

        if (copy) {
            s.body += "\n\nこのファイルは文字ではない（画像・アイコン・DLL など）ので、元のソースからコピーします。";
            s.checkPoints.add("コピーしたファイルの大きさが " + String.format("%,d", file.byteSize) + " バイトになっている。");
            return s;
        }
        if (!file.hasContent()) {
            s.body += "\n\n■ 本文について\nこのファイルは読み込み時のサイズ上限を超えていたため、本文を保存していません（"
                    + String.format("%,d", file.byteSize / 1024) + " KB）。元のファイルをそのままコピーしてください。";
            s.checkPoints.add("元のファイルと同じ大きさになっている。");
            return s;
        }
        s.codeBlock = file.content;
        s.codeLanguage = file.language.fence();
        s.explanation = explainer.explain(file);

        s.checkPoints.add("Ctrl+S で保存し、[問題] パネル（Ctrl+Shift+M）にこのファイルの赤い × が出ていない。");
        if (file.java != null) {
            var types = file.java.types.stream().filter(t -> t.kind.isType()).map(t -> t.name).toList();
            if (!types.isEmpty()) s.checkPoints.add("宣言している型: " + String.join("、", types) + "。public な型の名前とファイル名（" + file.fileName + "）が一致している。");
            var unmet = ctx.unmetDependencies(file);
            if (!unmet.isEmpty()) {
                s.checkPoints.add("この時点では次の型がまだ無いので、その部分に赤い波線（cannot find symbol）が出る。後の手順で作るので、そのまま進んでよい: "
                        + String.join("、", unmet.subList(0, Math.min(8, unmet.size()))) + (unmet.size() > 8 ? " ほか" : ""));
            } else if (file.role == FileRole.TEST) {
                s.checkPoints.add("ターミナルで mvn -q test -Dtest=" + file.baseName() + " を実行すると、このテストだけが動く（DB を使うテストは DB を作ってから）。");
            } else {
                s.checkPoints.add("ここまでのファイルだけで mvn -q compile が通る（打ち間違いがあればここで分かる）。");
            }
        }
        s.pitfalls.addAll(pitfalls(file));
        return s;
    }

    private List<String> pitfalls(SourceFileRecord file) {
        var list = new ArrayList<String>();
        if (file.java != null) {
            var syntax = file.java;
            var expected = FileClassifier.mainType(file);
            if (!syntax.packageName.isEmpty()) {
                var folderPkg = toPackage(file.folder());
                if (!folderPkg.equals(syntax.packageName) && file.folder().contains("src/")) {
                    list.add("package 文（" + syntax.packageName + "）とフォルダー（" + file.folder() + "）が一致していない。元のソースのとおりだが、ビルドで警告・エラーになることがある。");
                } else {
                    list.add("[New Java File] で作ると package 文は自動で入る。貼り付けたコードの package 文と同じになっているかを確かめる。");
                }
            }
            if (expected != null && !expected.name.equals(file.baseName()) && expected.hasModifier("public")) {
                list.add("public な型 " + expected.name + " がファイル名 " + file.fileName + " と違う。Java では public な型はファイル名と同じ名前にしないとコンパイルエラーになる。");
            }
            int release = ctx.analysis.javaRelease();
            for (var feature : syntax.features.keySet()) {
                int since = sinceOf(feature);
                if (release > 0 && since > release) {
                    list.add(feature.term() + " は JDK " + since + " からの書き方。pom.xml の maven.compiler.release（" + release + "）を " + since + " 以上にしないとコンパイルできない。");
                }
            }
            if (syntax.features.containsKey(JavaFeature.TEXT_BLOCK)) {
                list.add("テキストブロック（\"\"\"）は、開始の \"\"\" の直後で必ず改行する。行末の空白は自動で消える。");
            }
            if (file.role == FileRole.SWING_WINDOW || file.role == FileRole.SWING_COMPONENT) {
                list.add("Swing の画面は、画面のスレッド（イベントディスパッチスレッド）で作る・書き換える。別のスレッドから触ると表示が崩れることがある。");
            }
            if (syntax.features.containsKey(JavaFeature.SWITCH_PATTERN) || syntax.features.containsKey(JavaFeature.RECORD_PATTERN)) {
                list.add("パターンの switch は、すべての場合を書かないとコンパイルエラーになる（default を書くか、sealed で場合を限る）。");
            }
        }
        if (file.lineCount > ctx.options.longFileLines) {
            list.add(String.format("%,d", file.lineCount) + " 行と長いので、貼り付けは一度に行う。打ち込むなら、クラスの枠 → フィールド → メソッドの順に埋めると迷いにくい。");
        }
        if (file.content != null && file.content.chars().anyMatch(c -> c > 0x7F)) {
            list.add("日本語が含まれる。VS Code の右下が「UTF-8」になっていることを確かめる。");
        }
        if (file.role == FileRole.CONFIG && file.relativePath.contains("src/main/resources/")) {
            list.add("src/main/resources に置いたファイルは、mvn compile で target/classes にコピーされ、JAR に入る。置き場所を間違えると getResource で見つからない。");
        }
        return list;
    }

    /** その書き方が使える JDK の版（公式を取り込んでいれば公式の値、無ければ控えの値）。 */
    private int sinceOf(JavaFeature feature) {
        var jep = catalog.finalizedJep(feature);
        if (jep != null) {
            try {
                return Integer.parseInt(jep.version);
            } catch (NumberFormatException ignored) {
                // 控えの値を使う
            }
        }
        return feature.builtinSince();
    }

    // =====================================================================
    // 自動生成されるもの
    // =====================================================================

    private void buildGenerated(TutorialDocument doc) {
        var a = ctx.analysis;
        startChapter("自動生成されるもの（手で作らない）");
        var s = addStep(doc, "Maven・VS Code・jpackage が作るファイル", StepKind.GENERATED);
        s.generated = true;
        s.goal = "ビルドや道具が作るファイルを知っておき、手で作ったり Git に入れたりしないようにします。";
        var pom = a.mainPom();
        var finalName = pom == null ? "（artifactId）-（version）" : pom.finalName != null ? pom.finalName : pom.artifactId + "-" + pom.version;
        var sb = new StringBuilder();
        sb.append("【これらは自動で作られます。手順として作る必要はありません】\n\n");
        sb.append("■ target/（mvn が作る。mvn clean で消える）\n");
        sb.append("・target/classes … コンパイルした .class と、src/main/resources のコピー\n");
        sb.append("・target/test-classes … テストの .class\n");
        sb.append("・target/").append(finalName).append(".jar … mvn package で作る JAR\n");
        if (pom != null && pom.plugin("maven-dependency-plugin") != null) sb.append("・target/lib … maven-dependency-plugin がコピーした依存ライブラリの JAR\n");
        sb.append("・target/surefire-reports … mvn test の結果\n");
        // pom.xml の maven-dependency-plugin がプロジェクトの中へコピーするもの（解析の時点で自動生成と判定済み）
        for (var f : a.files) {
            if (f.generated && f.generatedReason != null && f.generatedReason.contains("maven-dependency-plugin")) {
                sb.append("\n■ ").append(f.relativePath).append("\n").append(f.generatedReason).append('\n');
            }
        }
        var jp = a.jpackageScript();
        if (jp != null) {
            sb.append("\n■ jpackage が作るもの\n・target/dist/").append(jp.appName == null ? "（アプリ名）" : jp.appName)
                    .append(" … EXE と Java の実行環境が入ったフォルダー（読み取り専用になるので、mvn clean の前に消す）\n");
        }
        sb.append("\n■ VS Code が作るもの\n");
        sb.append("・.vscode/launch.json … F5 で実行したときに作られる起動の設定\n");
        sb.append("・.vscode/settings.json … ワークスペースの設定\n");
        sb.append("・.classpath / .project / .settings … Java の拡張機能が pom.xml を読んで作る（設定によってはプロジェクトの外に作られる）\n");
        sb.append("\n■ Maven が作るもの（プロジェクトの外）\n");
        sb.append("・%USERPROFILE%\\.m2\\repository … ダウンロードした依存ライブラリの置き場所");
        s.body = sb.toString();
        s.checkPoints.add(".gitignore に target/ が入っている（このソースの .gitignore を作る手順を参照）。");
        s.pitfalls.add("target/classes の .class を直接書き換えても、次のビルドで上書きされる。必ず src のソースを直す。");

        var found = a.files.stream().filter(f -> f.generated).toList();
        if (!found.isEmpty()) {
            var list = addStep(doc, "元のソースにあった自動生成ファイル（" + found.size() + " 件）", StepKind.GENERATED);
            list.generated = true;
            list.goal = "読み込んだソースの中にあった、自動で作られるファイルの一覧です。手で作らずに、ビルドや道具に作らせます。";
            var b = new StringBuilder();
            for (var f : found) b.append("・").append(f.relativePath).append("\n　　").append(f.generatedReason).append('\n');
            list.body = b.toString().strip();
        }
    }

    // =====================================================================
    // ビルド・実行・テスト
    // =====================================================================

    private void buildBuild(TutorialDocument doc) {
        var a = ctx.analysis;
        var pom = a.mainPom();
        startChapter("ビルドする");
        var compile = addStep(doc, "コンパイルする（mvn compile）", StepKind.BUILD);
        compile.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        compile.goal = "すべてのソースがエラーなくコンパイルできることを確かめます。";
        compile.operations.add(VsCodeGuide.openTerminal());
        compile.operations.add("mvn -q compile を実行する（-q はエラーだけを出す指定）。");
        compile.operations.add("VS Code の [MAVEN] ビューでプロジェクトを右クリック > [Run Maven Commands...] > [compile] でも同じ。");
        compile.codeBlock = "mvn -q compile";
        compile.codeLanguage = "powershell";
        compile.checkPoints.add("何も表示されずにプロンプトに戻る（エラーが無い）。");
        compile.checkPoints.add("target/classes の下に、パッケージと同じ並びで .class ができている。");

        var errors = addStep(doc, "エラーの読み方", StepKind.TROUBLESHOOT);
        errors.goal = "コンパイルエラーが出たときに、どのファイルの何行目かを読み取って直せるようにします。";
        errors.body = "mvn のエラーは次の形で出ます。\n"
                + "[ERROR] /C:/…/src/main/java/kikan/core/Foo.java:[12,5] cannot find symbol\n"
                + "　→ Foo.java の 12 行目・5 文字目。VS Code では [問題] パネル（Ctrl+Shift+M）の行をクリックするとその場所が開く。\n\n"
                + "よく出るものと直し方:\n"
                + "・cannot find symbol（シンボルを見つけられません）… 型や変数の名前の打ち間違い、import の書き忘れ、まだ作っていない型。\n"
                + "・class X is public, should be declared in a file named X.java … public なクラスの名前とファイル名が違う。\n"
                + "・package x.y does not exist … pom.xml の依存が足りない、またはパッケージ名の打ち間違い。\n"
                + "・incompatible types … 型が合わない（int に文字列を入れた など）。\n"
                + "・';' expected … 行末の ; の書き忘れ。直前の行を見る。\n"
                + "・release version " + (a.javaRelease() > 0 ? a.javaRelease() : 25) + " not supported … JDK が古い。JAVA_HOME を確かめる。\n"
                + "・unmappable character for encoding … 文字コードの違い。pom.xml の project.build.sourceEncoding を UTF-8 にする。";
        errors.pitfalls.add("エラーが大量に出たときは、一番上のエラーから直す。1 つの打ち間違いが後ろのエラーを大量に生むことが多い。");

        var pkg = addStep(doc, "JAR を作る（mvn package）", StepKind.BUILD);
        pkg.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        pkg.goal = "配る形（JAR）にまとめます。";
        pkg.operations.add("mvn -q package -DskipTests を実行する（テストを飛ばして JAR だけ作る）。");
        pkg.codeBlock = "mvn -q package -DskipTests";
        pkg.codeLanguage = "powershell";
        var finalName = pom == null ? null : pom.finalName != null ? pom.finalName : pom.artifactId + "-" + pom.version;
        if (finalName != null) pkg.checkPoints.add("target/" + finalName + ".jar ができている。");
        if (pom != null && pom.plugin("maven-dependency-plugin") != null) pkg.checkPoints.add("target/lib に依存ライブラリの JAR がコピーされている。");
    }

    private void buildRun(TutorialDocument doc) {
        var a = ctx.analysis;
        var pom = a.mainPom();
        startChapter("実行する");
        var entries = a.files.stream().filter(f -> f.role == FileRole.ENTRY_POINT && !f.generated && !f.isTestSource()).toList();
        var mainClass = pom != null && pom.mainClass != null ? pom.mainClass
                : entries.isEmpty() ? null : qualified(entries.get(0));
        boolean nativeDll = a.files.stream().anyMatch(f -> f.extension.equals(".dll"))
                || pom != null && pom.hasDependency("mssql-jdbc_auth");

        var vs = addStep(doc, "VS Code から実行する（F5）", StepKind.RUN);
        vs.goal = "作ったアプリを VS Code から起動します。";
        if (mainClass != null) vs.operations.add("エクスプローラーで main を持つクラス（" + mainClass + "）を開く。");
        vs.operations.add("main メソッドの上に出る [Run] をクリックする（デバッグするなら [Debug]、または F5）。");
        if (nativeDll) {
            vs.operations.add("DLL を使うので、[実行とデバッグ] > [launch.json ファイルを作成します] で作った .vscode/launch.json の該当の構成に \"vmArgs\": \"-Djava.library.path=native --enable-native-access=ALL-UNNAMED\" を足す。");
        }
        vs.body = entries.isEmpty() ? "このソースには main メソッドを持つクラスが見つかりませんでした（ライブラリとして使うプロジェクトの可能性があります）。"
                : "main メソッドを持つクラス: " + String.join("、", entries.stream().map(TutorialBuilder::qualified).toList());
        if (a.usesSwing) vs.checkPoints.add("ウィンドウが開く。");
        if (a.usesSqlServer) vs.checkPoints.add("データベースに接続できる（接続できないときは、データベースの章のスクリプトを実行したか、TCP/IP と SQL Server Browser を確かめる）。");
        vs.pitfalls.add("[Run] が出ないときは、Java の拡張機能がプロジェクトを読み込み終わっていない。右下の進捗が消えるまで待つ。");

        var cmd = addStep(doc, "コマンドで実行する", StepKind.RUN);
        cmd.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        cmd.goal = "JAR を java コマンドで起動します（VS Code が無くても動くことの確認）。";
        cmd.operations.add("mvn -q package -DskipTests で JAR を作ってから、下のコマンドを実行する。");
        var finalName = pom == null ? "app" : pom.finalName != null ? pom.finalName : pom.artifactId + "-" + pom.version;
        var opts = nativeDll ? "--enable-native-access=ALL-UNNAMED -Djava.library.path=native " : "";
        cmd.codeBlock = mainClass == null ? "java -jar target\\" + finalName + ".jar"
                : "java " + opts + "-cp \"target\\" + finalName + ".jar;target\\lib\\*\" " + mainClass;
        cmd.codeLanguage = "powershell";
        cmd.body = "-cp（クラスパス）には、アプリの JAR と依存ライブラリ（target\\lib\\*）を ; でつないで並べます。"
                + (pom != null && pom.plugin("maven-jar-plugin") != null && pom.mainClass != null
                ? "このソースは JAR のマニフェストに起動クラスと lib/ を書いているので、java -jar target\\" + finalName + ".jar でも起動できます。" : "");
        var single = catalog.jepByTitle("Launch Single-File Source-Code Programs");
        if (single != null) cmd.body += "\n\n（参考）1 ファイルだけの小さなプログラムは、java Foo.java のようにコンパイルせずに実行できます（公式: JDK "
                + single.version + " の " + DefinitionCatalog.numberOf(single) + " " + single.docUrl + "）。";
        cmd.checkPoints.add("VS Code から実行したときと同じように動く。");
        if (nativeDll) cmd.pitfalls.add("「no mssql-jdbc_auth in java.library.path」は DLL が見つからない。-Djava.library.path に DLL のあるフォルダーを指定する。");
    }

    private static String qualified(SourceFileRecord f) {
        var main = FileClassifier.mainType(f);
        var name = main == null ? f.baseName() : main.name;
        return f.java == null || f.java.packageName.isEmpty() ? name : f.java.packageName + "." + name;
    }

    private boolean hasTests() {
        return ctx.analysis.files.stream().anyMatch(f -> f.role == FileRole.TEST && !f.generated);
    }

    private void buildTest(TutorialDocument doc) {
        var a = ctx.analysis;
        var tests = a.files.stream().filter(f -> f.role == FileRole.TEST && !f.generated).toList();
        startChapter("テストする");
        var s = addStep(doc, "すべてのテストを実行する（mvn test）", StepKind.TEST);
        s.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        s.goal = "テスト " + tests.size() + " ファイルを実行して、作ったクラスが正しく動くことを確かめます。";
        s.operations.add("mvn test を実行する。");
        s.operations.add("VS Code なら左の [テスト]（ビーカーのアイコン）> 一番上の ▷（すべてのテストを実行）。");
        s.codeBlock = "mvn test\n# 1 クラスだけ\nmvn test -Dtest=" + tests.get(0).baseName();
        s.codeLanguage = "powershell";
        int testMethods = 0;
        for (var f : tests) {
            if (f.java == null) continue;
            for (var e : f.java.flatten()) if (e.annotations.contains("@Test") || e.annotations.contains("@ParameterizedTest")) testMethods++;
        }
        s.body = "テストのファイル " + tests.size() + " 件・@Test のメソッド " + testMethods + " 個があります。\n"
                + "結果は target/surefire-reports に出ます。失敗したテストは「Tests run: …, Failures: 1」のように表示され、どの確認（assert）が違ったかが書かれます。";
        boolean dbTests = tests.stream().anyMatch(f -> f.content != null && (f.content.contains("Database") || f.content.contains("java.sql")));
        if (dbTests) s.body += "\n\nデータベースを使うテストがあります。データベースの章のスクリプトを実行し、SQL Server が動いている状態で実行してください。";
        s.checkPoints.add("BUILD SUCCESS と表示される。");
        var surefire = a.mainPom() == null ? null : a.mainPom().plugin("maven-surefire-plugin");
        if (surefire != null && surefire.notableConfig.containsKey("argLine")) {
            s.pitfalls.add("maven-surefire-plugin の argLine（" + surefire.notableConfig.get("argLine") + "）がテストの起動オプションになる。DLL を使うテストはここに -Djava.library.path が要る。");
        }
    }

    // =====================================================================
    // EXE 化（jpackage）
    // =====================================================================

    private void buildPackaging(TutorialDocument doc) {
        var a = ctx.analysis;
        var info = a.jpackageScript();
        startChapter("EXE にする（jpackage）");
        var intro = addStep(doc, "jpackage で EXE にする流れ", StepKind.OVERVIEW);
        intro.goal = "Java が入っていないパソコンでも動く EXE（実行環境入り）を作り、配置してショートカットを作ります。";
        var sb = new StringBuilder();
        sb.append("1. mvn package で JAR と依存（target/lib）を作る\n");
        sb.append("2. jpackage に渡すフォルダーへ JAR・lib・DLL をまとめる\n");
        sb.append("3. jpackage --type ").append(info.jpackageType == null ? "app-image" : info.jpackageType).append(" で EXE を作る\n");
        if (info.installDirectory != null) sb.append("4. ").append(info.installDirectory).append(" へ配置する\n");
        if (info.createsShortcut) sb.append("5. デスクトップにショートカットを作る\n");
        var jep = catalog.jepByTitle("Packaging Tool");
        if (jep != null) {
            sb.append("\n公式: jpackage は JDK ").append(jep.version).append(" の ").append(DefinitionCatalog.numberOf(jep))
                    .append("「").append(DefinitionCatalog.titleOf(jep)).append("」で正式になった道具です。 ").append(jep.docUrl);
        }
        intro.body = sb.toString().strip();

        var scriptFile = a.file(info.path);
        if (scriptFile != null) {
            var s = addFileStep(doc, scriptFile);
            s.kind = StepKind.PACKAGE_EXE;
            s.pitfalls.add("--add-modules を書かないと、jdk.localedata（日本語の曜日）や jdk.charsets（Shift_JIS）が実行環境に入らない。ALL-DEFAULT にすると java.sql まで抜けるので、一覧を明示する。");
            if (info.removesDistBeforeClean) s.pitfalls.add("jpackage が作った EXE は読み取り専用になり、mvn clean が target を消せずに失敗する。このスクリプトは先に target\\dist を Remove-Item -Force で消している。");
            else s.pitfalls.add("jpackage が作った EXE は読み取り専用になり、次の mvn clean が失敗することがある。先に target\\dist を Remove-Item -Force で消す。");
        }

        var run = addStep(doc, "スクリプトを実行して EXE を作る", StepKind.PACKAGE_EXE);
        run.operationsTitle = TutorialStep.TERMINAL_OPERATIONS;
        run.goal = "ビルド → EXE → 配置 → ショートカット作成を 1 回で行います。";
        run.operations.add("ターミナルで下のコマンドを実行する。");
        run.codeBlock = "pwsh -File " + info.path.replace('/', '\\');
        run.codeLanguage = "powershell";
        if (info.appName != null) run.checkPoints.add("target\\dist\\" + info.appName + "\\" + info.appName + ".exe ができている。");
        if (info.createsShortcut) run.checkPoints.add("デスクトップにショートカットができ、ダブルクリックでアプリが起動する。");
        run.pitfalls.add("pwsh（PowerShell 7）が無いときは powershell -ExecutionPolicy Bypass -File … で実行する。");
    }

    // =====================================================================
    // 用語集
    // =====================================================================

    private void buildGlossary(TutorialDocument doc) {
        var a = ctx.analysis;
        startChapter("用語集");
        var s = addStep(doc, "このソースに出てくる用語", StepKind.GLOSSARY);
        s.goal = "手順書に出てくる言葉の意味をまとめます。";
        var all = new StringBuilder();
        for (var f : a.files) {
            if (f.content != null && !f.generated) all.append(f.content).append('\n');
            if (all.length() > 20_000_000) break;
        }
        var text = all.toString();
        var sb = new StringBuilder();
        for (var g : glossary) {
            if (g.detectToken() != null && !g.detectToken().isEmpty() && !text.contains(g.detectToken())) continue;
            doc.terms.add(new GlossaryEntry(g.term(), g.category(), g.description()));
            sb.append("・").append(g.term()).append(g.reading() == null ? "" : "（" + g.reading() + "）").append("［").append(g.category()).append("］\n　")
                    .append(g.description()).append('\n');
        }
        for (var e : a.featureUsage.entrySet()) {
            doc.terms.add(new GlossaryEntry(e.getKey().term(), "Java の書き方", e.getKey().description()));
        }
        s.body = sb.isEmpty() ? "（用語集のマスタが空です）" : sb.toString().strip();

        addKeywordStep(doc);
        addOperatorStep(doc);
        addFeatureStep(doc);
        addApiStep(doc);
        addMavenStep(doc);
    }

    private void addKeywordStep(TutorialDocument doc) {
        var a = ctx.analysis;
        var s = addStep(doc, "このソースで使っている Java のキーワード（" + a.keywordUsage.size() + " 語）", StepKind.GLOSSARY);
        s.goal = "ソースの中に実際に出てくる Java のキーワードだけを、公式（Java 言語仕様 JLS）の分類で並べます。";
        var sb = new StringBuilder();
        if (!catalog.hasKeywords()) {
            sb.append("（⑦ 定義の更新 で JLS から取り込むと、各語に公式の分類と説明ページの URL が付きます）\n\n");
        } else {
            sb.append("出典: Java 言語仕様（JLS）第 3.9 節（Java SE ").append(catalog.keywordSpecVersion()).append("）\n\n");
        }
        var groups = new LinkedHashMap<String, List<String>>();
        for (var e : a.keywordUsage.entrySet()) {
            var k = catalog.keyword(e.getKey());
            var group = k == null ? (sourcetutor.core.analysis.JavaParser.CONTEXTUAL_KEYWORDS.contains(e.getKey()) ? KeywordCategory.CONTEXTUAL.label() : KeywordCategory.RESERVED.label())
                    : k.category.label();
            var line = e.getKey() + "（" + e.getValue() + " ファイル）" + (k == null ? "" : " … " + k.detail + " " + k.docUrl);
            groups.computeIfAbsent(group, x -> new ArrayList<>()).add(line);
        }
        for (var e : groups.entrySet()) {
            sb.append("■ ").append(e.getKey()).append("（").append(e.getValue().size()).append(" 語）\n");
            for (var line : e.getValue()) sb.append("・").append(line).append('\n');
            sb.append('\n');
        }
        if (catalog.hasKeywords()) {
            var unused = new ArrayList<String>();
            for (var k : catalog.keywords()) {
                if (k.category == KeywordCategory.RESERVED && !a.keywordUsage.containsKey(k.keyword)) unused.add(k.keyword);
            }
            if (!unused.isEmpty()) sb.append("■ このソースでは使っていない予約語（").append(unused.size()).append(" 語）\n").append(String.join("、", unused)).append('\n');
        }
        s.body = sb.toString().strip();
    }

    private void addOperatorStep(TutorialDocument doc) {
        var a = ctx.analysis;
        if (a.operatorUsage.isEmpty()) return;
        var s = addStep(doc, "このソースで使っている演算子と区切り子（" + a.operatorUsage.size() + " 個）", StepKind.GLOSSARY);
        s.goal = "ソースに出てくる記号を、公式（JLS 第 3.11 節・第 3.12 節）の分類で並べます。";
        var sb = new StringBuilder();
        for (var e : a.operatorUsage.entrySet()) {
            var k = catalog.operator(e.getKey());
            sb.append("・").append(e.getKey()).append("　").append(describeOperator(e.getKey())).append("（").append(e.getValue()).append(" ファイル）");
            if (k != null) sb.append(" … ").append(k.category.label()).append(" ").append(k.docUrl);
            sb.append('\n');
        }
        s.body = sb.toString().strip();
    }

    static String describeOperator(String op) {
        return switch (op) {
            case "=" -> "代入";
            case "==" -> "等しい（参照の比較。文字列の中身は equals で比べる）";
            case "!=" -> "等しくない";
            case "<", ">", "<=", ">=" -> "大小の比較";
            case "&&" -> "かつ（左が false なら右は評価しない）";
            case "||" -> "または（左が true なら右は評価しない）";
            case "!" -> "否定";
            case "?", ":" -> "条件演算子（条件 ? 真の値 : 偽の値）。: は拡張 for・switch のラベルにも使う";
            case "->" -> "ラムダ式・switch の case の矢印";
            case "::" -> "メソッド参照";
            case "+" -> "足し算・文字列の連結";
            case "-", "*", "/", "%" -> "算術（% は割り算の余り）";
            case "++", "--" -> "1 増やす・1 減らす";
            case "+=", "-=", "*=", "/=", "%=" -> "計算して代入";
            case "&", "|", "^", "~" -> "ビット演算（boolean では論理演算）";
            case "<<", ">>", ">>>" -> "ビットのシフト";
            case "&=", "|=", "^=", "<<=", ">>=", ">>>=" -> "ビット演算して代入";
            case "(", ")" -> "メソッドの呼び出し・優先順位のかっこ";
            case "{", "}" -> "ブロック（クラス・メソッド・if などの中身）";
            case "[", "]" -> "配列";
            case ";" -> "文の終わり";
            case "," -> "区切り";
            case "." -> "メンバーの呼び出し・パッケージの区切り";
            case "..." -> "可変長引数";
            case "@" -> "アノテーション";
            default -> "";
        };
    }

    private void addFeatureStep(TutorialDocument doc) {
        var a = ctx.analysis;
        if (a.featureUsage.isEmpty()) return;
        var s = addStep(doc, "このソースで使っている Java の書き方と、正式になった JDK（JEP）", StepKind.GLOSSARY);
        s.goal = "新しい書き方が「JDK のどの版から使えるか」を公式（OpenJDK の JEP）で確かめます。";
        var sb = new StringBuilder();
        if (!catalog.hasJeps()) sb.append("（⑦ 定義の更新 で OpenJDK から JEP 一覧を取り込むと、各書き方が正式になった JDK の版と JEP が付きます）\n\n");
        var sorted = new ArrayList<>(a.featureUsage.entrySet());
        sorted.sort((x, y) -> Integer.compare(y.getValue(), x.getValue()));
        int release = a.javaRelease();
        for (var e : sorted) {
            var f = e.getKey();
            sb.append("・").append(f.term()).append("（").append(e.getValue()).append(" ファイル）\n　").append(f.description()).append('\n');
            var note = explainer.officialNote(f);
            if (note != null) sb.append("　公式: ").append(note).append('\n');
            int since = sinceOf(f);
            if (release > 0 && since > release) sb.append("　※ pom.xml の release（").append(release).append("）より新しい書き方です。\n");
        }
        s.body = sb.toString().strip();
    }

    private void addApiStep(TutorialDocument doc) {
        var a = ctx.analysis;
        var byModule = new TreeMap<String, List<String>>();
        int unresolved = 0;
        for (var e : a.externalImports.entrySet()) {
            var name = e.getKey();
            boolean wildcard = name.endsWith(".*");
            var bare = wildcard ? name.substring(0, name.length() - 2) : name;
            if (!(bare.startsWith("java.") || bare.startsWith("javax.") || bare.startsWith("jdk.") || bare.startsWith("org.w3c.") || bare.startsWith("org.xml."))) continue;
            var k = wildcard ? catalog.apiPackage(bare) : catalog.apiType(bare);
            if (k == null) {
                unresolved++;
                byModule.computeIfAbsent("（モジュール不明）", x -> new ArrayList<>()).add(name + "（" + e.getValue() + " ファイル）");
                continue;
            }
            byModule.computeIfAbsent(k.detail == null || k.detail.isEmpty() ? "（モジュール不明）" : k.detail, x -> new ArrayList<>())
                    .add(name + "（" + e.getValue() + " ファイル）… " + k.docUrl);
        }
        if (byModule.isEmpty()) return;
        int total = byModule.values().stream().mapToInt(List::size).sum();
        var s = addStep(doc, "このソースで使っている Java SE の API（" + total + " 個）", StepKind.GLOSSARY);
        s.goal = "import している Java 標準の型を、所属するモジュールごとに並べます。jpackage の --add-modules に入れるモジュールの確認にも使えます。";
        var sb = new StringBuilder();
        if (!catalog.hasApi()) sb.append("（⑦ 定義の更新 で Java SE の API 文書の索引を取り込むと、所属するモジュールと説明ページの URL が付きます）\n\n");
        else sb.append("出典: Java SE ").append(catalog.apiVersion()).append(" の API 文書（docs.oracle.com）\n\n");
        for (var e : byModule.entrySet()) {
            sb.append("■ ").append(e.getKey()).append("（").append(e.getValue().size()).append(" 個）\n");
            for (var line : e.getValue()) sb.append("・").append(line).append('\n');
            sb.append('\n');
        }
        var jp = a.jpackageScript();
        if (jp != null && !jp.addModules.isEmpty() && catalog.hasApi()) {
            var missing = new ArrayList<String>();
            for (var module : byModule.keySet()) {
                if (module.startsWith("（")) continue;
                if (!jp.addModules.contains(module)) missing.add(module);
            }
            sb.append(missing.isEmpty() ? "使っているモジュールは、すべて " + jp.path + " の --add-modules に入っています。"
                    : "次のモジュールは " + jp.path + " の --add-modules に入っていません（EXE で動かすと型が見つからない可能性があります）: " + String.join("、", missing));
        }
        if (unresolved > 0 && catalog.hasApi()) sb.append("\n\n公式の索引に見つからなかったもの: ").append(unresolved).append(" 個（JDK の内部 API か、古い版で削除された型の可能性があります）");
        s.body = sb.toString().strip();
    }

    private void addMavenStep(TutorialDocument doc) {
        var a = ctx.analysis;
        var rows = new ArrayList<String>();
        for (var pom : a.poms) {
            for (var d : pom.dependencies) rows.add(mavenRow(d.coordinates(), d.version, d.scope));
            for (var p : pom.plugins) rows.add(mavenRow(p.coordinates(), p.version, "plugin"));
        }
        if (rows.isEmpty()) return;
        var s = addStep(doc, "Maven の依存とプラグインの版（執筆時点と公式の最新）", StepKind.GLOSSARY);
        s.goal = "pom.xml に書いた版と、Maven Central の最新の安定版を並べます。";
        var sb = new StringBuilder();
        if (!catalog.hasMaven()) sb.append("（⑦ 定義の更新 で Maven Central から取り込むと、公式の最新版が並びます）\n\n");
        for (var r : rows) sb.append("・").append(r).append('\n');
        s.body = sb.toString().strip();
    }

    private String mavenRow(String coordinates, String version, String scope) {
        var latest = catalog.maven(coordinates);
        var sb = new StringBuilder(coordinates).append("［").append(scope).append("］ 執筆時点 ").append(version == null || version.isEmpty() ? "（指定なし）" : version);
        if (latest != null) {
            sb.append(" ／ 公式の最新の安定版 ").append(latest.keywords == null || latest.keywords.isEmpty() ? "（なし）" : latest.keywords);
            if (latest.keywords != null && latest.keywords.equals(version)) sb.append("（同じ）");
        }
        return sb.toString();
    }

    // =====================================================================
    // 採番
    // =====================================================================

    private void startChapter(String title) {
        chapterNo++;
        chapterTitle = title;
    }

    private TutorialStep addStep(TutorialDocument doc, String title, StepKind kind) {
        var s = new TutorialStep();
        s.chapterNo = chapterNo;
        s.chapterTitle = chapterTitle;
        s.stepNo = ++stepNo;
        s.stepLabel = "手順 " + s.stepNo;
        s.title = title;
        s.kind = kind;
        doc.steps.add(s);
        return s;
    }
}
