package sourcetutor.app;

import sourcetutor.app.forms.BulkRegisterDialog;
import sourcetutor.app.views.AnalysisView;
import sourcetutor.app.views.DefinitionView;
import sourcetutor.app.views.ExportView;
import sourcetutor.app.views.GenerateView;
import sourcetutor.app.views.ReaderView;
import sourcetutor.app.views.RegisterView;
import sourcetutor.app.views.SourceBrowserView;
import sourcetutor.app.views.ViewBase;
import sourcetutor.core.data.ConnectionStrings;
import sourcetutor.core.services.AppServices;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.Map;

/**
 * メイン画面。上に「いまの定義」の帯、真ん中に 7 つのタブ、下にステータスバー。
 *
 * ⑦ 定義の更新は ①→④→⑥ の流れから外れているので、タブを探さなくても見つかるよう、
 * どのタブにいても見える帯に件数と最終取得日時、［⑦ 最新の仕様を公式から取り込む］を置く。
 */
public final class MainFrame extends JFrame {
    private final AppServices services;
    private final AppState state = new AppState();
    private final JTabbedPane tabs = new JTabbedPane();
    private final Map<AppState.Tab, ViewBase> views = new EnumMap<>(AppState.Tab.class);
    private final JLabel definitionText = UiTheme.label(" ");
    private final JLabel status = UiTheme.subLabel(" ");
    private final RegisterView register;

    public MainFrame(AppServices services) {
        super("ソースコード解説手順書ジェネレーター (Java版)");
        this.services = services;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setIconImages(AppIcon.images());

        register = new RegisterView(services, state);
        views.put(AppState.Tab.REGISTER, register);
        views.put(AppState.Tab.BROWSE, new SourceBrowserView(services, state));
        views.put(AppState.Tab.ANALYSIS, new AnalysisView(services, state));
        views.put(AppState.Tab.GENERATE, new GenerateView(services, state));
        views.put(AppState.Tab.READ, new ReaderView(services, state));
        views.put(AppState.Tab.EXPORT, new ExportView(services, state));
        views.put(AppState.Tab.DEFINITIONS, new DefinitionView(services, state));
        for (var e : views.entrySet()) tabs.addTab(e.getKey().title(), e.getValue());
        tabs.setFont(UiTheme.BOLD);

        var definitionBar = new JPanel(new BorderLayout(10, 0));
        definitionBar.setBackground(UiTheme.PRIMARY_LIGHT);
        definitionBar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER), UiTheme.padding(6, 12, 6, 12)));
        var toDefinitions = UiTheme.primaryButton("⑦ 最新の仕様を公式から取り込む");
        toDefinitions.addActionListener(e -> showTab(AppState.Tab.DEFINITIONS));
        definitionBar.add(definitionText, BorderLayout.CENTER);
        definitionBar.add(toDefinitions, BorderLayout.EAST);

        var statusBar = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER), UiTheme.padding(3, 10, 3, 10)));
        statusBar.add(status, BorderLayout.CENTER);
        statusBar.add(UiTheme.subLabel("接続先: " + ConnectionStrings.describe(services.db.connectionString())), BorderLayout.EAST);

        var root = new JPanel(new BorderLayout());
        root.add(definitionBar, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(statusBar, BorderLayout.SOUTH);
        setContentPane(root);
        setJMenuBar(menu());

        state.onTabRequested(this::showTab);
        state.onStatus(text -> status.setText(text));
        state.onDataChanged(() -> {
            for (var v : views.values()) v.onDataChanged();
        });
        state.onDefinitionsChanged(this::refreshDefinitionBar);
        tabs.addChangeListener(e -> {
            var view = (ViewBase) tabs.getSelectedComponent();
            if (view != null) view.onNavigatedTo();
        });

        setSize(new Dimension(1440, 900));
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        refreshDefinitionBar();
        register.onNavigatedTo();
    }

    public AppState state() {
        return state;
    }

    public ViewBase view(AppState.Tab tab) {
        return views.get(tab);
    }

    public JTabbedPane tabs() {
        return tabs;
    }

    /** タブを開く（同じタブが選ばれていても読み直す）。 */
    public void showTab(AppState.Tab tab) {
        var view = views.get(tab);
        if (tabs.getSelectedComponent() == view) view.onNavigatedTo();
        else tabs.setSelectedComponent(view);
    }

    /** 上の帯を書き直す。 */
    public void refreshDefinitionBar() {
        try {
            definitionText.setText(DefinitionView.describeCurrent(services.definitions.getKeywords(), services.definitions.getFeatures(),
                    services.definitions.lastFetchedAt()));
        } catch (Exception ex) {
            definitionText.setText("いまの定義を読めませんでした: " + ex.getMessage());
        }
    }

    private JMenuBar menu() {
        var bar = new JMenuBar();
        var file = new JMenu("ファイル(F)");
        file.setMnemonic(KeyEvent.VK_F);
        var exit = new JMenuItem("終了(X)");
        exit.addActionListener(e -> dispose());
        file.add(exit);
        var tools = new JMenu("ツール(T)");
        tools.setMnemonic(KeyEvent.VK_T);
        var bulk = new JMenuItem("一括登録…");
        bulk.addActionListener(e -> {
            var d = new BulkRegisterDialog(this, services, true);
            d.setVisible(true);
            state.notifyDataChanged();
            if (d.goToGenerate()) {
                if (d.lastRegisteredId() != null) state.selectProject(d.lastRegisteredId());
                showTab(AppState.Tab.GENERATE);
            }
        });
        var defs = new JMenuItem("⑦ 最新の仕様を公式から取り込む");
        defs.addActionListener(e -> showTab(AppState.Tab.DEFINITIONS));
        var reset = new JMenuItem("すべて消して初期状態に戻す…");
        reset.addActionListener(e -> {
            // 消したあとに ① の一覧も片付けるので、① へ移動してから同じ処理を呼ぶ
            showTab(AppState.Tab.REGISTER);
            register.openReset();
        });
        tools.add(bulk);
        tools.add(defs);
        tools.addSeparator();
        tools.add(reset);
        var help = new JMenu("ヘルプ(H)");
        var about = new JMenuItem("このアプリについて");
        about.addActionListener(e -> JOptionPane.showMessageDialog(this,
                "ソースコード解説手順書ジェネレーター (Java版) 1.0\n\nJava（Maven）のソースを読み込んで、VS Code + Maven + JDK で\nゼロから作り直す手順書を作ります。\n\n"
                        + "Java " + Runtime.version() + " / 接続先 " + ConnectionStrings.describe(services.db.connectionString()),
                "このアプリについて", JOptionPane.INFORMATION_MESSAGE));
        help.add(about);
        bar.add(file);
        bar.add(tools);
        bar.add(help);
        return bar;
    }
}
