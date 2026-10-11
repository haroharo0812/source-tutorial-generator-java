package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.CodeViewer;
import sourcetutor.core.models.CodeElement;
import sourcetutor.core.models.CodeLayer;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.services.AppServices;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** ② ソース閲覧: 登録したファイルを作る順に並べ、本文と構造（クラス・メソッド）を見る。 */
public final class SourceBrowserView extends ViewBase {
    private final ProjectPicker picker;
    private final JTextField filter = new JTextField(18);
    private final JComboBox<String> layerFilter = new JComboBox<>();
    private final ListTableModel<SourceFileRecord> model = new ListTableModel<>(
            Column.number("順", 46, f -> f.teachOrder),
            Column.text("パス", 330, f -> f.relativePath),
            Column.text("層", 110, f -> f.layer.shortName()),
            Column.number("行数", 60, f -> f.lineCount));
    private final JTable table = model.createTable();
    private final CodeViewer viewer = new CodeViewer();
    private final JTree tree = new JTree(new DefaultMutableTreeNode("（ファイルを選んでください）"));
    private final JLabel fileInfo = UiTheme.subLabel(" ");
    private List<SourceFileRecord> all = new ArrayList<>();

    public SourceBrowserView(AppServices services, AppState state) {
        super(services, state);
        picker = new ProjectPicker(services, state, p -> loadFiles());
        layerFilter.addItem("（すべての層）");
        for (var l : CodeLayer.values()) layerFilter.addItem(l.shortName());
        var top = UiTheme.row(UiTheme.label("プロジェクト"), picker, UiTheme.label("絞り込み"), filter, UiTheme.label("層"), layerFilter);
        content.add(top, BorderLayout.NORTH);

        tree.setFont(UiTheme.BASE);
        tree.setRootVisible(true);
        var right = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, UiTheme.section("本文", viewer), UiTheme.section("構造（クリックでその行へ）", UiTheme.scroll(tree)));
        right.setResizeWeight(0.72);
        right.setBorder(null);
        var left = new JPanel(new BorderLayout(0, 4));
        left.setOpaque(false);
        left.add(UiTheme.scroll(table), BorderLayout.CENTER);
        left.add(fileInfo, BorderLayout.SOUTH);
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, UiTheme.section("ファイル（作る順）", left), right);
        split.setResizeWeight(0.36);
        split.setBorder(null);
        content.add(split, BorderLayout.CENTER);
        setNextStep("ソースを確かめたら、④ で手順書を作ります。", goButton("④ 手順書を作る へ進む", AppState.Tab.GENERATE));

        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) showSelected(); });
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        layerFilter.addActionListener(e -> applyFilter());
        tree.addTreeSelectionListener(e -> {
            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null && node.getUserObject() instanceof ElementNode en) viewer.showLine(en.element.startLine);
        });
    }

    @Override
    public void onNavigatedTo() {
        picker.reload();
        loadFiles();
    }

    private void loadFiles() {
        var id = state.projectId();
        if (id == null) {
            all = new ArrayList<>();
            applyFilter();
            return;
        }
        try {
            all = services.projects.getFiles(id, false);
            applyFilter();
            if (model.getRowCount() > 0) table.getSelectionModel().setSelectionInterval(0, 0);
        } catch (Exception ex) {
            showError("ファイルを読めませんでした", ex);
        }
    }

    private void applyFilter() {
        var word = filter.getText().strip().toLowerCase(Locale.ROOT);
        int layerIndex = layerFilter.getSelectedIndex();
        var list = new ArrayList<SourceFileRecord>();
        for (var f : all) {
            if (layerIndex > 0 && f.layer != CodeLayer.values()[layerIndex - 1]) continue;
            if (!word.isEmpty() && !f.relativePath.toLowerCase(Locale.ROOT).contains(word) && (f.summary == null || !f.summary.toLowerCase(Locale.ROOT).contains(word))) continue;
            list.add(f);
        }
        model.setRows(list);
        fileInfo.setText(list.size() + " / " + all.size() + " 件");
    }

    /** 指定のパスのファイルを選ぶ（撮影用）。 */
    public void selectPath(String relativePath) {
        for (int i = 0; i < model.getRowCount(); i++) {
            if (model.row(i).relativePath.equals(relativePath)) {
                int v = table.convertRowIndexToView(i);
                table.getSelectionModel().setSelectionInterval(v, v);
                table.scrollRectToVisible(table.getCellRect(v, 0, true));
                return;
            }
        }
    }

    private void showSelected() {
        var f = model.selected(table);
        if (f == null) return;
        try {
            viewer.setText(f.content != null ? f.content : services.projects.getContent(f.sourceFileId));
            var root = new DefaultMutableTreeNode(f.fileName + "（" + f.role.description() + "）");
            for (var e : services.projects.getElements(f.sourceFileId)) root.add(node(e));
            tree.setModel(new DefaultTreeModel(root));
            for (int i = 0; i < Math.min(tree.getRowCount(), 60); i++) tree.expandRow(i);
            fileInfo.setText(f.relativePath + "　" + UiTheme.n(f.lineCount) + " 行　" + (f.generated ? "自動生成（手で作らない）" : f.summary));
        } catch (Exception ex) {
            showError("本文を読めませんでした", ex);
        }
    }

    private static DefaultMutableTreeNode node(CodeElement e) {
        var n = new DefaultMutableTreeNode(new ElementNode(e));
        for (var c : e.children) n.add(node(c));
        return n;
    }

    /** 木に出す 1 項目。 */
    private record ElementNode(CodeElement element) {
        @Override
        public String toString() {
            return element.kind.label() + "  " + element.name + "  （" + element.startLine + " 行）";
        }
    }
}
