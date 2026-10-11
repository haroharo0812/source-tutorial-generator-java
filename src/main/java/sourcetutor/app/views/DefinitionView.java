package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.ListTableModel;
import sourcetutor.app.ListTableModel.Column;
import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.core.models.DefinitionSource;
import sourcetutor.core.models.DefinitionTech;
import sourcetutor.core.models.DefinitionUpdatePlan;
import sourcetutor.core.models.DefinitionUpdatePlan.Change;
import sourcetutor.core.models.LanguageFeature;
import sourcetutor.core.models.LanguageKeyword;
import sourcetutor.core.repositories.DefinitionRepository.UpdateLog;
import sourcetutor.core.services.AppServices;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;

/**
 * ⑦ 定義の更新: Java の言語仕様（JLS）・JEP・Java SE API・Maven Central の最新版を公式から取り込む。
 *
 * STEP 1（取得して差分を見る）と STEP 2（反映する）を別の枠に分けて横に並べる。
 * 押せないボタンには、押せない理由を必ず文字で出す。取得後は［差分］タブへ自動で切り替える（失敗したときは［ログ］）。
 */
public final class DefinitionView extends ViewBase {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JLabel current = UiTheme.label(" ");
    private final JButton fetch = UiTheme.primaryButton("公式から取得して差分を見る");
    private final JButton apply = UiTheme.primaryButton("差分を反映する");
    private final JTextArea fetchResult = UiTheme.note("まだ取得していません。");
    private final JTextArea applyReason = UiTheme.note("");
    private final ProgressPanel progress = new ProgressPanel();
    private final JTabbedPane tabs = new JTabbedPane();

    private final ListTableModel<DefinitionSource> sourceModel = new ListTableModel<>(
            Column.text("取得元", 300, s -> s.title),
            Column.text("種別", 140, s -> s.kind.label()),
            Column.text("URL", 430, s -> s.url),
            Column.text("最終取得", 120, s -> s.lastFetchedAt == null ? "" : s.lastFetchedAt.format(STAMP)),
            Column.text("状態", 360, s -> s.lastStatus == null ? "" : s.lastStatus));
    private final ListTableModel<Change> changeModel = new ListTableModel<>(
            Column.text("差分", 50, c -> c.kind.label()),
            Column.text("区分", 170, c -> c.itemType),
            Column.text("名前", 360, c -> c.name),
            Column.text("前", 280, c -> c.before == null ? "" : UiTheme.ellipsis(c.before, 120)),
            Column.text("後", 280, c -> c.after == null ? "" : UiTheme.ellipsis(c.after, 120)),
            Column.text("取得元", 140, c -> c.sourceKey));
    private final ListTableModel<LanguageKeyword> unknownModel = new ListTableModel<>(
            Column.text("語", 160, k -> k.keyword),
            Column.text("分類", 140, k -> k.category.label()),
            Column.text("出典", 260, k -> k.detail),
            Column.text("説明ページ", 460, k -> k.docUrl));
    private final ListTableModel<LanguageKeyword> keywordModel = new ListTableModel<>(
            Column.text("技術", 110, k -> k.tech.label()),
            Column.text("分類", 110, k -> k.category.label()),
            Column.text("語・名前", 360, k -> k.keyword),
            Column.text("補足", 200, k -> k.detail),
            Column.text("説明ページ", 460, k -> k.docUrl));
    private final ListTableModel<LanguageFeature> featureModel = new ListTableModel<>(
            Column.text("技術", 110, f -> f.tech.label()),
            Column.text("版", 70, f -> f.version),
            Column.text("機能・名前", 420, f -> f.featureName),
            Column.text("説明", 360, f -> f.description),
            Column.text("URL", 360, f -> f.docUrl));
    private final ListTableModel<UpdateLog> historyModel = new ListTableModel<>(
            Column.text("日時", 130, l -> l.updatedAt() == null ? "" : l.updatedAt().format(STAMP)),
            Column.text("取得元", 160, UpdateLog::sourceKey),
            Column.number("追加", 60, UpdateLog::added),
            Column.number("変更", 60, UpdateLog::changed),
            Column.number("削除", 60, UpdateLog::removed),
            Column.text("内容", 600, UpdateLog::message));
    private final JTextArea log = UiTheme.readOnlyText();
    private final JTextArea unknownNote = UiTheme.note("公式（JLS）に載っているキーワードのうち、このアプリの解析器（JavaParser.REVIEWED_KEYWORDS）がまだ扱いを確かめていない語を出します。"
            + "Java に新しいキーワードが増えたことに気づくための一覧です。STEP 1 を実行すると更新されます。");
    private final JButton toGenerate = UiTheme.primaryButton("④ 手順書を作る へ進む");
    private DefinitionUpdatePlan plan;

