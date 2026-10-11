package sourcetutor.core.models;

import java.util.List;

/**
 * ソースの中で見つける Java の書き方。
 *
 * {@link #jepTitles} は OpenJDK の JEP の題名（英語）。⑦ で取り込んだ JEP 一覧の題名と突き合わせ、
 * 「この書き方は JDK xx の JEP nnn で正式化された」を手順書に添える。
 * {@link #builtinSince} は公式を取り込む前でも pom.xml の release と比べられるようにする控えの値で、
 * 手順書の「正式化した版」には使わない（公式から取れたものだけを載せる）。
 */
public enum JavaFeature {
    RECORD("record（レコード）",
            "値をまとめて持つだけのクラスを 1 行で宣言する書き方。項目・コンストラクター・equals・toString が自動で作られる。",
            16, "Records"),
    SEALED("sealed / permits（継承先の限定）",
            "このクラスを継承してよいクラスを permits に書いたものだけに限る書き方。",
            17, "Sealed Classes"),
    TEXT_BLOCK("テキストブロック（\"\"\" で囲む文字列）",
            "改行を含む長い文字列（SQL など）を、そのままの見た目で書ける文字列の書き方。",
            15, "Text Blocks"),
    SWITCH_EXPRESSION("switch 式（case X -> 値）",
            "switch を「値を返す式」として書く書き方。-> の右に結果を書き、break の書き忘れが起きない。",
            14, "Switch Expressions"),
    YIELD("yield（switch 式から値を返す）",
            "switch 式の case の中で、ブロック { } を書いたときに結果の値を返すキーワード。",
            14, "Switch Expressions"),
    VAR("var（ローカル変数の型推論）",
            "右辺から型が分かるときに、変数の型名を書かずに var と書ける書き方。",
            10, "Local-Variable Type Inference"),
    PATTERN_INSTANCEOF("instanceof のパターン（x instanceof Foo f）",
            "型を調べると同時に、その型の変数 f に入れる書き方。キャストを書かなくてよい。",
            16, "Pattern Matching for instanceof"),
    RECORD_PATTERN("レコードのパターン（instanceof Point(int x, int y)）",
            "record を項目ごとに分解して取り出す書き方。",
            21, "Record Patterns"),
    SWITCH_PATTERN("switch のパターン（case Foo f ->）",
            "switch の case に型を書き、型ごとに処理を分ける書き方。",
            21, "Pattern Matching for switch"),
    UNNAMED_VARIABLE("名前なし変数（_）",
            "使わない変数を _ と書いて「使わない」ことをはっきりさせる書き方。",
            22, "Unnamed Variables & Patterns"),
    MODULE_IMPORT("モジュールの import（import module java.base;）",
            "モジュールが公開しているパッケージをまとめて import する書き方。",
            25, "Module Import Declarations"),
    COMPACT_SOURCE("クラスを書かない main（コンパクトなソースファイル）",
            "クラス宣言を省いて void main() だけを書ける、小さなプログラム向けの書き方。",
            25, "Compact Source Files and Instance Main Methods"),
    MARKDOWN_DOC("Markdown のドキュメントコメント（///）",
            "/// で始まる行に Markdown で説明を書くドキュメントコメント。",
            23, "Markdown Documentation Comments"),
    LAMBDA("ラムダ式（(x) -> 処理）",
            "処理そのものを値として渡す短い書き方。ボタンを押したときの処理などに使う。",
            8),
    METHOD_REFERENCE("メソッド参照（Foo::bar）",
            "既にあるメソッドを、ラムダ式の代わりに名前だけで渡す書き方。",
            8),
    GENERICS("ジェネリクス（List<String>）",
            "入れ物に入る型を < > で指定する書き方。取り出すときにキャストが要らない。",
            5),
    DIAMOND("ダイヤモンド演算子（new ArrayList<>()）",
            "右辺の < > の中を省略して、左辺から型を推論させる書き方。",
            7),
    ANNOTATION_USE("アノテーション（@Override など）",
            "コンパイラーや道具に向けた印。@Override は「親のメソッドを上書きしている」ことを確かめさせる。",
            5),
    TRY_WITH_RESOURCES("try-with-resources（try (var x = ...) { }）",
            "使い終わった接続やファイルを、ブロックを抜けるときに自動で閉じる書き方。",
            7),
    MULTI_CATCH("複数例外の catch（catch (A | B e)）",
            "複数の種類の例外を 1 つの catch でまとめて受ける書き方。",
            7),
    ENHANCED_FOR("拡張 for 文（for (var x : list)）",
            "一覧の要素を先頭から順に 1 つずつ取り出して繰り返す書き方。",
            5),
    STREAM("Stream API（list.stream().filter(...)）",
            "一覧の絞り込み・変換・集計を、メソッドをつなげて書く書き方。",
            8),
    OPTIONAL("Optional（値が無いかもしれないことを表す型）",
            "null の代わりに「値が無い」ことを型で表す入れ物。",
            8),
    ANONYMOUS_CLASS("匿名クラス（new Foo() { ... }）",
            "その場でクラスを継承・実装して、1 回だけ使うオブジェクトを作る書き方。",
            1),
    NESTED_TYPE("入れ子の型（クラスの中のクラス）",
            "クラスの中に別のクラスや record を宣言する書き方。そのクラスと一緒に使う小さな型をまとめられる。",
            1),
    DEFAULT_METHOD("インターフェイスの default メソッド",
            "インターフェイスに、実装を持ったメソッドを書く書き方。",
            8),
    VARARGS("可変長引数（String... args）",
            "同じ型の引数をいくつでも渡せる書き方。メソッドの中では配列として扱う。",
            5),
    STATIC_IMPORT("static import（import static ...）",
            "別のクラスの static メソッドや定数を、クラス名を付けずに呼べるようにする宣言。",
            5),
    ENUM_DECL("enum（列挙型）",
            "決まった選択肢に名前を付けた型。数値や文字列で書くより取り違えを防げる。",
            5),
    INTERFACE_DECL("interface（インターフェイス）",
            "「このメソッドを持つこと」という約束だけを書いた型。実装はクラス側に書く。",
            1),
    EXCEPTION_HANDLING("例外処理（try / catch / throw）",
            "失敗したときに処理を中断して、呼び出し元で受け止める仕組み。",
            1),
    SYNCHRONIZED("synchronized（排他制御）",
            "複数のスレッドが同時に同じデータを書き換えないように、1 つずつ順番に実行させる印。",
            1),
    SWING_WORKER("SwingWorker（画面を固めない裏の処理）",
            "時間のかかる処理を別スレッドで動かし、終わったら画面へ結果を戻す Swing の仕組み。",
            6),
    HTTP_CLIENT("HttpClient（HTTP 通信）",
            "Web から文書や API の結果を取ってくる、Java 標準の HTTP の道具。",
            11, "HTTP Client", "HTTP Client (Standard)"),
    SEQUENCED_COLLECTION("順序付きコレクションのメソッド（getFirst / getLast / reversed）",
            "一覧の最初・最後の要素を取り出したり、逆順にしたりする共通のメソッド。",
            21, "Sequenced Collections"),
    VIRTUAL_THREAD("仮想スレッド（Thread.ofVirtual）",
            "大量の同時処理を軽く動かせるスレッド。",
            21, "Virtual Threads"),
    STREAM_GATHERER("Stream の gather（Gatherers）",
            "Stream に独自の中間処理（まとめる・区切るなど）を差し込む仕組み。",
            24, "Stream Gatherers"),
    FOREIGN_MEMORY("外部関数・メモリ API（java.lang.foreign）",
            "Java の外の関数（C の DLL など）やメモリを直接扱う API。",
            22, "Foreign Function & Memory API"),
    STRING_FORMATTED("文字列の formatted / strip / isBlank / repeat",
            "文字列の書式付け・前後の空白の除去・空かどうかの判定などの便利なメソッド。",
            11);

    private final String term;
    private final String description;
    private final int builtinSince;
    private final List<String> jepTitles;

    JavaFeature(String term, String description, int builtinSince, String... jepTitles) {
        this.term = term;
        this.description = description;
        this.builtinSince = builtinSince;
        this.jepTitles = List.of(jepTitles);
    }

    /** 手順書に出す名前。 */
    public String term() { return term; }

    /** 初心者向けの説明。 */
    public String description() { return description; }

    /** 控えの値（公式を取り込む前に pom.xml の release と比べる用）。 */
    public int builtinSince() { return builtinSince; }

    /** 対応する JEP の題名（正式化したときのもの）。 */
    public List<String> jepTitles() { return jepTitles; }

    /** JEP と結びつけられる機能か。 */
    public boolean hasJep() { return !jepTitles.isEmpty(); }
}
