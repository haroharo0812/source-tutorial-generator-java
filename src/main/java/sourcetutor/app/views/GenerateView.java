package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.core.models.ProjectSummary;
import sourcetutor.core.models.TeachingDepth;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.models.TutorialSummary;
import sourcetutor.core.services.AppServices;

import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** ④ 手順書を作る: オプションを選んで生成し、章の一覧を確かめる。 */
public final class GenerateView extends ViewBase {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ProjectPicker picker;
    private final JTextField title = new JTextField(40);
    private final JRadioButton beginner = new JRadioButton(TeachingDepth.BEGINNER.label(), true);
    private final JRadioButton standard = new JRadioButton(TeachingDepth.STANDARD.label());
    private final JRadioButton outline = new JRadioButton(TeachingDepth.OUTLINE.label());
    private final JCheckBox env = new JCheckBox("開発環境の準備の章（JDK・Maven・VS Code・SQL Server）", true);
    private final JCheckBox db = new JCheckBox("データベースの章（.sql があるとき）", true);
    private final JCheckBox tests = new JCheckBox("テスト（src/test/java と mvn test）", true);
    private final JCheckBox generated = new JCheckBox("自動生成されるもの（手で作らない）の章", true);
    private final JCheckBox packaging = new JCheckBox("EXE 化（jpackage）の章", true);
    private final JCheckBox glossary = new JCheckBox("用語集（キーワード・JEP・API・Maven の最新版）", true);
    private final JCheckBox walkthrough = new JCheckBox("行ごとの読み進め方", true);
    private final JCheckBox scripts = new JCheckBox("補助スクリプト（.ps1 / .py など）", true);
    private final JCheckBox documents = new JCheckBox("ドキュメント（.md / .txt）", false);
    private final JSpinner longLines = new JSpinner(new SpinnerNumberModel(600, 50, 100000, 50));
    private final JButton generate = UiTheme.primaryButton("手順書を生成する");
    private final JTextArea reason = UiTheme.note("");
    private final JTextArea catalogNote = UiTheme.note("");
    private final ProgressPanel progress = new ProgressPanel();
    private final ListTableModel<TutorialDocument.ChapterInfo> chapterModel = new ListTableModel<>(
            Column.number("章", 40, TutorialDocument.ChapterInfo::chapterNo),
            Column.text("章の名前", 420, TutorialDocument.ChapterInfo::title),
            Column.number("手順", 60, TutorialDocument.ChapterInfo::stepCount));
    private final ListTableModel<TutorialSummary> tutorialModel = new ListTableModel<>(
            Column.number("番号", 50, TutorialSummary::tutorialId),
            Column.text("タイトル", 420, TutorialSummary::title),
            Column.number("章", 40, TutorialSummary::chapterCount),
            Column.number("手順", 60, TutorialSummary::stepCount),
            Column.text("生成日時", 130, t -> t.generatedAt() == null ? "" : t.generatedAt().format(STAMP)));
    private final JTable tutorialTable = tutorialModel.createTable();
    private final JButton toRead = UiTheme.primaryButton("⑤ 手順書を読む へ進む");
    private final JButton toExport = UiTheme.primaryButton("⑥ 書き出し（ファイルを作る）へ進む");
    private String autoTitle = "";

    public GenerateView(AppServices services, AppState state) {
        super(services, state);
        track(progress);
        picker = new ProjectPicker(services, state, this::projectChanged);
        var group = new ButtonGroup();
        for (var r : List.of(beginner, standard, outline)) {
            group.add(r);
            r.setOpaque(false);
        }
        var options = new JPanel(new GridLayout(0, 2, 8, 2));
        options.setOpaque(false);
        for (var c : List.of(env, db, tests, generated, packaging, glossary, walkthrough, scripts, documents)) {
            c.setOpaque(false);
            options.add(c);
        }
        var form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setOpaque(false);
        form.add(UiTheme.row(UiTheme.label("プロジェクト"), picker));
        form.add(UiTheme.row(UiTheme.label("タイトル"), title));
        form.add(UiTheme.row(UiTheme.label("解説の細かさ"), beginner, standard, outline));
        form.add(options);
        form.add(UiTheme.row(UiTheme.label("この行数より長いファイルに「一度に貼る」注意を付ける"), longLines));
        var actions = new JPanel(new BorderLayout(10, 4));
        actions.setOpaque(false);
        actions.add(UiTheme.row(generate), BorderLayout.WEST);
        actions.add(progress, BorderLayout.CENTER);
        var notes = new JPanel(new GridLayout(0, 1));
        notes.setOpaque(false);
        notes.add(reason);
        notes.add(catalogNote);
        actions.add(notes, BorderLayout.SOUTH);
        var top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(form, BorderLayout.CENTER);
        top.add(actions, BorderLayout.SOUTH);
        content.add(UiTheme.section("生成の指定", top), BorderLayout.NORTH);

        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                UiTheme.section("いま作った手順書の章", UiTheme.scroll(chapterModel.createTable())),
                UiTheme.section("このプロジェクトの手順書（選ぶと ⑤ ⑥ の対象になる）", UiTheme.scroll(tutorialTable)));
        split.setResizeWeight(0.5);
        split.setBorder(null);
        content.add(split, BorderLayout.CENTER);
        setNextStep(" ", toRead, toExport);