    public DefinitionView(AppServices services, AppState state) {
        super(services, state);
        track(progress);
        var step1 = new JPanel(new BorderLayout(0, 6));
        step1.setOpaque(false);
        step1.add(UiTheme.note("JLS（キーワード・演算子）・OpenJDK（リリースと JEP）・Java SE API の索引・Maven Central の最新版を取りに行き、"
                + "いまの定義との差分を作ります。データベースはまだ書き換えません。"), BorderLayout.NORTH);
        step1.add(UiTheme.row(fetch), BorderLayout.CENTER);
        step1.add(fetchResult, BorderLayout.SOUTH);
        var step2 = new JPanel(new BorderLayout(0, 6));
        step2.setOpaque(false);
        step2.add(UiTheme.note("STEP 1 で取れた差分をデータベースへ反映します。取得に失敗した取得元の定義は触りません（消えません）。"), BorderLayout.NORTH);
        step2.add(UiTheme.row(apply), BorderLayout.CENTER);
        step2.add(applyReason, BorderLayout.SOUTH);
        var steps = new JPanel(new GridLayout(1, 2, 10, 0));
        steps.setOpaque(false);
        steps.add(UiTheme.section("STEP 1　取得して差分を見る", step1));
        steps.add(UiTheme.section("STEP 2　反映する", step2));
        var top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(current, BorderLayout.NORTH);
        top.add(steps, BorderLayout.CENTER);
        top.add(progress, BorderLayout.SOUTH);
        content.add(top, BorderLayout.NORTH);

        tabs.addTab("取得元", UiTheme.scroll(sourceModel.createTable()));
        tabs.addTab("差分", UiTheme.scroll(changeModel.createTable()));
        var unknownPanel = new JPanel(new BorderLayout(0, 4));
        unknownPanel.setOpaque(false);
        unknownPanel.add(unknownNote, BorderLayout.NORTH);
        unknownPanel.add(UiTheme.scroll(unknownModel.createTable()), BorderLayout.CENTER);
        tabs.addTab("解析器が知らない語", unknownPanel);
        tabs.addTab("キーワード・API", UiTheme.scroll(keywordModel.createTable()));
        tabs.addTab("バージョン別の機能", UiTheme.scroll(featureModel.createTable()));
        tabs.addTab("ログ", UiTheme.scroll(log));
        tabs.addTab("更新履歴", UiTheme.scroll(historyModel.createTable()));
        content.add(tabs, BorderLayout.CENTER);
        setNextStep(" ", toGenerate);

        fetch.addActionListener(e -> runFetch());
        apply.addActionListener(e -> runApply());
        toGenerate.addActionListener(e -> state.requestTab(AppState.Tab.GENERATE));
        updateButtons();
    }

    /** 下のタブを選ぶ（撮影用）。 */
    public void selectTab(int index) {
        tabs.setSelectedIndex(index);
    }

    @Override
    public void onNavigatedTo() {
        reload();
        updateButtons();
    }

    /** いまの定義を読み直す。 */
    public void reload() {
        try {
            var sources = services.definitionService.getSources();
            var keywords = services.definitionService.getKeywords();
            var features = services.definitionService.getFeatures();
            sourceModel.setRows(sources);
            keywordModel.setRows(keywords);
            featureModel.setRows(features);
            historyModel.setRows(services.definitionService.getUpdateLogs());
            tabs.setTitleAt(0, "取得元（" + sources.size() + "）");
            tabs.setTitleAt(3, "キーワード・API（" + UiTheme.n(keywords.size()) + "）");
            tabs.setTitleAt(4, "バージョン別の機能（" + UiTheme.n(features.size()) + "）");
            tabs.setTitleAt(6, "更新履歴（" + historyModel.getRowCount() + "）");
            current.setText(describeCurrent(keywords, features, services.definitions.lastFetchedAt()));
        } catch (Exception ex) {
            current.setText("いまの定義を読めませんでした: " + ex.getMessage());
        }
    }

    /** 「いまの定義」の 1 行（画面の上の帯と共通）。 */
    public static String describeCurrent(List<LanguageKeyword> keywords, List<LanguageFeature> features, java.time.LocalDateTime last) {
        var counts = new EnumMap<DefinitionTech, Integer>(DefinitionTech.class);
        for (var k : keywords) counts.merge(k.tech, 1, Integer::sum);
        for (var f : features) counts.merge(f.tech, 1, Integer::sum);
        var sb = new StringBuilder("いまの定義: 語・API ").append(UiTheme.n(keywords.size())).append(" 件 / 機能・版 ").append(UiTheme.n(features.size())).append(" 件");
        if (!counts.isEmpty()) {
            sb.append("（");
            boolean first = true;
            for (var e : counts.entrySet()) {
                if (!first) sb.append("・");
                sb.append(e.getKey().label()).append(' ').append(UiTheme.n(e.getValue()));
                first = false;
            }
            sb.append("）");
        }
        sb.append("　最終取得: ").append(last == null ? "まだ取得していません" : last.format(STAMP));
        return sb.toString();
    }

