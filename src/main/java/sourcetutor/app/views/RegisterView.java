package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.app.forms.BulkRegisterDialog;
import sourcetutor.app.forms.ResetDatabaseDialog;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.LogEntry;
import sourcetutor.core.models.ProjectSummary;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.services.AppServices;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** ① ソース登録: フォルダーを読み込んで解析し、内容を確かめてから DB に登録する。一括登録・全消去もここから。 */
public final class RegisterView extends ViewBase {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JTextField folder = new JTextField();
    private final JTextField projectName = new JTextField();
    private final JTextField note = new JTextField();
    private final JTextField excludes = new JTextField();
    private final JSpinner maxKb = new JSpinner(new SpinnerNumberModel(1024, 16, 1_048_576, 64));
    private final JButton browse = UiTheme.button("参照…");
    private final JButton scan = UiTheme.primaryButton("読み込んで解析");
    private final JButton register = UiTheme.primaryButton("データベースへ登録");
    private final JTextArea registerReason = UiTheme.note("");
    private final ProgressPanel progress = new ProgressPanel();

    private final ListTableModel<SourceFileRecord> fileModel = new ListTableModel<>(
            Column.number("順", 50, f -> f.teachOrder),
            Column.text("パス", 420, f -> f.relativePath),
            Column.text("役割", 190, f -> f.role.description()),
            Column.text("層", 150, f -> f.layer.shortName()),
            Column.number("行数", 70, f -> f.lineCount),
            Column.text("自動生成", 70, f -> f.generated ? "はい" : ""));
    private final JTable fileTable = fileModel.createTable();
    private final JTextArea logText = UiTheme.readOnlyText();
    private final JTextArea summaryText = UiTheme.readOnlyText();
    private final JTabbedPane resultTabs = new JTabbedPane();

    private final ListTableModel<ProjectSummary> projectModel = new ListTableModel<>(
            Column.number("番号", 50, p -> p.projectId),
            Column.text("プロジェクト名", 220, p -> p.projectName),
            Column.text("種類", 300, p -> p.detectedKind),
            Column.number("ファイル", 70, p -> p.fileCount),
            Column.number("行数", 80, p -> p.totalLines),
            Column.number("手順書", 60, p -> p.tutorialCount),
            Column.text("読み込み日時", 130, p -> p.scannedAt == null ? "" : p.scannedAt.format(STAMP)),
            Column.text("フォルダー", 360, p -> p.rootPath));
    private final JTable projectTable = projectModel.createTable();
    private final JButton delete = UiTheme.dangerButton("選んだプロジェクトを削除");
    private final JButton bulk = UiTheme.button("一括登録…");
    private final JButton reset = UiTheme.dangerButton("すべて消して初期状態に戻す…");
    private final JButton reload = UiTheme.button("最新の情報に更新");
    private final JButton toGenerate = UiTheme.primaryButton("選んだプロジェクトの手順書を作る（④へ）");

    private AnalysisResult analysis;

    public RegisterView(AppServices services, AppState state) {
        super(services, state);
        track(progress);
        var form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        var g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;
        addRow(form, g, 0, "読み込むフォルダー", folder, browse);
        addRow(form, g, 1, "プロジェクト名", projectName, UiTheme.subLabel("空ならフォルダー名"));
        addRow(form, g, 2, "備考", note, null);
        addRow(form, g, 3, "中を見ないフォルダー", excludes, null);
        g.gridy = 4;
        g.gridx = 0;
        g.weightx = 0;
        form.add(UiTheme.label("本文を保存する上限（KB）"), g);
        g.gridx = 1;
        g.fill = GridBagConstraints.NONE;
        form.add(maxKb, g);
        g.fill = GridBagConstraints.HORIZONTAL;

        var actions = new JPanel(new BorderLayout(10, 4));
        actions.setOpaque(false);
        actions.add(UiTheme.row(scan, register), BorderLayout.WEST);
        actions.add(progress, BorderLayout.CENTER);
        actions.add(registerReason, BorderLayout.SOUTH);
        var top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(form, BorderLayout.CENTER);
        top.add(actions, BorderLayout.SOUTH);
        content.add(UiTheme.section("ソースを読み込む（Java / Maven のプロジェクトのフォルダー）", top), BorderLayout.NORTH);

        resultTabs.addTab("ファイル", UiTheme.scroll(fileTable));
        resultTabs.addTab("概要", UiTheme.scroll(summaryText));
        resultTabs.addTab("ログ", UiTheme.scroll(logText));
        var results = UiTheme.section("読み込み結果（まだ登録していません）", resultTabs);

        var projectsPanel = new JPanel(new BorderLayout(0, 6));
        projectsPanel.setOpaque(false);
        projectsPanel.add(UiTheme.scroll(projectTable), BorderLayout.CENTER);
        projectsPanel.add(UiTheme.row(reload, delete, bulk, reset), BorderLayout.SOUTH);
        var registered = UiTheme.section("登録済みのプロジェクト", projectsPanel);

        var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, results, registered);
        split.setResizeWeight(0.55);
        split.setBorder(null);
        split.setOpaque(false);
        content.add(split, BorderLayout.CENTER);

