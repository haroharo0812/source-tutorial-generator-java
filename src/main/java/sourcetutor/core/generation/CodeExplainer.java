package sourcetutor.core.generation;

import sourcetutor.core.analysis.FileClassifier;
import sourcetutor.core.definitions.DefinitionCatalog;
import sourcetutor.core.models.BuildScriptInfo;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.ElementKind;
import sourcetutor.core.models.FileRole;
import sourcetutor.core.models.ImportDecl;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.LanguageKind;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.models.TeachingDepth;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1 ファイル分の日本語の解説を組み立てる。
 *
 * 「このファイルの役割 → package と置き場所 → import（使う道具）→ 宣言している型 → 行ごとの読み進め方 →
 * 出てくる Java の書き方（公式の JEP つき）→ 使っている自作の型 → 使っている Java SE の API（公式の説明ページ）」
 * という決まった順番で書くので、どのファイルでも同じ読み方ができる。
 */
public final class CodeExplainer {

    /** よく使うパッケージの用途（公式の定義が無くても説明できるように持っておく）。 */
    static final Map<String, String> PACKAGE_PURPOSES = Map.ofEntries(
            Map.entry("java.lang", "String・数値・例外など、Java の基本の型（import しなくても使える）"),
            Map.entry("java.util", "List・Map・Set などの入れ物と、便利な道具"),
            Map.entry("java.util.function", "ラムダ式を受け取る型（Function・Consumer・Supplier など）"),
            Map.entry("java.util.stream", "一覧の絞り込み・変換・集計（Stream API）"),
            Map.entry("java.util.regex", "正規表現（文字列のパターン検索）"),
            Map.entry("java.util.concurrent", "並行処理（スレッドプール・同時に使える入れ物）"),
            Map.entry("java.util.concurrent.atomic", "複数のスレッドから安全に書き換えられる値"),
            Map.entry("java.io", "ファイル・入出力の基本"),
            Map.entry("java.nio.file", "ファイルとフォルダーの読み書き（Path・Files）"),
            Map.entry("java.nio.charset", "文字コード（UTF-8・Shift_JIS）"),
            Map.entry("java.math", "誤差の出ない数（BigDecimal・BigInteger）"),
            Map.entry("java.time", "日付と時刻（LocalDate・LocalDateTime）"),
            Map.entry("java.time.format", "日付と時刻の書式"),
            Map.entry("java.sql", "データベースへの接続と SQL の実行（JDBC）"),
            Map.entry("java.net", "URL・ネットワーク"),
            Map.entry("java.net.http", "HTTP の通信（HttpClient）"),
            Map.entry("java.security", "ハッシュ計算・暗号"),
            Map.entry("java.text", "数値や日付の書式"),
            Map.entry("java.lang.reflect", "型やメソッドを実行中に調べる仕組み（リフレクション）"),
            Map.entry("java.awt", "画面の基本の部品・色・フォント・座標"),
            Map.entry("java.awt.event", "マウス・キー・ボタンなどの出来事（イベント）"),
            Map.entry("java.awt.geom", "図形と座標の計算"),
            Map.entry("java.awt.image", "画像"),
            Map.entry("java.awt.print", "印刷"),
            Map.entry("java.awt.datatransfer", "クリップボード"),
            Map.entry("javax.swing", "Swing の画面部品（JFrame・JPanel・JButton など）"),
            Map.entry("javax.swing.table", "表（JTable）のデータと見た目"),
            Map.entry("javax.swing.border", "部品の枠線"),
            Map.entry("javax.swing.event", "Swing の部品の出来事（選択が変わった など）"),
            Map.entry("javax.swing.text", "文字入力欄の中身"),
            Map.entry("javax.swing.tree", "木構造の表示（JTree）"),
            Map.entry("javax.swing.plaf", "Swing の見た目の設定"),
            Map.entry("javax.imageio", "画像ファイルの読み書き"),
            Map.entry("javax.xml.parsers", "XML の読み込み"),
            Map.entry("org.w3c.dom", "XML を木として扱う型"),
            Map.entry("org.junit.jupiter.api", "JUnit 5 のテストの書き方（@Test・Assertions）"),
            Map.entry("com.zaxxer.hikari", "データベースの接続プール（HikariCP）"),
            Map.entry("com.fasterxml.jackson.databind", "JSON の読み書き（Jackson）"),
            Map.entry("com.microsoft.sqlserver.jdbc", "SQL Server の JDBC ドライバーの専用機能"));

