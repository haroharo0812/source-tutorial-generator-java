package sourcetutor.core.models;

/**
 * 教える順番を決めるための層。宣言の順が「先に作る順」。
 *
 * 手順書の章はこの層ごとに切る。Swing のアプリは
 * 「共通の道具 → データの型 → DB 接続 → 業務ロジック → メニュー構成 → 画面の土台 → 画面部品 → 画面 → 起動」
 * の順に作ると、どの手順でも「使う側より使われる側が先にある」状態を保ちやすい。
 */
public enum CodeLayer {
    PROJECT_FILE("プロジェクト定義", "Maven のプロジェクト定義",
            "pom.xml はプロジェクトの設計図。依存ライブラリと Java の版、ビルドのしかたを決める。"),
    CONFIGURATION("設定・リソース", "設定ファイルとリソース",
            "プログラムが読む設定値や画像。src/main/resources に置いたものは JAR の中に入る。"),
    DATABASE("データベース", "データベースのスクリプト",
            "テーブルを作る SQL。アプリを動かす前に SQL Server で実行しておく。"),
    UTILITY("共通の道具", "共通の道具（書式・計算などのユーティリティ）",
            "どこからでも呼ばれる小さな道具（書式・計算）。業務の知識を持たず、データの型からも使われるので最初に作る。"),
    MODEL("データの型", "データの型（モデル）",
            "画面と DB の間で受け渡すデータの形。ほかの多くの層から使われるので早めに作る。"),
    OTHER("その他のクラス", "その他のクラス",
            "役割を名前やパッケージから判定できなかったクラス。共通の道具である可能性が高いので早めに作る。"),
    DATA_ACCESS("DB 接続", "データベース接続（JDBC）",
            "接続文字列・SQL の実行・トランザクションを受け持つ層。業務ロジックはここを通して DB を読み書きする。"),
    REPOSITORY("リポジトリ", "リポジトリ（テーブルごとの読み書き）",
            "テーブル単位の読み書きをまとめた層。SQL はここに閉じ込める。"),
    SERVICE("業務ロジック", "業務ロジック（サービス）",
            "業務の手順と計算。画面から呼ばれ、DB 接続の層を使う。"),
    NAVIGATION("メニュー構成", "メニュー構成（ナビゲーション）",
            "どの画面をどのメニューから開くかを表すデータ。画面より先に作る。"),
    UI_FOUNDATION("画面の土台", "画面の土台（Swing の部品を包む共通部品）",
            "ボタン・表・入力欄などを使いやすく包んだ土台。個々の画面はこの土台の上に作る。"),
    UI_SUPPORT("画面共通", "画面共通の部品と道具",
            "色・フォント・自作部品・印刷など、複数の画面から使う部品。"),
    UI_FORM("画面", "画面（ウィンドウ・ダイアログ）",
            "利用者が操作する画面。ここまでに作った型をすべて組み合わせる。"),
    ENTRY_POINT("起動", "起動クラス（main）",
            "アプリの入口。最後に作ると、ここまでの部品がすべてそろった状態で実行できる。"),
    TEST("テスト", "テスト（JUnit）",
            "作ったクラスが正しく動くかを確かめるコード。src/test/java に置き、mvn test で実行する。"),
    BUILD_SCRIPT("ビルドスクリプト", "ビルド・配布のスクリプト",
            "mvn と jpackage を順に呼んで EXE を作り、配置するスクリプト。"),
    SCRIPT("補助スクリプト", "補助スクリプト",
            "開発や検証を助けるスクリプト。アプリの動作には必須ではない。"),
    DOCUMENT("ドキュメント", "ドキュメント",
            "使い方や設計の説明書き。");

    private final String shortName;
    private final String chapterTitle;
    private final String goal;

    CodeLayer(String shortName, String chapterTitle, String goal) {
        this.shortName = shortName;
        this.chapterTitle = chapterTitle;
        this.goal = goal;
    }

    public String shortName() { return shortName; }

    public String chapterTitle() { return chapterTitle; }

    public String goal() { return goal; }

    public static CodeLayer parse(String value) {
        if (value == null) return OTHER;
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            return OTHER;
        }
    }
}
