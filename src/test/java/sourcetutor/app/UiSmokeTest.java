package sourcetutor.app;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sourcetutor.TestDb;
import sourcetutor.app.forms.BulkRegisterDialog;
import sourcetutor.app.forms.ResetDatabaseDialog;
import sourcetutor.core.services.AppServices;

import javax.swing.AbstractButton;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 画面を実際に組み立てて、タブ・帯・押せないボタンの理由を確かめる（表示はしない）。 */
class UiSmokeTest {
    private static AppServices app;
    private static MainFrame frame;

    @BeforeAll
    static void build() throws Exception {
        app = TestDb.recreate();
        SwingUtilities.invokeAndWait(() -> {
            UiTheme.install();
            frame = new MainFrame(app);
        });
    }

    @AfterAll
    static void close() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.dispose());
    }

    private static List<Component> all(Container c) {
        var list = new ArrayList<Component>();
        for (var child : c.getComponents()) {
            list.add(child);
            if (child instanceof Container cc) list.addAll(all(cc));
        }
        return list;
    }

    private static AbstractButton button(Container c, String text) {
        return all(c).stream().filter(x -> x instanceof AbstractButton b && text.equals(b.getText())).map(x -> (AbstractButton) x)
                .findFirst().orElseThrow(() -> new AssertionError("ボタンが無い: " + text));
    }

    private static boolean hasText(Container c, String part) {
        return all(c).stream().anyMatch(x -> x instanceof JTextArea t && t.getText().contains(part)
                || x instanceof javax.swing.JLabel l && l.getText() != null && l.getText().contains(part));
    }

    @Test
    void sevenTabsInOrder() {
        assertEquals(7, frame.tabs().getTabCount());
        assertEquals("① ソース登録", frame.tabs().getTitleAt(0));
        assertEquals("⑦ 定義の更新", frame.tabs().getTitleAt(6));
    }

    @Test
    void definitionBarIsAlwaysVisible() {
        assertTrue(hasText(frame.getContentPane(), "いまの定義: 語・API 0 件"));
        assertTrue(hasText(frame.getContentPane(), "まだ取得していません"));
        button(frame.getContentPane(), "⑦ 最新の仕様を公式から取り込む");
    }

    @Test
    void registerNeedsScanFirst() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.showTab(AppState.Tab.REGISTER));
        var view = frame.view(AppState.Tab.REGISTER);
        assertFalse(button(view, "データベースへ登録").isEnabled());
        assertTrue(hasText(view, "先に［読み込んで解析］を押すと押せるようになります"));
        assertFalse(button(view, "選んだプロジェクトの手順書を作る（④へ）").isEnabled());
    }

    @Test
    void generateNeedsAProject() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.showTab(AppState.Tab.GENERATE));
        var view = frame.view(AppState.Tab.GENERATE);
        assertFalse(button(view, "手順書を生成する").isEnabled());
        assertTrue(hasText(view, "① でプロジェクトを登録すると押せるようになります"));
        assertFalse(button(view, "⑤ 手順書を読む へ進む").isEnabled());
    }

    @Test
    void exportExplainsWhenNothingExists() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.showTab(AppState.Tab.EXPORT));
        var view = frame.view(AppState.Tab.EXPORT);
        assertFalse(button(view, "書き出す").isEnabled());
        assertTrue(hasText(view, "まだ手順書がありません。④ で生成してください。"));
    }

    @Test
    void definitionsApplyNeedsStepOne() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.showTab(AppState.Tab.DEFINITIONS));
        var view = frame.view(AppState.Tab.DEFINITIONS);
        assertFalse(button(view, "差分を反映する").isEnabled());
        assertTrue(hasText(view, "まず STEP 1 を実行してください"));
        assertTrue(button(view, "公式から取得して差分を見る").isEnabled());
    }

    @Test
    void dialogsCanBeBuilt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var bulk = new BulkRegisterDialog(frame, app, true);
            assertFalse(button(bulk.getContentPane(), "選んだ候補を登録する").isEnabled());
            bulk.dispose();
            var reset = new ResetDatabaseDialog(frame, app);
            assertFalse(button(reset.getContentPane(), "すべて消して初期状態に戻す").isEnabled());
            reset.dispose();
        });
    }

    @Test
    void iconsAndFonts() {
        assertEquals(7, AppIcon.images().size());
        assertTrue(UiTheme.BASE.getSize2D() > 12f, "pt × 96/72 で作る");
        assertFalse(UiTheme.monoFamily().equals("Consolas"), "等幅は日本語を持つフォントにする");
    }
}