    /** 継承・実装の相手として多いもの。 */
    static final Map<String, String> BASE_TYPES = Map.ofEntries(
            Map.entry("JFrame", "メインのウィンドウ（タイトルバー付きの窓）"),
            Map.entry("JDialog", "ダイアログ（親の画面の上に開く窓）"),
            Map.entry("JPanel", "部品を並べる入れ物"),
            Map.entry("JComponent", "Swing のすべての部品の元。自分で絵を描く部品を作るときに継承する"),
            Map.entry("JButton", "ボタン"),
            Map.entry("JLabel", "文字や画像を表示するラベル"),
            Map.entry("JTextField", "1 行の文字入力欄"),
            Map.entry("JTextArea", "複数行の文字入力欄"),
            Map.entry("JScrollPane", "中身をスクロールさせる入れ物"),
            Map.entry("JComboBox", "選択肢から選ぶ入力欄（ドロップダウン）"),
            Map.entry("JSpinner", "数値を上下ボタンで増減する入力欄"),
            Map.entry("JTable", "表"),
            Map.entry("JTree", "木構造の表示"),
            Map.entry("JTabbedPane", "タブで切り替える入れ物"),
            Map.entry("AbstractTableModel", "表（JTable）に出すデータの元"),
            Map.entry("SwingWorker", "時間のかかる処理を裏で動かす道具"),
            Map.entry("LayoutManager", "部品の並べ方"),
            Map.entry("LayoutManager2", "部品の並べ方（制約つき）"),
            Map.entry("ActionListener", "ボタンを押したときの処理を受け取る約束"),
            Map.entry("Runnable", "引数なしで実行できる処理の約束"),
            Map.entry("AutoCloseable", "try-with-resources で自動的に close できる約束"),
            Map.entry("Closeable", "close で後片付けできる約束"),
            Map.entry("Comparable", "大小を比べられる約束（並べ替えに使う）"),
            Map.entry("Iterable", "for 文で 1 つずつ取り出せる約束"),
            Map.entry("Exception", "呼び出し元に処理を必ず書かせる例外（チェック例外）"),
            Map.entry("RuntimeException", "書き忘れても コンパイルは通る例外（非チェック例外）"),
            Map.entry("Thread", "スレッド"),
            Map.entry("Cloneable", "clone で複製できる印"),
            Map.entry("Serializable", "ファイルなどへ書き出せる印"));

    private final GenerationContext ctx;

    public CodeExplainer(GenerationContext ctx) {
        this.ctx = ctx;
    }

    /** 1 ファイル分の解説。 */
    public String explain(SourceFileRecord file) {
        var sb = new StringBuilder();
        switch (file.language) {
            case JAVA -> explainJava(sb, file);
            case SQL -> explainSql(sb, file);
            case XML -> {
                if (file.fileName.equalsIgnoreCase("pom.xml")) explainPom(sb, file);
                else explainGeneric(sb, file);
            }
            case PROPERTIES -> explainProperties(sb, file);
            case POWERSHELL, BATCH, SHELL -> explainScript(sb, file);
            case MARKDOWN -> explainMarkdown(sb, file);
            default -> explainGeneric(sb, file);
        }
        return sb.toString().strip();
    }

    // =====================================================================
    // Java
    // =====================================================================

    private void explainJava(StringBuilder sb, SourceFileRecord file) {
        var syntax = file.java;
        sb.append("■ このファイルの役割\n").append(describePurpose(file)).append("\n\n");
        if (syntax == null) {
            sb.append("（構造を読み取れなかったため、本文をそのまま載せています。）\n");
            return;
        }
        if (!syntax.packageName.isEmpty()) {
            sb.append("■ package と置き場所\n");
            sb.append("package ").append(syntax.packageName).append("; … このファイルのクラスは「")
                    .append(syntax.packageName).append("」パッケージに入ります。ファイルは ")
                    .append(expectedFolder(file)).append(" に置きます。")
                    .append("パッケージ名とフォルダーの並びが違うと、コンパイルエラー（package の宣言が違う）になります。\n\n");
        }

        if (!syntax.imports.isEmpty()) {
            sb.append("■ import（使う道具の宣言）\n");
            sb.append("import は「別のパッケージの型を、パッケージ名を付けずに書けるようにする」宣言です。\n");
            int shown = 0;
            for (var imp : syntax.imports) {
                if (shown++ >= 40) {
                    sb.append("・ほか ").append(syntax.imports.size() - 40).append(" 件\n");
                    break;
                }
                sb.append("・").append(imp.toSource()).append("　… ").append(describeImport(file, imp)).append('\n');
            }
            sb.append('\n');
        }

        var types = syntax.types.stream().filter(e -> e.kind.isType()).toList();
        if (!types.isEmpty()) {
            sb.append("■ 宣言している型\n");
            for (var t : types) appendType(sb, t, "");
        }

        if (ctx.options.includeWalkthrough && !types.isEmpty() && ctx.options.depth != TeachingDepth.OUTLINE) {
            var lines = walkthrough(syntax.flatten());
            if (!lines.isEmpty()) {
                sb.append("■ 行ごとの読み進め方\n");
                for (var line : lines) sb.append(line).append('\n');
                sb.append('\n');
            }
        }

        if (!syntax.features.isEmpty()) {
            sb.append("■ このファイルに出てくる Java の書き方\n");
            for (var e : syntax.features.entrySet()) {
                var feature = e.getKey();
                sb.append("・").append(feature.term()).append("（").append(e.getValue()).append(" 行目あたり）… ").append(feature.description());
                var official = officialNote(feature);
                if (official != null) sb.append("\n　　→ 公式: ").append(official);
                sb.append('\n');
            }
            sb.append('\n');
        }

        var deps = ctx.dependenciesFrom(file.relativePath);
        if (!deps.isEmpty()) {
            sb.append("■ このファイルが使っている、自分で作った型\n");
            int n = 0;
            for (var d : deps) {
                if (n++ >= 30) {
                    sb.append("・ほか ").append(deps.size() - 30).append(" 件\n");
                    break;
                }
                var to = ctx.file(d.toPath());
                var order = to == null ? "" : to.teachOrder > file.teachOrder ? "（この後の手順で作る）" : "（作成済み）";
                sb.append("・").append(d.detail()).append("　… ").append(d.toPath()).append(order).append('\n');
            }
            sb.append("まだ作っていない型を使っていると、その型を作るまで赤い波線（cannot find symbol）が出ます。\n\n");
        }

        var api = officialApiLinks(syntax.imports);
        if (!api.isEmpty()) {
            sb.append("■ 使っている Java SE の API（公式の説明ページ）\n");
            for (var line : api) sb.append(line).append('\n');
            sb.append('\n');
        }
    }