        generate.addActionListener(e -> runGenerate());
        toRead.addActionListener(e -> go(AppState.Tab.READ));
        toExport.addActionListener(e -> go(AppState.Tab.EXPORT));
        tutorialTable.getSelectionModel().addListSelectionListener(e -> {
            var t = tutorialModel.selected(tutorialTable);
            if (t != null) state.selectTutorial(t.tutorialId());
            updateButtons();
        });
    }

    @Override
    public void onNavigatedTo() {
        projectChanged(picker.reload());
        updateCatalogNote();
        generate.requestFocusInWindow();
    }

    @Override
    public void onDataChanged() {
        if (isShowing()) onNavigatedTo();
    }

    private void projectChanged(ProjectSummary p) {
        // 自動で入れたタイトルのままなら、プロジェクトに合わせて差し替える（前のプロジェクト名が残らないように）
        var newAuto = p == null ? "" : p.projectName + " をゼロから作る手順書（VS Code + Maven + JDK）";
        if (title.getText().isBlank() || title.getText().equals(autoTitle)) title.setText(newAuto);
        autoTitle = newAuto;
        loadTutorials();
        updateButtons();
    }

    private void loadTutorials() {
        var id = state.projectId();
        try {
            tutorialModel.setRows(id == null ? List.of() : services.tutorials.list(id));
            for (int i = 0; i < tutorialModel.getRowCount(); i++) {
                if (state.tutorialId() != null && tutorialModel.row(i).tutorialId() == state.tutorialId()) {
                    int v = tutorialTable.convertRowIndexToView(i);
                    tutorialTable.getSelectionModel().setSelectionInterval(v, v);
                }
            }
            if (tutorialTable.getSelectedRow() < 0 && tutorialModel.getRowCount() > 0) tutorialTable.getSelectionModel().setSelectionInterval(0, 0);
        } catch (Exception ex) {
            state.status("手順書の一覧を読めませんでした: " + ex.getMessage());
        }
    }

    private void updateCatalogNote() {
        try {
            var counts = services.definitions.counts();
            catalogNote.setText(counts[0] + counts[1] == 0
                    ? "公式の定義はまだ取り込んでいません。⑦ で取り込んでから生成すると、JEP（正式化した JDK の版）・Java SE の API の説明ページ・依存の最新版が手順書に添えられます。"
                    : "公式の定義（語・API " + UiTheme.n(counts[0]) + " 件 / JEP・版 " + UiTheme.n(counts[1]) + " 件）を手順書に添えます。");
        } catch (Exception ex) {
            catalogNote.setText("公式の定義の件数を読めませんでした。");
        }
    }

    TutorialOptions options() {
        var o = TutorialOptions.defaults();
        o.title = title.getText();
        o.depth = beginner.isSelected() ? TeachingDepth.BEGINNER : standard.isSelected() ? TeachingDepth.STANDARD : TeachingDepth.OUTLINE;
        o.includeEnvironment = env.isSelected();
        o.includeDatabase = db.isSelected();
        o.includeTests = tests.isSelected();
        o.includeGenerated = generated.isSelected();
        o.includePackaging = packaging.isSelected();
        o.includeGlossary = glossary.isSelected();
        o.includeWalkthrough = walkthrough.isSelected();
        o.includeScripts = scripts.isSelected();
        o.includeDocuments = documents.isSelected();
        o.longFileLines = (Integer) longLines.getValue();
        return o;
    }

    /** 生成する。 */
    public void runGenerate() {
        var id = state.projectId();
        if (id == null) return;
        var opt = options();
        progress.run("手順書を作っています…", (p, cancel) -> services.tutorialService.generate(id, opt, p),
                doc -> {
                    chapterModel.setRows(doc.chapters());
                    state.selectTutorial(doc.tutorialId);
                    loadTutorials();
                    progress.idle("できました: " + doc.chapterCount() + " 章 / " + doc.stepCount() + " 手順（" + UiTheme.n(doc.elapsedMillis) + " ミリ秒）。⑤ で読むか、⑥ でファイルに書き出してください。");
                    state.status("手順書を作りました: " + doc.title);
                    state.notifyDataChanged();
                },
                ex -> {
                    progress.idle("作れませんでした。");
                    showError("手順書を作れませんでした", ex);
                },
                this::updateButtons);
        updateButtons();
    }

    private void go(AppState.Tab tab) {
        var t = tutorialModel.selected(tutorialTable);
        if (t != null) state.selectTutorial(t.tutorialId());
        state.requestTab(tab);
    }

    private void updateButtons() {
        boolean busy = progress.isBusy();
        boolean hasProject = state.projectId() != null;
        generate.setEnabled(!busy && hasProject);
        reason.setText(busy ? "生成中です。終わるまでお待ちください。"
                : !hasProject ? "［手順書を生成する］は、① でプロジェクトを登録すると押せるようになります。"
                : "指定を確かめて［手順書を生成する］を押してください。同じプロジェクトから何冊でも作れます。");
        boolean hasTutorial = tutorialModel.selected(tutorialTable) != null;
        toRead.setEnabled(hasTutorial);
        toExport.setEnabled(hasTutorial);
        setNextText(hasTutorial ? "できた手順書は ⑤ で 1 手順ずつ読めます。ファイル（Markdown / HTML / テキスト）にするなら ⑥ へ。"
                : "まだ手順書がありません。［手順書を生成する］を押すと、⑤ ⑥ へ進めるようになります。");
    }
}