    /** STEP 1。 */
    public void runFetch() {
        plan = null;
        updateButtons();
        progress.run("公式から取得しています…", (p, cancel) -> services.definitionService.fetch(p, cancel), result -> {
            plan = result;
            changeModel.setRows(result.changes);
            unknownModel.setRows(result.unknownToParser);
            log.setText(String.join("\n", result.logs));
            tabs.setTitleAt(1, "差分（" + UiTheme.n(result.changes.size()) + "）");
            tabs.setTitleAt(2, "解析器が知らない語（" + result.unknownToParser.size() + "）");
            long official = result.keywords.stream().filter(k -> k.tech == DefinitionTech.JAVA
                    && (k.category == sourcetutor.core.models.KeywordCategory.RESERVED || k.category == sourcetutor.core.models.KeywordCategory.CONTEXTUAL)).count();
            unknownNote.setText(result.unknownToParser.isEmpty()
                    ? "公式（JLS Java SE " + (result.latestJls == null ? "?" : result.latestJls) + "）のキーワード " + official
                    + " 語は、すべてこのアプリの解析器が扱いを確かめ済みです（JavaParser.REVIEWED_KEYWORDS）。"
                    : "次の語は公式に載っていますが、解析器がまだ扱いを確かめていません。ソースでの使われ方を確かめ、対応したら JavaParser.REVIEWED_KEYWORDS に足してください。");
            var sb = new StringBuilder();
            int ok = 0;
            for (var r : result.results) if (r.succeeded) ok++;
            sb.append("取得元 ").append(result.results.size()).append(" 件中 ").append(ok).append(" 件取得。").append(result.summary()).append("。");
            if (result.latestJdk != null) sb.append(" 最新の GA は JDK ").append(result.latestJdk);
            if (result.latestJls != null) sb.append("、最新の JLS は Java SE ").append(result.latestJls);
            sb.append(result.anySucceeded() ? "。差分を確かめて STEP 2 で反映してください。" : "。");
            fetchResult.setText(sb.toString());
            tabs.setSelectedIndex(result.anySucceeded() ? 1 : 5);
            progress.idle("取得が終わりました。");
            // 取得元ごとの結果を一覧へ（反映するまで DB の状態は変えない）
            for (var r : result.results) r.source.lastStatus = "（今回）" + r.statusText();
            sourceModel.setRows(result.results.stream().map(r -> r.source).toList());
        }, ex -> {
            progress.idle("取得できませんでした。");
            log.setText(ex.toString());
            tabs.setSelectedIndex(5);
            showError("取得できませんでした", ex);
        }, this::updateButtons);
        updateButtons();
    }

    /** STEP 2。 */
    public void runApply() {
        if (plan == null) return;
        var p = plan;
        progress.run("反映しています…", (pr, cancel) -> services.definitionService.apply(p), n -> {
            progress.idle("反映しました（差分 " + UiTheme.n(n) + " 件）。");
            fetchResult.setText("反映しました。④ で手順書を作り直すと、取り込んだ定義が手順書に添えられます。");
            plan = null;
            reload();
            state.notifyDefinitionsChanged();
        }, ex -> {
            progress.idle("反映できませんでした。");
            showError("反映できませんでした", ex);
        }, this::updateButtons);
        updateButtons();
    }

    private void updateButtons() {
        boolean busy = progress.isBusy();
        fetch.setEnabled(!busy);
        boolean canApply = !busy && plan != null && plan.anySucceeded() && plan.hasChanges();
        apply.setEnabled(canApply);
        applyReason.setText(busy ? "処理中です。"
                : plan == null ? "まず STEP 1 を実行してください（取得して差分を見るまで反映できません）。"
                : !plan.anySucceeded() ? "取得できていないので反映できません（［ログ］タブで理由を確かめてください）。"
                : !plan.hasChanges() ? "差分が無いので反映は不要です。"
                : "差分 " + UiTheme.n(plan.changes.size()) + " 件を反映できます。");
        setNextText(plan != null && canApply ? "差分を確かめたら、STEP 2［差分を反映する］を押します。"
                : "反映が終わったら、④ で手順書を作り直すと公式の補足が手順書に入ります。");
    }
}