    /** ファイルの役割を 1〜3 文で。 */
    String describePurpose(SourceFileRecord file) {
        var head = file.relativePath + " は「" + file.layer.chapterTitle() + "」にあたる" + file.role.description() + "です。";
        var main = FileClassifier.mainType(file);
        if (main == null) {
            return switch (file.role) {
                case MODULE_INFO -> head + " このモジュールが使うモジュール（requires）と公開するパッケージ（exports）を決めます。";
                case PACKAGE_INFO -> head + " パッケージの説明（Javadoc）を書くためのファイルです。";
                default -> head;
            };
        }
        var sb = new StringBuilder(head);
        sb.append(" ").append(main.kind.label()).append(" ").append(main.name).append(" を宣言しています。");
        if (main.docComment != null) sb.append(" 役割は「").append(main.docComment).append("」です。");
        int nested = 0;
        for (var c : main.children) if (c.kind.isType()) nested++;
        if (nested > 0) sb.append(" 中に入れ子の型が ").append(nested).append(" 個あります。");
        if (file.role == FileRole.ENTRY_POINT) sb.append(" main メソッドを持つので、アプリはここから動き始めます。");
        if (file.role == FileRole.TEST) sb.append(" テストなので src/test/java に置き、mvn test で実行します（アプリの JAR には入りません）。");
        return sb.toString();
    }

    private static String expectedFolder(SourceFileRecord file) {
        var root = file.isTestSource() ? "src/test/java/" : "src/main/java/";
        return file.folder().contains("src/") ? file.folder() : root + file.java.packageName.replace('.', '/');
    }

    /** import 1 件の説明。 */
    String describeImport(SourceFileRecord file, ImportDecl imp) {
        if (imp.module()) {
            var m = ctx.catalog.apiModule(imp.name());
            return "モジュール " + imp.name() + " が公開しているパッケージをまとめて使う（JDK 25 からの書き方）" + (m == null ? "" : "（" + m.docUrl + "）");
        }
        var name = imp.name();
        if (imp.isStatic()) {
            var owner = imp.wildcard() ? name : name.substring(0, Math.max(0, name.lastIndexOf('.')));
            return FileClassifier.simpleTypeName(owner) + " の static メンバー" + (imp.wildcard() ? "（すべて）" : "「" + imp.simpleName() + "」")
                    + "を、クラス名を付けずに使う";
        }
        // 自分のプロジェクトの型
        for (var d : ctx.dependenciesFrom(file.relativePath)) {
            if (!imp.wildcard() && d.detail().contains(imp.simpleName())) return "このプロジェクトの型（" + d.toPath() + "）";
        }
        var pkg = imp.wildcard() ? name : imp.packageName();
        if (ctx.analysis.packages.containsKey(pkg)) return "このプロジェクトの " + pkg + " パッケージ" + (imp.wildcard() ? "の型すべて" : "の型");
        var type = imp.wildcard() ? null : ctx.catalog.apiType(name);
        if (type != null) return "Java SE の API（" + type.detail + " モジュール）。" + purposeOf(pkg);
        var p = imp.wildcard() ? ctx.catalog.apiPackage(name) : null;
        if (p != null) return "Java SE の " + name + " パッケージ（" + p.detail + " モジュール）の型すべて。" + purposeOf(pkg);
        var lib = ctx.libraryOf(name);
        if (lib != null) return "pom.xml の依存「" + lib + "」の型。" + purposeOf(pkg);
        var purpose = purposeOf(pkg);
        return purpose.isEmpty() ? "外部の型" : purpose;
    }

    static String purposeOf(String pkg) {
        var p = pkg;
        while (!p.isEmpty()) {
            var v = PACKAGE_PURPOSES.get(p);
            if (v != null) return v;
            int dot = p.lastIndexOf('.');
            if (dot < 0) break;
            p = p.substring(0, dot);
        }
        return "";
    }

