package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.core.models.AnalysisResult;
import sourcetutor.core.models.FileDependency;
import sourcetutor.core.models.JavaFeature;
import sourcetutor.core.models.SourceFileRecord;
import sourcetutor.core.repositories.ProjectRepository.PackageRow;
import sourcetutor.core.services.AppServices;

import javax.swing.JButton;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** ③ 解析結果: 依存関係・Maven の依存・自動生成ファイル・作る順番・使っている書き方。 */
public final class AnalysisView extends ViewBase {
    private final ProjectPicker picker;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTextArea summary = UiTheme.readOnlyText();
    private final ListTableModel<FileDependency> depModel = new ListTableModel<>(
            Column.text("使う側", 380, d -> d.fromPath()),
            Column.text("使われる側", 380, d -> d.toPath() == null ? "（外部）" : d.toPath()),
            Column.text("種類", 120, d -> d.kind().label()),
            Column.text("内容", 300, d -> d.detail()));
    private final ListTableModel<PackageRow> pkgModel = new ListTableModel<>(
            Column.text("種類", 90, p -> p.kind().equals("plugin") ? "プラグイン" : "依存"),
            Column.text("groupId", 240, PackageRow::groupId),
            Column.text("artifactId", 200, PackageRow::artifactId),
            Column.text("版", 130, PackageRow::version),
            Column.text("scope", 80, p -> p.scope() == null ? "" : p.scope()),
            Column.text("用途", 420, p -> p.purpose() == null ? "" : p.purpose()));
    private final ListTableModel<SourceFileRecord> genModel = new ListTableModel<>(
            Column.text("パス", 420, f -> f.relativePath),
            Column.text("理由", 600, f -> f.generatedReason));
    private final ListTableModel<SourceFileRecord> orderModel = new ListTableModel<>(
            Column.number("順", 50, f -> f.teachOrder),
            Column.text("層", 140, f -> f.layer.shortName()),
            Column.text("パス", 430, f -> f.relativePath),
            Column.text("役割", 200, f -> f.role.description()),
            Column.text("要約", 400, f -> f.summary));
    private final ListTableModel<Map.Entry<JavaFeature, Integer>> featureModel = new ListTableModel<>(
            Column.text("書き方", 360, e -> e.getKey().term()),
            Column.number("ファイル数", 80, Map.Entry::getValue),
            Column.text("説明", 600, e -> e.getKey().description()));
    private final ProgressPanel progress = new ProgressPanel();
    private final JButton reanalyze = UiTheme.button("解析し直す");

    public AnalysisView(AppServices services, AppState state) {
        super(services, state);
        track(progress);
        picker = new ProjectPicker(services, state, p -> load());
        var top = new javax.swing.JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);
        top.add(UiTheme.row(UiTheme.label("プロジェクト"), picker, reanalyze), BorderLayout.WEST);
        top.add(progress, BorderLayout.CENTER);
        content.add(top, BorderLayout.NORTH);
        tabs.addTab("概要", UiTheme.scroll(summary));
        tabs.addTab("依存関係", UiTheme.scroll(depModel.createTable()));
        tabs.addTab("Maven の依存", UiTheme.scroll(pkgModel.createTable()));
        tabs.addTab("自動生成ファイル", UiTheme.scroll(genModel.createTable()));
        tabs.addTab("作る順番", UiTheme.scroll(orderModel.createTable()));
        tabs.addTab("使っている書き方", UiTheme.scroll(featureModel.createTable()));
        content.add(tabs, BorderLayout.CENTER);
        setNextStep("作る順番と依存を確かめたら、④ で手順書を作ります。", goButton("④ 手順書を作る へ進む", AppState.Tab.GENERATE));
        reanalyze.addActionListener(e -> load());
    }

    /** 表示中の下タブを選ぶ（撮影用）。 */
    public void selectTab(int index) {
        tabs.setSelectedIndex(index);
    }

    @Override
    public void onNavigatedTo() {
        picker.reload();
        load();
    }

    private void load() {
        var id = state.projectId();
        if (id == null) {
            summary.setText("登録済みのプロジェクトがありません。① で登録してください。");
            depModel.setRows(List.of());
            pkgModel.setRows(List.of());
            genModel.setRows(List.of());
            orderModel.setRows(List.of());
            featureModel.setRows(List.of());
            return;
        }
        if (progress.isBusy()) return;
        reanalyze.setEnabled(false);
        progress.run("登録した本文から解析しています…", (p, cancel) -> {
            var deps = services.projects.getDependencies(id);
            var pkgs = services.projects.getPackages(id);
            var analysis = services.registration.rebuildFromDatabase(id);
            return new Object[]{deps, pkgs, analysis};
        }, r -> {
            @SuppressWarnings("unchecked") var deps = (List<FileDependency>) r[0];
            @SuppressWarnings("unchecked") var pkgs = (List<PackageRow>) r[1];
            var analysis = (AnalysisResult) r[2];
            depModel.setRows(deps);
            pkgModel.setRows(pkgs);
            genModel.setRows(analysis.files.stream().filter(f -> f.generated).toList());
            orderModel.setRows(analysis.files);
            featureModel.setRows(new ArrayList<>(analysis.featureUsage.entrySet()));
            summary.setText(describe(analysis, deps.size(), pkgs.size()));
            summary.setCaretPosition(0);
            tabs.setTitleAt(1, "依存関係（" + deps.size() + "）");
            tabs.setTitleAt(2, "Maven の依存（" + pkgs.size() + "）");
            tabs.setTitleAt(3, "自動生成ファイル（" + genModel.getRowCount() + "）");
            tabs.setTitleAt(4, "作る順番（" + analysis.files.size() + "）");
            tabs.setTitleAt(5, "使っている書き方（" + analysis.featureUsage.size() + "）");
            progress.idle("解析しました（" + analysis.elapsedMillis + " ミリ秒）。");
        }, ex -> {
            progress.idle("解析できませんでした。");
            showError("解析結果を読めませんでした", ex);
        }, () -> reanalyze.setEnabled(true));
    }

    private static String describe(AnalysisResult a, int deps, int pkgs) {
        var sb = new StringBuilder();
        sb.append("種類: ").append(a.detectedKind).append('\n');
        sb.append("ファイル: ").append(a.files.size()).append(" 件（Java ").append(a.javaFileCount()).append(" 件）／ ").append(UiTheme.n(a.totalLines())).append(" 行\n");
        sb.append("パッケージ: ").append(a.packages.size()).append(" 個\n");
        sb.append("ファイル間の依存: ").append(deps).append(" 件 ／ Maven の依存・プラグイン: ").append(pkgs).append(" 件\n\n");
        sb.append("■ パッケージ（ファイル数）\n");
        for (var e : a.packages.entrySet()) sb.append("・").append(e.getKey()).append("　").append(e.getValue()).append('\n');
        sb.append("\n■ 層ごとのファイル数\n");
        var counts = new java.util.LinkedHashMap<String, Integer>();
        for (var f : a.files) counts.merge(f.layer.chapterTitle(), 1, Integer::sum);
        for (var e : counts.entrySet()) sb.append("・").append(e.getKey()).append("　").append(e.getValue()).append('\n');
        if (!a.logs.isEmpty()) {
            sb.append("\n■ 解析のログ\n");
            a.logs.stream().limit(40).forEach(l -> sb.append(l).append('\n'));
        }
        return sb.toString();
    }
}
