package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.core.export.ExportFormat;
import sourcetutor.core.models.TutorialSummary;
import sourcetutor.core.services.AppServices;

import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** ⑥ 書き出し: Markdown / HTML / テキストのファイルにする。手順書の削除もここ。 */
public final class ExportView extends ViewBase {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ListTableModel<TutorialSummary> model = new ListTableModel<>(
            Column.number("番号", 50, TutorialSummary::tutorialId),
            Column.text("プロジェクト", 200, TutorialSummary::projectName),
            Column.text("タイトル", 420, TutorialSummary::title),
            Column.number("章", 40, TutorialSummary::chapterCount),
            Column.number("手順", 60, TutorialSummary::stepCount),
            Column.text("生成日時", 130, t -> t.generatedAt() == null ? "" : t.generatedAt().format(STAMP)));
    private final JTable table = model.createTable();
    private final JCheckBox md = new JCheckBox(ExportFormat.MARKDOWN.label() + "（.md）", true);
    private final JCheckBox html = new JCheckBox(ExportFormat.HTML.label() + "（.html）", true);
    private final JCheckBox txt = new JCheckBox(ExportFormat.TEXT.label() + "（.txt）", true);
    private final JTextField folder = new JTextField(46);
    private final JTextField baseName = new JTextField(30);
    private final JButton browse = UiTheme.button("参照…");
    private final JButton export = UiTheme.primaryButton("書き出す");
    private final JButton openFolder = UiTheme.button("フォルダーを開く");
    private final JButton delete = UiTheme.dangerButton("選んだ手順書を削除");
    private final JTextArea reason = UiTheme.note("");
    private final JTextArea result = UiTheme.readOnlyText();
    private final ProgressPanel progress = new ProgressPanel();
    private final JButton backToGenerate = UiTheme.primaryButton("④ へ戻る");
    private final JButton backToRegister = UiTheme.primaryButton("① へ戻る");

    public ExportView(AppServices services, AppState state) {
        super(services, state);
        track(progress);
        folder.setText(defaultFolder().toString());
        var form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setOpaque(false);
        for (var c : List.of(md, html, txt)) c.setOpaque(false);
        form.add(UiTheme.row(UiTheme.label("形式"), md, html, txt));
        form.add(UiTheme.row(UiTheme.label("書き出し先"), folder, browse));
        form.add(UiTheme.row(UiTheme.label("ファイル名（拡張子なし）"), baseName, UiTheme.subLabel("空ならタイトル")));
        var actions = new JPanel(new BorderLayout(10, 4));
        actions.setOpaque(false);
        actions.add(UiTheme.row(export, openFolder), BorderLayout.WEST);
        actions.add(progress, BorderLayout.CENTER);
        actions.add(reason, BorderLayout.SOUTH);
        var top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(form, BorderLayout.CENTER);
        top.add(actions, BorderLayout.SOUTH);

        var listPanel = new JPanel(new BorderLayout(0, 6));
        listPanel.setOpaque(false);
        listPanel.add(UiTheme.scroll(table), BorderLayout.CENTER);
        listPanel.add(UiTheme.row(delete), BorderLayout.SOUTH);
        content.add(UiTheme.section("書き出す手順書を選ぶ", listPanel), BorderLayout.NORTH);
        var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, UiTheme.section("書き出しの指定", top), UiTheme.section("結果", UiTheme.scroll(result)));
        split.setResizeWeight(0.5);
        split.setBorder(null);
        content.add(split, BorderLayout.CENTER);
        table.setPreferredScrollableViewportSize(new java.awt.Dimension(800, 150));
        setNextStep(" ", backToGenerate, backToRegister);