    private void appendType(StringBuilder sb, CodeElement type, String indent) {
        sb.append(indent).append("● ").append(type.kind.label()).append(" ").append(type.name).append('\n');
        if (type.docComment != null) sb.append(indent).append("　目的: ").append(type.docComment).append('\n');
        if (!type.modifiers.isBlank()) sb.append(indent).append("　修飾子: ").append(type.modifiers).append("　… ").append(describeModifiers(type.modifiers)).append('\n');
        if (!type.annotations.isEmpty()) sb.append(indent).append("　アノテーション: ").append(String.join(" ", type.annotations)).append('\n');
        if (!type.baseTypes.isEmpty()) {
            sb.append(indent).append("　継承・実装: ").append(String.join(", ", type.baseTypes)).append("　… ").append(describeBaseTypes(type)).append('\n');
        }
        sb.append(indent).append("　場所: ").append(type.startLine).append(" 行目 〜 ").append(type.endLine).append(" 行目\n");
        var members = type.children.stream().filter(c -> !c.kind.isType()).toList();
        if (type.kind == ElementKind.ENUM) {
            var constants = members.stream().filter(c -> c.kind == ElementKind.ENUM_CONSTANT).map(c -> c.name).toList();
            if (!constants.isEmpty()) {
                sb.append(indent).append("　選択肢（").append(constants.size()).append(" 件）: ").append(String.join("、", limit(constants, 40))).append('\n');
                sb.append(indent).append("　enum は「決まった選択肢に名前を付けた型」です。値の取り違えを防げます。\n");
            }
        }
        if (type.kind == ElementKind.RECORD) {
            var comps = members.stream().filter(c -> c.kind == ElementKind.RECORD_COMPONENT).map(c -> c.signature).toList();
            if (!comps.isEmpty()) {
                sb.append(indent).append("　項目: ").append(String.join("、", comps)).append('\n');
                sb.append(indent).append("　record は項目を宣言するだけで、コンストラクター・項目名と同じ名前の読み出しメソッド・equals・toString が自動で作られます。\n");
            }
        }
        var counts = new LinkedHashMap<ElementKind, Integer>();
        for (var m : members) counts.merge(m.kind, 1, Integer::sum);
        if (!counts.isEmpty()) {
            var parts = new ArrayList<String>();
            for (var e : counts.entrySet()) parts.add(e.getKey().label() + " " + e.getValue() + " 件");
            sb.append(indent).append("　メンバー: ").append(String.join("、", parts)).append('\n');
        }
        if (ctx.options.depth == TeachingDepth.BEGINNER) {
            int shown = 0;
            for (var m : members) {
                if (m.kind == ElementKind.ENUM_CONSTANT || m.kind == ElementKind.RECORD_COMPONENT) continue;
                if (shown++ >= 60) {
                    sb.append(indent).append("　　- ほか ").append(members.size() - 60).append(" 件\n");
                    break;
                }
                sb.append(indent).append("　　- ").append(m.kind.label()).append(" ").append(m.name).append("（").append(m.startLine).append(" 行目）… ")
                        .append(m.docComment != null ? m.docComment : describeByName(m)).append('\n');
            }
        }
        sb.append('\n');
        for (var c : type.children) if (c.kind.isType()) appendType(sb, c, indent + "　");
    }

    /** 行番号つきの読み進め方。 */
    static List<String> walkthrough(List<CodeElement> all) {
        var lines = new ArrayList<String>();
        int skipped = 0;
        for (var e : all) {
            if (e.kind == ElementKind.ENUM_CONSTANT || e.kind == ElementKind.RECORD_COMPONENT) continue;
            if (lines.size() >= 80) {
                skipped++;
                continue;
            }
            var range = e.startLine == e.endLine ? e.startLine + " 行目" : e.startLine + " 〜 " + e.endLine + " 行目";
            var desc = e.docComment != null ? e.docComment : describeByName(e);
            lines.add("・" + range + ": " + e.kind.label() + " " + e.name + " … " + desc);
        }
        if (skipped > 0) lines.add("・ほか " + skipped + " 件（上から順に、同じ読み方で読み進めてください）");
        return lines;
    }

