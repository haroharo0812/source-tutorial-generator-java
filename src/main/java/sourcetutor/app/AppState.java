package sourcetutor.app;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 画面どうしで共有する状態（選んだプロジェクト・手順書）と、画面の移動の依頼。
 * 画面どうしは直接つながず、ここを経由する（どのタブからでも同じ書き方で移動できるように）。
 */
public final class AppState {

    /** タブ。 */
    public enum Tab {
        REGISTER("① ソース登録"),
        BROWSE("② ソース閲覧"),
        ANALYSIS("③ 解析結果"),
        GENERATE("④ 手順書を作る"),
        READ("⑤ 手順書を読む"),
        EXPORT("⑥ 書き出し"),
        DEFINITIONS("⑦ 定義の更新");

        private final String title;

        Tab(String title) {
            this.title = title;
        }

        public String title() { return title; }
    }

    private Integer projectId;
    private Integer tutorialId;
    private final List<Consumer<Tab>> tabListeners = new ArrayList<>();
    private final List<Runnable> dataListeners = new ArrayList<>();
    private final List<Runnable> definitionListeners = new ArrayList<>();
    private final List<Consumer<String>> statusListeners = new ArrayList<>();

    public Integer projectId() {
        return projectId;
    }

    public void selectProject(Integer id) {
        projectId = id;
    }

    public Integer tutorialId() {
        return tutorialId;
    }

    public void selectTutorial(Integer id) {
        tutorialId = id;
    }

    /** そのタブへ移動してほしい。 */
    public void requestTab(Tab tab) {
        for (var l : tabListeners) l.accept(tab);
    }

    public void onTabRequested(Consumer<Tab> listener) {
        tabListeners.add(listener);
    }

    /** 登録・生成・削除でデータが変わった。 */
    public void notifyDataChanged() {
        for (var l : dataListeners) l.run();
    }

    public void onDataChanged(Runnable listener) {
        dataListeners.add(listener);
    }

    /** ⑦ で定義を反映した（画面の上の帯を書き直す）。 */
    public void notifyDefinitionsChanged() {
        for (var l : definitionListeners) l.run();
    }

    public void onDefinitionsChanged(Runnable listener) {
        definitionListeners.add(listener);
    }

    /** 画面の下のステータスバーに出す。 */
    public void status(String message) {
        for (var l : statusListeners) l.accept(message);
    }

    public void onStatus(Consumer<String> listener) {
        statusListeners.add(listener);
    }
}