        setNextStep("登録しただけでは手順書はできません。一覧でプロジェクトを選び、④ で手順書を作ります。", toGenerate);

        var defaults = ScanOptions.defaults();
        excludes.setText(String.join(";", defaults.excludeDirectories));
        browse.addActionListener(e -> chooseFolder());
        scan.addActionListener(e -> runScan());
        register.addActionListener(e -> runRegister());
        delete.addActionListener(e -> deleteProject());
        bulk.addActionListener(e -> openBulk());
        reset.addActionListener(e -> openReset());
        reload.addActionListener(e -> loadProjects());
        toGenerate.addActionListener(e -> goGenerate());
        projectTable.getSelectionModel().addListSelectionListener(e -> updateButtons());
        updateButtons();
    }

    private static void addRow(JPanel form, GridBagConstraints g, int row, String label, JTextField field, java.awt.Component extra) {
        g.gridy = row;
        g.gridx = 0;
        g.weightx = 0;
        form.add(UiTheme.label(label), g);
        g.gridx = 1;
        g.weightx = 1;
        form.add(field, g);
        g.gridx = 2;
        g.weightx = 0;
        if (extra != null) form.add(extra, g);
    }

    /** 既定の値を入れる（撮影や初回表示用）。 */
    public void preset(String path, String name) {
        folder.setText(path);
        projectName.setText(name);
    }

    @Override
    public void onNavigatedTo() {
        loadProjects();
        try {
            var opt = services.registration.loadScanOptions();
            excludes.setText(String.join(";", opt.excludeDirectories));
            maxKb.setValue(opt.maxFileKb);
        } catch (RuntimeException ignored) {
            // 既定値のまま
        }
        updateButtons();
    }

    @Override
    public void onDataChanged() {
        loadProjects();
    }

    private void chooseFolder() {
        var chooser = new JFileChooser(folder.getText().isBlank() ? null : folder.getText());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("読み込むフォルダーを選ぶ（pom.xml のあるフォルダー）");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            folder.setText(chooser.getSelectedFile().getAbsolutePath());
            if (projectName.getText().isBlank()) projectName.setText(chooser.getSelectedFile().getName());
        }
    }

    private ScanOptions currentOptions() {
        var o = services.registration.loadScanOptions();
        o.setExcludes(excludes.getText());
        o.maxFileKb = (Integer) maxKb.getValue();
        return o;
    }

    /** 読み込んで解析する。 */
    public void runScan() {
        var path = folder.getText().strip();
        if (path.isEmpty() || !Files.isDirectory(Path.of(path))) {
            info("読み込むフォルダーを指定してください。", "フォルダー");
            return;
        }
        var opt = currentOptions();
        var name = projectName.getText();
        analysis = null;
        updateButtons();
        progress.run("読み込んでいます…", (p, cancel) -> services.registration.scanAndAnalyze(Path.of(path), name, opt, p, cancel),
                result -> {
                    analysis = result;
                    showAnalysis(result);
                    progress.idle("読み込み完了: " + result.files.size() + " ファイル / " + UiTheme.n(result.totalLines()) + " 行（"
                            + result.elapsedMillis + " ミリ秒で解析）。内容を確かめて［データベースへ登録］を押してください。");
                    state.status("読み込み完了: " + result.detectedKind);
                },
                ex -> {
                    progress.idle("読み込めませんでした。");
                    showError("読み込みに失敗しました", ex);
                },
                this::updateButtons);
        updateButtons();
    }

    private void showAnalysis(AnalysisResult r) {
        fileModel.setRows(r.files);
        var sb = new StringBuilder();
        sb.append("種類: ").append(r.detectedKind).append('\n');
        sb.append("ファイル: ").append(r.files.size()).append(" 件（Java ").append(r.javaFileCount()).append(" 件）／ ").append(UiTheme.n(r.totalLines())).append(" 行 ／ ")
                .append(UiTheme.n(r.totalBytes() / 1024)).append(" KB\n");
        sb.append("パッケージ: ").append(r.packages.size()).append(" 個 ／ 依存（ファイル間）: ").append(r.dependencies.size()).append(" 件\n");
        for (var pom : r.poms) {
            sb.append("pom.xml: ").append(pom.groupId).append(':').append(pom.artifactId).append(':').append(pom.version)
                    .append("（release ").append(pom.javaRelease).append("、依存 ").append(pom.dependencies.size()).append("、プラグイン ").append(pom.plugins.size()).append("）\n");
        }
        if (!r.sqlScripts.isEmpty()) sb.append("SQL: ").append(r.sqlScripts.size()).append(" 本（テーブル ").append(r.sqlScripts.stream().mapToInt(s -> s.tables.size()).sum()).append(" 個）\n");
        if (r.jpackageScript() != null) sb.append("jpackage: ").append(r.jpackageScript().path).append("（--type ").append(r.jpackageScript().jpackageType).append("）\n");
        sb.append("\n使っている書き方（ファイル数）:\n");
        for (var e : r.featureUsage.entrySet()) sb.append("・").append(e.getKey().term()).append("　").append(e.getValue()).append('\n');
        summaryText.setText(sb.toString());
        summaryText.setCaretPosition(0);
        var logs = new StringBuilder();
        for (LogEntry l : r.logs) logs.append(l).append('\n');
        logText.setText(logs.toString());
        logText.setCaretPosition(0);
    }

    private void runRegister() {
        if (analysis == null) return;
        var result = analysis;
        var name = projectName.getText().isBlank() ? result.projectName : projectName.getText().strip();
        try {
            var existing = services.projects.findByRootPath(result.rootPath);
            if (existing != null && !confirm("同じフォルダーが登録済みです（番号 " + existing.projectId + "「" + existing.projectName + "」）。\nもう 1 件として登録しますか？", "二重登録")) {
                return;
            }
        } catch (Exception ex) {
            showError("登録済みかどうかを確かめられませんでした", ex);
            return;
        }
        progress.run("登録しています…", (p, cancel) -> services.registration.register(result, name, note.getText(), p),
                id -> {
                    progress.idle("登録しました（番号 " + id + "）。");
                    state.selectProject(id);
                    analysis = null;
                    state.notifyDataChanged();
                    selectProject(id);
                    if (confirm("登録しました（番号 " + id + "）。\n続けて ④ 手順書を作る へ進みますか？", "登録完了")) state.requestTab(AppState.Tab.GENERATE);
                },
                ex -> {
                    progress.idle("登録できませんでした。");
                    showError("登録に失敗しました", ex);
                },
                this::updateButtons);
        updateButtons();
    }

    /** 登録済みの一覧を読み直す。 */
    public void loadProjects() {
        try {
            var keep = state.projectId();
            List<ProjectSummary> list = services.projects.list();
            projectModel.setRows(list);
            if (keep != null) selectProject(keep);
        } catch (Exception ex) {
            state.status("登録済みの一覧を読めませんでした: " + ex.getMessage());
        }
        updateButtons();
    }

    private void selectProject(int id) {
        for (int i = 0; i < projectModel.getRowCount(); i++) {
            if (projectModel.row(i).projectId == id) {
                int view = projectTable.convertRowIndexToView(i);
                projectTable.getSelectionModel().setSelectionInterval(view, view);
                projectTable.scrollRectToVisible(projectTable.getCellRect(view, 0, true));
                return;
            }
        }
    }

    private void deleteProject() {
        var p = projectModel.selected(projectTable);
        if (p == null) return;
        if (!confirm("「" + p.projectName + "」（番号 " + p.projectId + "）を削除します。\nこのプロジェクトから作った手順書（" + p.tutorialCount + " 冊）も消えます。元に戻せません。", "削除の確認")) return;
        try {
            services.projects.delete(p.projectId);
            if (p.projectId == (state.projectId() == null ? -1 : state.projectId())) state.selectProject(null);
            state.notifyDataChanged();
            state.status("削除しました: " + p.projectName);
        } catch (Exception ex) {
            showError("削除できませんでした", ex);
        }
    }

    private void openBulk() {
        var dialog = new BulkRegisterDialog((Window) getTopLevelAncestor(), services, true);
        dialog.setVisible(true);
        state.notifyDataChanged();
        if (dialog.goToGenerate()) {
            if (dialog.lastRegisteredId() != null) state.selectProject(dialog.lastRegisteredId());
            state.requestTab(AppState.Tab.GENERATE);
        }
    }

    /** 全消去の確認画面を開く（［ツール］メニューからも呼ぶ）。 */
    public void openReset() {
        var dialog = new ResetDatabaseDialog((Window) getTopLevelAncestor(), services);
        dialog.setVisible(true);
        if (dialog.done()) {
            state.selectProject(null);
            state.selectTutorial(null);
            fileModel.setRows(List.of());
            analysis = null;
            state.notifyDataChanged();
            state.notifyDefinitionsChanged();
        }
    }

    private void goGenerate() {
        var p = projectModel.selected(projectTable);
        if (p == null) return;
        state.selectProject(p.projectId);
        state.requestTab(AppState.Tab.GENERATE);
    }

    private void updateButtons() {
        boolean busy = progress.isBusy();
        scan.setEnabled(!busy);
        register.setEnabled(!busy && analysis != null);
        registerReason.setText(busy ? "処理中です。終わるまでお待ちください（［中止］で止められます）。"
                : analysis == null ? "［データベースへ登録］は、先に［読み込んで解析］を押すと押せるようになります。"
                : "読み込んだ内容を確かめて、［データベースへ登録］を押してください。");
        var selected = projectModel.selected(projectTable);
        delete.setEnabled(selected != null && !busy);
        toGenerate.setEnabled(selected != null);
        setNextText(selected == null ? "登録済みの一覧でプロジェクトを選ぶと、④ へ進めます（登録しただけでは手順書はできません）。"
                : "「" + selected.projectName + "」の手順書を ④ で作ります。");
    }
}