    /** メソッド名の頭（小文字で始まる語）から分かる役割。 */
    private static final String[][] VERB_PATTERNS = {
            {"main", "プログラムの入口。ここから実行が始まる"},
            {"get", "値を取り出す処理"}, {"set", "値を設定する処理"}, {"is", "条件に当てはまるかを true / false で返す処理"},
            {"has", "持っているかどうかを true / false で返す処理"}, {"can", "できるかどうかを true / false で返す処理"},
            {"load", "読み込む処理"}, {"read", "読み取る処理"}, {"fetch", "取ってくる処理"}, {"find", "条件に合うものを探す処理"},
            {"query", "データベースへ問い合わせる処理"}, {"list", "一覧を返す処理"}, {"count", "数を数える処理"},
            {"save", "保存する処理"}, {"insert", "新しい行を追加する処理"}, {"update", "既存の値を書き換える処理"},
            {"delete", "削除する処理"}, {"remove", "取り除く処理"}, {"add", "追加する処理"}, {"put", "入れる処理"},
            {"build", "組み立てて作る処理"}, {"create", "新しく作る処理"}, {"make", "作る処理"}, {"new", "新しく作る処理"},
            {"parse", "文字列を解析して構造にする処理"}, {"analyze", "解析する処理"}, {"detect", "判定する処理"},
            {"resolve", "対応するものを決める処理"}, {"export", "外部ファイルへ書き出す処理"}, {"write", "書き出す処理"},
            {"render", "表示用に組み立てる処理"}, {"paint", "画面に描く処理"}, {"draw", "描く処理"},
            {"format", "表示用の文字列に整える処理"}, {"describe", "説明用の文字列を返す処理"},
            {"validate", "入力が正しいかを確かめる処理"}, {"check", "確認する処理"}, {"ensure", "その状態になっていることを保証する処理"},
            {"apply", "設定を反映する処理"}, {"refresh", "表示や状態を作り直す処理"}, {"reload", "読み込み直す処理"},
            {"show", "画面に表示する処理"}, {"open", "開く処理"}, {"close", "閉じる処理"}, {"init", "初期化する処理"},
            {"run", "実行する処理"}, {"execute", "実行する処理"}, {"start", "開始する処理"}, {"stop", "停止する処理"},
            {"on", "何かが起きたときに呼ばれる処理（イベントの受け口）"}, {"handle", "出来事を処理する"},
            {"to", "別の形へ変換する処理"}, {"from", "別の形から作る処理"}, {"of", "値から作る処理"}, {"with", "一部を変えた複製を作る処理"},
            {"calc", "計算する処理"}, {"compute", "計算する処理"}, {"sum", "合計する処理"}, {"total", "合計を返す処理"},
            {"try", "失敗しても例外を投げずに結果を返す形"}, {"copy", "複製する処理"}, {"clear", "空にする処理"},
            {"select", "選ぶ処理"}, {"register", "登録する処理"}, {"reset", "初期状態に戻す処理"}, {"post", "確定させる処理"},
            {"print", "印刷・出力する処理"}, {"import", "取り込む処理"}, {"search", "検索する処理"}, {"sort", "並べ替える処理"},
            {"filter", "絞り込む処理"}, {"map", "変換する処理"}, {"test", "テスト（確かめる処理）"}, {"assert", "確かめる処理"},
            {"layout", "部品を並べる処理"}, {"bind", "画面とデータを結びつける処理"}, {"confirm", "確認を求める処理"}};

    /** 名前から役割を推測する（語の切れ目まで見る。フィールドには動詞を当てない）。 */
    static String describeByName(CodeElement e) {
        switch (e.kind) {
            case CONSTRUCTOR:
                return "インスタンスを作るときの初期化（new したときに動く）";
            case FIELD:
                return e.signature == null || e.signature.isBlank() ? "このクラスが持つ値" : "このクラスが持つ値（" + e.signature + "）";
            case INITIALIZER:
                return e.modifiers.contains("static") ? "クラスを最初に使うときに 1 回だけ動く初期化" : "インスタンスを作るたびに動く初期化";
            case ENUM_CONSTANT:
                return "選択肢の 1 つ";
            case RECORD_COMPONENT:
                return "record の項目";
            default:
                break;
        }
        if (e.kind.isType()) return e.kind.label() + "（入れ子）";
        if (e.annotations.contains("@Test")) return "テスト（@Test）";
        if (e.annotations.contains("@Override")) {
            var known = overrideMeaning(e.name);
            if (known != null) return known;
        }
        for (var p : VERB_PATTERNS) {
            if (startsWithWord(e.name, p[0])) return p[1];
        }
        // 動詞で始まらない名前（sentDate() など）は、引数なしで値を返すなら「その値を返す処理」と読む
        var sig = e.signature == null ? "" : e.signature;
        if (sig.matches(".*\\b" + java.util.regex.Pattern.quote(e.name) + "\\s*\\(\\s*\\).*") && !sig.matches(".*\\bvoid\\s+" + java.util.regex.Pattern.quote(e.name) + "\\b.*")) {
            return "「" + e.name + "」の値を返す処理（名前からの推測）";
        }
        return "処理（名前: " + e.name + "）";
    }

    private static String overrideMeaning(String name) {
        return switch (name) {
            case "toString" -> "文字列にしたときの見え方（親の toString を上書き）";
            case "equals" -> "同じかどうかの判定（親の equals を上書き）";
            case "hashCode" -> "ハッシュ値（equals と組で上書きする）";
            case "paintComponent" -> "部品を描く処理（Swing が描き直すたびに呼ぶ）";
            case "close" -> "後片付け（try-with-resources の終わりに呼ばれる）";
            case "run" -> "実行される処理（Runnable の約束）";
            case "actionPerformed" -> "ボタンなどが押されたときの処理";
            case "doInBackground" -> "裏のスレッドで動く処理（SwingWorker）";
            case "done" -> "裏の処理が終わったあと画面のスレッドで動く処理（SwingWorker）";
            case "layoutContainer" -> "部品を並べる処理（LayoutManager の約束）";
            default -> null;
        };
    }

    /** 小文字で始まる語で名前が始まっているか（getName は get、gettext は get ではない）。 */
    static boolean startsWithWord(String name, String word) {
        if (!name.startsWith(word)) return false;
        if (name.length() == word.length()) return true;
        char next = name.charAt(word.length());
        return Character.isUpperCase(next) || Character.isDigit(next) || next == '_';
    }

