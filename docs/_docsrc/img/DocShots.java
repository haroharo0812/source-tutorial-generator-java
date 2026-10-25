import sourcetutor.app.AppState;
import sourcetutor.app.MainFrame;
import sourcetutor.app.UiTheme;
import sourcetutor.app.views.AnalysisView;
import sourcetutor.app.views.DefinitionView;
import sourcetutor.app.views.RegisterView;
import sourcetutor.core.data.AppConfig;
import sourcetutor.core.services.AppServices;

import javax.imageio.ImageIO;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 機能説明書用の追加撮影 (アプリのソースは変更しない。既存の --shots で撮っていない下位タブとメニューを撮る)。
 *   java -cp "target\source-tutorial-generator.jar;target\lib\*" -Djava.library.path=native DocShots.java <出力フォルダー> <読み込むフォルダー>
 * DB は読むだけ (① は読み込んで解析するだけで登録しない)。
 */
public class DocShots {
    static MainFrame frame;

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        String source = args[1];
        Files.createDirectories(out);
        var services = new AppServices(AppConfig.load().connectionString());
        SwingUtilities.invokeAndWait(() -> {
            UiTheme.install();
            frame = new MainFrame(services);
            frame.setVisible(true);
        });
        Thread.sleep(2000);
        // 素材のプロジェクトを選ぶ
        var list = services.projects.list();
        Integer pid = null;
        for (var p : list) if (p.projectName.equals("ExpenseAccountingJava")) pid = p.projectId;
        final Integer projectId = pid;
        if (projectId != null) ui(() -> frame.state().selectProject(projectId));

        // ① 読み込んで解析 → 概要・ログ
        ui(() -> {
            frame.showTab(AppState.Tab.REGISTER);
            var v = (RegisterView) frame.view(AppState.Tab.REGISTER);
            v.preset(source, Path.of(source).getFileName().toString());
            v.runScan();
        });
        waitIdle(AppState.Tab.REGISTER);
        var rt = (JTabbedPane) field(frame.view(AppState.Tab.REGISTER), "resultTabs");
        ui(() -> rt.setSelectedIndex(1));
        Thread.sleep(600);
        shot(out, "01_register_summary.png");
        ui(() -> rt.setSelectedIndex(2));
        Thread.sleep(600);
        shot(out, "01_register_log.png");

        // ③ 解析結果の全下位タブ
        ui(() -> frame.showTab(AppState.Tab.ANALYSIS));
        waitIdle(AppState.Tab.ANALYSIS);
        String[] an = {"03_analysis_summary.png", "03_analysis_deps.png", null, "03_analysis_generated.png", null, "03_analysis_features.png"};
        for (int i = 0; i < an.length; i++) {
            if (an[i] == null) continue;
            final int k = i;
            ui(() -> ((AnalysisView) frame.view(AppState.Tab.ANALYSIS)).selectTab(k));
            Thread.sleep(600);
            shot(out, an[i]);
        }

        // ⑦ キーワード・API
        ui(() -> frame.showTab(AppState.Tab.DEFINITIONS));
        Thread.sleep(1500);
        ui(() -> ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).selectTab(3));
        Thread.sleep(600);
        shot(out, "07_definitions_keywords.png");

        // ツール メニュー
        ui(() -> frame.showTab(AppState.Tab.REGISTER));
        Thread.sleep(500);
        ui(() -> frame.getJMenuBar().getMenu(1).doClick());
        Thread.sleep(800);
        shot(out, "10_menu_tools.png");
        ui(() -> frame.getJMenuBar().getMenu(1).setPopupMenuVisible(false));
        ui(() -> frame.getJMenuBar().getMenu(2).doClick());
        Thread.sleep(800);
        shot(out, "10_menu_help.png");

        SwingUtilities.invokeLater(() -> { frame.dispose(); System.exit(0); });
    }

    static Object field(Object o, String name) throws Exception {
        var f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    static void waitIdle(AppState.Tab tab) throws Exception {
        Thread.sleep(800);
        long end = System.currentTimeMillis() + 300_000;
        while (System.currentTimeMillis() < end) {
            var busy = new boolean[]{true};
            SwingUtilities.invokeAndWait(() -> busy[0] = frame.view(tab).busy());
            if (!busy[0]) break;
            Thread.sleep(300);
        }
        Thread.sleep(800);
    }

    static void ui(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    static void shot(Path out, String name) throws Exception {
        var img = new BufferedImage[1];
        ui(() -> {
            var root = frame.getRootPane();
            root.validate();
            var b = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
            var g = b.createGraphics();
            root.printAll(g);
            g.dispose();
            img[0] = b;
        });
        ImageIO.write(img[0], "png", out.resolve(name).toFile());
        System.out.println("saved " + name);
    }
}
