package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.UiTheme;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialStep;
import sourcetutor.core.models.TutorialSummary;
import sourcetutor.core.services.AppServices;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** ⑤ 手順書を読む: 章と手順の木から 1 手順ずつ表示する。前後への移動と全文検索。 */
public final class ReaderView extends ViewBase {
    private static final Pattern URL = Pattern.compile("https?://[^\\s、。）)\"'<>]+");

    private final JComboBox<TutorialSummary> tutorials = new JComboBox<>();
    private final JTree tree = new JTree(new DefaultMutableTreeNode("（手順書を選んでください）"));
    private final JEditorPane pane = new JEditorPane();
    private final JButton prev = UiTheme.button("◀ 前の手順");
    private final JButton next = UiTheme.button("次の手順 ▶");
    private final JTextField search = new JTextField(16);
    private final JButton find = UiTheme.button("次を検索");
    private final JLabel position = UiTheme.subLabel(" ");
    private TutorialDocument doc;
    private int index = -1;
    private boolean loading;

    public ReaderView(AppServices services, AppState state) {
        super(services, state);
        tutorials.setFont(UiTheme.BASE);
        content.add(UiTheme.row(UiTheme.label("手順書"), tutorials, prev, next, UiTheme.label("検索"), search, find, position), BorderLayout.NORTH);
        pane.setEditable(false);
        pane.setContentType("text/html");
        var kit = new HTMLEditorKit();
        var css = kit.getStyleSheet();
        css.addRule("body{font-family:'" + UiTheme.BASE.getFamily() + "';font-size:" + Math.round(UiTheme.BASE.getSize2D()) + "pt;margin:8px;}");
        css.addRule("h2{font-size:" + Math.round(UiTheme.BASE.getSize2D() * 1.35) + "pt;color:#14425f;margin:4px 0;}");
        css.addRule("h3{font-size:" + Math.round(UiTheme.BASE.getSize2D() * 1.05) + "pt;color:#1f5f8b;margin:10px 0 2px 0;}");
        css.addRule("pre{font-family:'" + UiTheme.monoFamily() + "';font-size:" + Math.round(UiTheme.MONO.getSize2D() * 0.9) + "pt;background:#f6f8fa;padding:6px;}");
        css.addRule(".goal{color:#14425f;}");
        css.addRule(".gen{background:#fff8e1;color:#8a6d1f;padding:4px;}");
        pane.setEditorKit(kit);
        pane.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) {
                try {
                    Desktop.getDesktop().browse(URI.create(e.getURL().toString()));
                } catch (Exception ex) {
                    state.status("リンクを開けませんでした: " + ex.getMessage());
                }
            }
        });
        tree.setFont(UiTheme.BASE);
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, UiTheme.section("章と手順", UiTheme.scroll(tree)), UiTheme.section(null, UiTheme.scroll(pane)));
        split.setResizeWeight(0.3);
        split.setBorder(null);
        content.add(split, BorderLayout.CENTER);
        setNextStep("読み終えたら、⑥ でファイル（Markdown / HTML / テキスト）に書き出します。",
                goButton("⑥ 書き出し（ファイルを作る）へ進む", AppState.Tab.EXPORT), goButton("④ へ戻る", AppState.Tab.GENERATE));

        tutorials.addActionListener(e -> { if (!loading) loadSelected(); });
        tree.addTreeSelectionListener(e -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null && node.getUserObject() instanceof StepNode sn) show(sn.index);
        });
        prev.addActionListener(e -> select(index - 1));
        next.addActionListener(e -> select(index + 1));
        find.addActionListener(e -> findNext());
        search.addActionListener(e -> findNext());
    }

    @Override
    public void onNavigatedTo() {
        loading = true;
        try {
            var model = new DefaultComboBoxModel<TutorialSummary>();
            TutorialSummary selected = null;
            for (var t : services.tutorials.list(null)) {
                model.addElement(t);
                if (state.tutorialId() != null && t.tutorialId() == state.tutorialId()) selected = t;
            }
            if (selected == null && model.getSize() > 0) selected = model.getElementAt(0);
            model.setSelectedItem(selected);
            tutorials.setModel(model);
        } catch (Exception ex) {
            state.status("手順書の一覧を読めませんでした: " + ex.getMessage());
        } finally {
            loading = false;
        }
        var t = (TutorialSummary) tutorials.getSelectedItem();
        if (t == null) {
            doc = null;
            tree.setModel(new DefaultTreeModel(new DefaultMutableTreeNode("（まだ手順書がありません。④ で作ってください）")));
            pane.setText("<html><body><p>まだ手順書がありません。④ 手順書を作る で生成してください。</p></body></html>");
            return;
        }
        if (doc == null || doc.tutorialId != t.tutorialId()) loadSelected();
    }

    private void loadSelected() {
        var t = (TutorialSummary) tutorials.getSelectedItem();
        if (t == null) return;
        try {
            doc = services.tutorials.load(t.tutorialId());
            state.selectTutorial(t.tutorialId());
            var root = new DefaultMutableTreeNode(doc.title);
            DefaultMutableTreeNode chapter = null;
            int current = -1;
            for (int i = 0; i < doc.steps.size(); i++) {
                var s = doc.steps.get(i);
                if (s.chapterNo != current) {
                    current = s.chapterNo;
                    chapter = new DefaultMutableTreeNode("第 " + s.chapterNo + " 章　" + s.chapterTitle);
                    root.add(chapter);
                }
                chapter.add(new DefaultMutableTreeNode(new StepNode(i, s)));
            }
            tree.setModel(new DefaultTreeModel(root));
            tree.expandRow(0);
            select(0);
        } catch (Exception ex) {
            showError("手順書を読めませんでした", ex);
        }
    }

    /** n 番目（0 から）の手順を選ぶ。 */
    public void select(int i) {
        if (doc == null || doc.steps.isEmpty()) return;
        int target = Math.max(0, Math.min(doc.steps.size() - 1, i));
        var root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        for (int c = 0; c < root.getChildCount(); c++) {
            var ch = (DefaultMutableTreeNode) root.getChildAt(c);
            for (int k = 0; k < ch.getChildCount(); k++) {
                var leaf = (DefaultMutableTreeNode) ch.getChildAt(k);
                if (leaf.getUserObject() instanceof StepNode sn && sn.index == target) {
                    var path = new TreePath(leaf.getPath());
                    tree.setSelectionPath(path);
                    tree.scrollPathToVisible(path);
                    return;
                }
            }
        }
    }

    private void show(int i) {
        index = i;
        var s = doc.steps.get(i);
        pane.setText(render(s));
        pane.setCaretPosition(0);
        prev.setEnabled(i > 0);
        next.setEnabled(i < doc.steps.size() - 1);
        position.setText((i + 1) + " / " + doc.steps.size());
    }

    private void findNext() {
        if (doc == null) return;
        var word = search.getText().strip().toLowerCase(Locale.ROOT);
        if (word.isEmpty()) return;
        for (int k = 1; k <= doc.steps.size(); k++) {
            int i = (index + k) % doc.steps.size();
            var s = doc.steps.get(i);
            var text = (s.title + "\n" + s.body + "\n" + s.explanation + "\n" + s.codeBlock + "\n" + String.join("\n", s.operations)).toLowerCase(Locale.ROOT);
            if (text.contains(word)) {
                select(i);
                return;
            }
        }
        state.status("「" + search.getText() + "」は見つかりませんでした。");
    }

    static String render(TutorialStep s) {
        var sb = new StringBuilder("<html><body>");
        sb.append("<h2>").append(esc(s.stepLabel)).append("　").append(esc(s.title)).append("</h2>");
        sb.append("<p>第 ").append(s.chapterNo).append(" 章　").append(esc(s.chapterTitle)).append("　／　").append(esc(s.kind.label())).append("</p>");
        if (s.generated) sb.append("<p class='gen'>自動生成／手で作らない</p>");
        if (s.goal != null) sb.append("<p class='goal'><b>ねらい</b>　").append(link(s.goal)).append("</p>");
        if (s.body != null && !s.body.isBlank()) sb.append("<p>").append(link(s.body).replace("\n", "<br>")).append("</p>");
        if (!s.operations.isEmpty()) {
            sb.append("<h3>").append(esc(s.operationsTitle)).append("</h3><ol>");
            for (var op : s.operations) sb.append("<li>").append(link(op)).append("</li>");
            sb.append("</ol>");
        }
        if (s.codeBlock != null && !s.codeBlock.isEmpty()) {
            sb.append("<h3>入力するコード</h3><pre>").append(esc(s.codeBlock)).append("</pre>");
        }
        if (s.explanation != null && !s.explanation.isBlank()) sb.append("<h3>コードの解説</h3><p>").append(link(s.explanation).replace("\n", "<br>")).append("</p>");
        if (!s.checkPoints.isEmpty()) {
            sb.append("<h3>確認</h3><ul>");
            for (var c : s.checkPoints) sb.append("<li>").append(link(c)).append("</li>");
            sb.append("</ul>");
        }
        if (!s.pitfalls.isEmpty()) {
            sb.append("<h3>つまずきやすい点</h3><ul>");
            for (var p : s.pitfalls) sb.append("<li>").append(link(p)).append("</li>");
            sb.append("</ul>");
        }
        return sb.append("</body></html>").toString();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String link(String s) {
        var e = esc(s);
        var m = URL.matcher(e);
        var sb = new StringBuilder();
        while (m.find()) m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("<a href=\"" + m.group() + "\">" + m.group() + "</a>"));
        m.appendTail(sb);
        return sb.toString();
    }

    /** 木に出す手順。 */
    private record StepNode(int index, TutorialStep step) {
        @Override
        public String toString() {
            return step.stepLabel + "　" + step.title;
        }
    }
}