    static String describeModifiers(String modifiers) {
        var notes = new ArrayList<String>();
        for (var m : modifiers.split(" ")) {
            if (m.isBlank()) continue;
            notes.add(switch (m) {
                case "public" -> "どこからでも使える";
                case "protected" -> "同じパッケージと継承先から使える";
                case "private" -> "そのクラスの中だけで使える";
                case "static" -> "インスタンスを作らずに使う";
                case "final" -> "これ以上継承・上書き・再代入させない";
                case "abstract" -> "そのままでは使えず、継承して完成させる";
                case "sealed" -> "継承してよいクラスを permits に書いたものだけに限る";
                case "non-sealed" -> "sealed の制限をここで外す";
                case "synchronized" -> "同時に 1 つのスレッドだけが実行する";
                case "default" -> "インターフェイスの中で実装を持つ";
                case "native" -> "Java の外（C など）で実装されている";
                case "transient" -> "書き出し（シリアライズ）の対象から外す";
                case "volatile" -> "複数のスレッドから常に最新の値を読む";
                default -> m;
            });
        }
        return String.join("／", notes);
    }

    String describeBaseTypes(CodeElement type) {
        var notes = new ArrayList<String>();
        for (var b : type.baseTypes) {
            var simple = FileClassifier.simpleTypeName(b);
            var known = BASE_TYPES.get(simple);
            if (known != null) {
                notes.add(simple + " は" + known);
                continue;
            }
            var own = findProjectType(simple);
            notes.add(own != null ? simple + " はこのプロジェクトの型（" + own + "）" : simple + " を受け継ぐ／満たす");
        }
        return String.join("。", notes);
    }

    private Map<String, String> typeLocations;

    /** このプロジェクトで宣言している型の置き場所（最初に見つけたもの）。 */
    private String findProjectType(String simple) {
        if (typeLocations == null) {
            typeLocations = new java.util.HashMap<>();
            for (var f : ctx.analysis.files) {
                if (f.java == null) continue;
                for (var t : f.java.allTypes()) typeLocations.putIfAbsent(t.name, f.relativePath);
            }
        }
        return typeLocations.get(simple);
    }

    /** その書き方が正式になった JEP の説明（公式を取り込んでいなければ null）。 */
    String officialNote(JavaFeature feature) {
        if (!feature.hasJep() || !ctx.catalog.hasJeps()) return null;
        var jep = ctx.catalog.finalizedJep(feature);
        if (jep == null) return null;
        var sb = new StringBuilder();
        sb.append("JDK ").append(jep.version).append(" の ").append(DefinitionCatalog.numberOf(jep))
                .append("「").append(DefinitionCatalog.titleOf(jep)).append("」で正式化");
        var previews = ctx.catalog.previewJeps(feature);
        if (!previews.isEmpty()) {
            var parts = new ArrayList<String>();
            for (var p : previews) parts.add("JDK " + p.version);
            sb.append("（それまでは ").append(String.join("・", parts.stream().distinct().toList())).append(" でプレビュー）");
        }
        sb.append(" ").append(jep.docUrl);
        return sb.toString();
    }

    /** import している Java SE の型の、公式の説明ページ。 */
    List<String> officialApiLinks(List<ImportDecl> imports) {
        var list = new ArrayList<String>();
        if (!ctx.catalog.hasApi()) return list;
        for (var imp : imports) {
            if (imp.module()) continue;
            var name = imp.isStatic() ? imp.name().substring(0, Math.max(0, imp.name().lastIndexOf('.'))) : imp.name();
            if (imp.isStatic() && imp.wildcard()) name = imp.name();
            var type = imp.wildcard() && !imp.isStatic() ? null : ctx.catalog.apiType(name);
            if (type != null) {
                list.add("・" + name + "（" + type.detail + "）… " + type.docUrl);
            } else if (imp.wildcard() && !imp.isStatic()) {
                var p = ctx.catalog.apiPackage(imp.name());
                if (p != null) list.add("・" + imp.name() + " パッケージ（" + p.detail + "）… " + p.docUrl);
            }
            if (list.size() >= 15) {
                list.add("・（ほかの型は用語集の章「このソースで使っている Java SE の API」にまとめています）");
                break;
            }
        }
        return list;
    }

    // =====================================================================
    // Java 以外
    // =====================================================================