        browse.addActionListener(e -> chooseFolder());
        export.addActionListener(e -> runExport());
        openFolder.addActionListener(e -> {
            try {
                Files.createDirectories(Path.of(folder.getText()));
                Desktop.getDesktop().open(Path.of(folder.getText()).toFile());
            } catch (Exception ex) {
                showError("フォルダーを開けませんでした", ex);
            }
        });
        delete.addActionListener(e -> deleteTutorial());
        backToGenerate.addActionListener(e -> state.requestTab(AppState.Tab.GENERATE));
        backToRegister.addActionListener(e -> state.requestTab(AppState.Tab.REGISTER));
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        for (var c : List.of(md, html, txt)) c.addActionListener(e -> updateButtons());
    }

    static Path defaultFolder() {
        var docs = Path.of(System.getProperty("user.home"), "Documents");
        return (Files.isDirectory(docs) ? docs : Path.of(System.getProperty("user.home"))).resolve("SourceTutorJava");
    }

    @Override
    public void onNavigatedTo() {
        try {
            var configured = services.master.getSetting("export.default_folder", "");
            if (!configured.isBlank() && folder.getText().equals(defaultFolder().toString())) folder.setText(configured);
            model.setRows(services.tutorials.list(null));
            int select = 0;
            for (int i = 0; i < model.getRowCount(); i++) {
                if (state.tutorialId() != null && model.row(i).tutorialId() == state.tutorialId()) select = table.convertRowIndexToView(i);
            }
            if (model.getRowCount() > 0) table.getSelectionModel().setSelectionInterval(select, select);
        } catch (Exception ex) {
            state.status("手順書の一覧を読めませんでした: " + ex.getMessage());
        }
        updateButtons();
        export.requestFocusInWindow();
    }

    @Override
    public void onDataChanged() {
        if (isShowing()) onNavigatedTo();
    }

    private void chooseFolder() {
        var chooser = new JFileChooser(folder.getText());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) folder.setText(chooser.getSelectedFile().getAbsolutePath());
    }

    private List<ExportFormat> formats() {
        var list = new ArrayList<ExportFormat>();
        if (md.isSelected()) list.add(ExportFormat.MARKDOWN);
        if (html.isSelected()) list.add(ExportFormat.HTML);
        if (txt.isSelected()) list.add(ExportFormat.TEXT);
        return list;
    }

    /** 書き出す。 */
    public void runExport() {
        var t = model.selected(table);
        if (t == null) return;
        var formats = formats();
        var dir = Path.of(folder.getText().strip());
        var name = baseName.getText().isBlank() ? t.title() : baseName.getText().strip();
        progress.run("書き出しています…", (p, cancel) -> {
            p.accept("手順書を読み込んでいます…");
            var doc = services.tutorials.load(t.tutorialId());
            var sb = new StringBuilder();
            for (var f : formats) {
                p.accept(f.label() + " を書き出しています…");
                long start = System.currentTimeMillis();
                var path = f.write(doc, dir, name);
                sb.append("・").append(path).append("（").append(UiTheme.n(Files.size(path) / 1024)).append(" KB、")
                        .append(System.currentTimeMillis() - start).append(" ミリ秒）\n");
            }
            return sb.toString();
        }, text -> {
            result.setText("書き出しました（BOM 付き UTF-8）。\n" + text + "\nHTML はブラウザーでそのまま開けます（左の目次・キーワードの絞り込み・進捗のチェック付き）。");
            progress.idle("書き出しました。");
            state.status("書き出しました: " + dir);
        }, ex -> {
            progress.idle("書き出せませんでした。");
            showError("書き出せませんでした", ex);
        }, this::updateButtons);
        updateButtons();
    }

    private void deleteTutorial() {
        var t = model.selected(table);
        if (t == null) return;
        if (!confirm("手順書「" + t.title() + "」（番号 " + t.tutorialId() + "）を削除します。元に戻せません。", "削除の確認")) return;
        try {
            services.tutorials.delete(t.tutorialId());
            if (state.tutorialId() != null && state.tutorialId() == t.tutorialId()) state.selectTutorial(null);
            state.notifyDataChanged();
            onNavigatedTo();
        } catch (Exception ex) {
            showError("削除できませんでした", ex);
        }
    }

    private void updateButtons() {
        boolean busy = progress.isBusy();
        boolean selected = model.selected(table) != null;
        boolean anyFormat = !formats().isEmpty();
        export.setEnabled(!busy && selected && anyFormat);
        delete.setEnabled(!busy && selected);
        reason.setText(busy ? "書き出し中です。"
                : model.getRowCount() == 0 ? "［書き出す］は、④ で手順書を作ると押せるようになります。"
                : !selected ? "上の一覧で手順書を選んでください。"
                : !anyFormat ? "形式を 1 つ以上選んでください。"
                : "［書き出す］を押すと、選んだ形式のファイルを書き出し先に作ります。");
        setNextText(model.getRowCount() == 0 ? "まだ手順書がありません。④ で生成してください。" : "別のソースの手順書を作るなら ① へ、指定を変えて作り直すなら ④ へ。");
    }
}