    private void explainSql(StringBuilder sb, SourceFileRecord file) {
        sb.append("■ このファイルの役割\n");
        sb.append(file.relativePath).append(" は SQL Server で実行するスクリプトです。");
        var info = ctx.analysis.sqlScripts.stream().filter(s -> s.path.equals(file.relativePath)).findFirst().orElse(null);
        if (info == null) {
            sb.append('\n');
            return;
        }
        if (!info.databases.isEmpty()) sb.append(" データベース ").append(String.join("、", info.databases)).append(" を作ります。");
        if (!info.tables.isEmpty()) sb.append(" テーブルを ").append(info.tables.size()).append(" 個作ります。");
        if (info.insertCount > 0) sb.append(" 初期データの投入（INSERT / MERGE）が ").append(info.insertCount).append(" か所あります。");
        sb.append("\n\n");
        if (!info.tables.isEmpty()) {
            sb.append("■ 作るテーブル\n");
            int n = 0;
            for (var t : info.tables) {
                if (n++ >= 60) {
                    sb.append("・ほか ").append(info.tables.size() - 60).append(" 個\n");
                    break;
                }
                sb.append("・").append(t.name).append("（").append(t.startLine).append(" 行目、列 ").append(t.columns.size()).append(" 個");
                if (!t.primaryKey.isEmpty()) sb.append("、主キー ").append(String.join(", ", t.primaryKey));
                if (!t.references.isEmpty()) sb.append("、参照先 ").append(String.join(", ", t.references));
                sb.append("）\n");
            }
            sb.append('\n');
        }
        if (info.batchCount > 0) {
            sb.append("■ GO について\n");
            sb.append("GO は SQL 文ではなく「ここまでを 1 回分として送る」区切りの印です（").append(info.batchCount)
                    .append(" か所）。SSMS と sqlcmd は理解しますが、JDBC で流すときは GO で分けてから 1 つずつ実行します。\n\n");
        }
        if (!info.views.isEmpty() || !info.procedures.isEmpty()) {
            sb.append("■ ビュー・ストアドプロシージャ\n");
            for (var v : info.views) sb.append("・ビュー ").append(v).append('\n');
            for (var p : info.procedures) sb.append("・ストアドプロシージャ ").append(p).append('\n');
            sb.append('\n');
        }
    }

    private void explainPom(StringBuilder sb, SourceFileRecord file) {
        var pom = ctx.analysis.poms.stream().filter(p -> p.path.equals(file.relativePath)).findFirst().orElse(null);
        sb.append("■ このファイルの役割\n");
        sb.append("pom.xml は Maven のプロジェクトの設計図です。ここに書いた依存ライブラリを Maven が自動でダウンロードし、")
                .append("コンパイル・テスト・JAR 作りを mvn コマンド 1 つで行います。\n\n");
        if (pom == null) return;
        sb.append("■ プロジェクトの座標\n");
        sb.append("・groupId ").append(pom.groupId).append(" … 作った組織・人の名前（逆ドメイン名にすることが多い）\n");
        sb.append("・artifactId ").append(pom.artifactId).append(" … このプロジェクトの名前（フォルダー名にもなる）\n");
        sb.append("・version ").append(pom.version).append(" … 版\n");
        sb.append("・packaging ").append(pom.packaging).append(" … できあがるものの形（jar）\n\n");
        if (!pom.properties.isEmpty()) {
            sb.append("■ properties（設定値）\n");
            for (var e : pom.properties.entrySet()) {
                if (e.getKey().startsWith("project.") && !e.getKey().equals("project.build.sourceEncoding")) continue;
                sb.append("・").append(e.getKey()).append(" = ").append(e.getValue()).append("　… ").append(describeProperty(e.getKey())).append('\n');
            }
            sb.append('\n');
        }
        if (!pom.dependencies.isEmpty()) {
            sb.append("■ dependencies（依存ライブラリ）\n");
            for (var d : pom.dependencies) {
                sb.append("・").append(d.gav()).append("（scope: ").append(d.scope).append(d.type.equals("jar") ? "" : "、type: " + d.type).append("）");
                if (!d.purpose.isEmpty()) sb.append("　… ").append(d.purpose);
                var latest = ctx.catalog.maven(d.coordinates());
                if (latest != null) sb.append("\n　　→ 公式（Maven Central）: ").append(latest.description);
                sb.append('\n');
            }
            sb.append('\n');
        }
        if (!pom.plugins.isEmpty()) {
            sb.append("■ build / plugins（ビルドのしかた）\n");
            for (var p : pom.plugins) {
                sb.append("・").append(p).append("　… ").append(sourcetutor.core.analysis.PomParser.pluginPurposeOf(p.artifactId));
                if (!p.goals.isEmpty()) sb.append("（ゴール: ").append(String.join(", ", p.goals)).append("）");
                for (var e : p.notableConfig.entrySet()) sb.append("\n　　").append(e.getKey()).append(" = ").append(e.getValue());
                var latest = ctx.catalog.maven(p.coordinates());
                if (latest != null) sb.append("\n　　→ 公式（Maven Central）: ").append(latest.description);
                sb.append('\n');
            }
            sb.append('\n');
        }
    }

    static String describeProperty(String key) {
        return switch (key) {
            case "maven.compiler.release" -> "どの版の Java としてコンパイルするか（JDK はこの版以上が要る）";
            case "maven.compiler.source", "maven.compiler.target" -> "コンパイルする Java の版（古い書き方。release の方がよい）";
            case "project.build.sourceEncoding" -> "ソースの文字コード（日本語のコメントがあるので UTF-8 にする）";
            default -> key.endsWith(".version") ? "版の番号をまとめて書いておく変数（${" + key + "} で使う）" : "設定値";
        };
    }

    private void explainProperties(StringBuilder sb, SourceFileRecord file) {
        sb.append("■ このファイルの役割\n").append(file.relativePath).append(" は「キー=値」を 1 行ずつ書く設定ファイル（.properties）です。");
        if (file.relativePath.contains("src/main/resources/")) sb.append(" src/main/resources に置いたので、JAR の中に入ります。");
        sb.append("\n\n");
        if (file.content == null) return;
        var keys = new ArrayList<String>();
        for (var line : file.content.split("\\R")) {
            var t = line.strip();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue;
            int eq = t.indexOf('=');
            if (eq > 0) keys.add(t.substring(0, eq).strip());
        }
        if (!keys.isEmpty()) sb.append("■ 書かれているキー\n・").append(String.join("\n・", limit(keys, 40))).append("\n\n");
    }

    private void explainScript(StringBuilder sb, SourceFileRecord file) {
        sb.append("■ このファイルの役割\n").append(file.relativePath).append(" は ").append(file.language.label()).append(" のスクリプトです。");
        BuildScriptInfo info = null;
        for (var b : ctx.analysis.buildScripts) if (b.path.equals(file.relativePath)) info = b;
        if (info == null) {
            sb.append(" アプリの動作には必須ではない補助の道具です。\n");
            return;
        }
        sb.append(" mvn でビルドし").append(info.usesJpackage ? "、jpackage で EXE にまとめ" : "").append(info.createsShortcut ? "、ショートカットまで作り" : "").append("ます。\n\n");
        if (!info.mavenGoals.isEmpty()) sb.append("■ mvn に渡しているもの\n・").append(String.join(" ", info.mavenGoals)).append("\n\n");
        if (info.usesJpackage) {
            sb.append("■ jpackage の指定\n");
            if (info.jpackageType != null) sb.append("・--type ").append(info.jpackageType).append("　… ").append(describeJpackageType(info.jpackageType)).append('\n');
            if (info.appName != null) sb.append("・--name ").append(info.appName).append("　… EXE とフォルダーの名前\n");
            if (info.mainJar != null) sb.append("・--main-jar ").append(info.mainJar).append("　… 起動する JAR\n");
            if (info.mainClass != null) sb.append("・--main-class ").append(info.mainClass).append("　… main を持つクラス\n");
            if (info.icon != null) sb.append("・--icon ").append(info.icon).append("　… EXE のアイコン\n");
            if (!info.addModules.isEmpty()) {
                sb.append("・--add-modules（").append(info.addModules.size()).append(" 個）… 実行環境に入れるモジュール。")
                        .append("jdk.localedata（日本語の曜日・書式）や jdk.charsets（Shift_JIS）は既定では入らないので、明示する。\n");
            }
            for (var o : info.javaOptions) sb.append("・--java-options ").append(o).append("　… ").append(describeJavaOption(o)).append('\n');
            sb.append('\n');
        }
    }

    static String describeJpackageType(String type) {
        return switch (type) {
            case "app-image" -> "インストーラーを作らず、EXE と実行環境が入ったフォルダーを作る（そのままコピーして使える）";
            case "exe" -> "EXE 形式のインストーラーを作る（WiX Toolset が要る）";
            case "msi" -> "MSI 形式のインストーラーを作る（WiX Toolset が要る）";
            default -> "作るものの形";
        };
    }

    static String describeJavaOption(String option) {
        if (option.startsWith("--enable-native-access")) return "DLL（ネイティブのコード）を読み込むことを許可する（JDK 24 以降の警告を消す）";
        if (option.startsWith("-Djava.library.path")) return "DLL を探す場所（$APPDIR は EXE の app フォルダー）";
        if (option.startsWith("-Dfile.encoding")) return "ファイルの既定の文字コード";
        if (option.startsWith("-Dsun.java2d.uiScale")) return "Windows の表示倍率（125% など）に合わせて画面を拡大する";
        return "起動時に Java へ渡すオプション";
    }

    private void explainMarkdown(StringBuilder sb, SourceFileRecord file) {
        sb.append("■ このファイルの役割\n").append(file.relativePath).append(" は Markdown で書いた説明書きです。VS Code で Ctrl+Shift+V を押すと、見た目どおりに表示できます。\n\n");
        if (file.content == null) return;
        var heads = new ArrayList<String>();
        for (var line : file.content.split("\\R")) if (line.startsWith("#")) heads.add(line.strip());
        if (!heads.isEmpty()) sb.append("■ 見出し\n").append(String.join("\n", limit(heads, 30))).append("\n\n");
    }

    private void explainGeneric(StringBuilder sb, SourceFileRecord file) {
        sb.append("■ このファイルの役割\n").append(file.relativePath).append(" は ").append(file.role.description()).append("です。内容をそのまま保存してください。\n");
        if (file.language == LanguageKind.GIT) {
            sb.append("Git に入れない（無視する）ファイルやフォルダーを 1 行ずつ書きます。target/ のようにビルドで作られるものを書いておきます。\n");
        }
    }

    private static List<String> limit(List<String> list, int max) {
        if (list.size() <= max) return list;
        var cut = new ArrayList<>(list.subList(0, max));
        cut.add("ほか " + (list.size() - max) + " 件");
        return cut;
    }
}
