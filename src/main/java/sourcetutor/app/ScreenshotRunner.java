package sourcetutor.app;

import sourcetutor.app.forms.BulkRegisterDialog;
import sourcetutor.app.forms.ResetDatabaseDialog;
import sourcetutor.app.views.AnalysisView;
import sourcetutor.app.views.DefinitionView;
import sourcetutor.app.views.GenerateView;
import sourcetutor.app.views.ReaderView;
import sourcetutor.app.views.RegisterView;
import sourcetutor.app.views.SourceBrowserView;
import sourcetutor.core.services.AppServices;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * --shots で起動したときに、全タブと一括登録・全消去の確認画面を順に開いて PNG に撮る（動作確認用）。
 *
 * 撮るたびに裏の処理（読み込み・解析・生成）が終わるのを待つ。撮影のために作った手順書は最後に消す。
 * 環境変数 SOURCETUTOR_SHOTS_SOURCE で、① に入れて読み込むフォルダーを指定できる（無ければ素材の既定の場所）。
 */
public final class ScreenshotRunner extends Thread {
    private final MainFrame frame;
    private final AppServices services;
    private final Path dir;
    private final List<String> written = new ArrayList<>();

    public ScreenshotRunner(MainFrame frame, AppServices services, Path dir) {
        super("screenshot-runner");
        this.frame = frame;
        this.services = services;
        this.dir = dir;
        setDaemon(true);
    }

    @Override
    public void run() {
        Integer createdTutorial = null;
        try {
            Files.createDirectories(dir);
            pause(1500);
            var source = System.getenv().getOrDefault("SOURCETUTOR_SHOTS_SOURCE", "C:\\Users\\HideoA\\Desktop\\Calude\\expense-accounting-java");
            var parent = System.getenv().getOrDefault("SOURCETUTOR_SHOTS_PARENT", Path.of(source).getParent() == null ? source : Path.of(source).getParent().toString());
            // SOURCETUTOR_SHOTS_FETCH=1 なら、最初に ⑦ で公式から実際に取得し（差分を撮る）、反映する
            if ("1".equals(System.getenv("SOURCETUTOR_SHOTS_FETCH"))) {
                ui(() -> {
                    frame.showTab(AppState.Tab.DEFINITIONS);
                    ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).runFetch();
                });
                waitIdle(AppState.Tab.DEFINITIONS);
                shot("07_definitions_diff.png");
                ui(() -> ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).selectTab(2));
                pause(500);
                shot("07_definitions_unknown.png");
                ui(() -> ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).runApply());
                waitIdle(AppState.Tab.DEFINITIONS);
                ui(() -> ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).selectTab(6));
                pause(500);
                shot("07_definitions_history.png");
            }
            Integer found = findProject();
            if (found == null) {
                // まだ何も登録していなければ、素材を登録しておく（② 以降の画面に中身を出すため）
                var analysis = services.registration.scanAndAnalyze(Path.of(source), "ExpenseAccountingJava", services.registration.loadScanOptions(), null, null);
                found = services.registration.register(analysis, "ExpenseAccountingJava", "撮影用", null);
                final Integer registered = found;
                ui(() -> {
                    frame.state().selectProject(registered);
                    frame.state().notifyDataChanged();
                });
            }
            final Integer projectId = found;
            Integer tutorialBefore = latestTutorial(projectId);

            // ① ソース登録: フォルダーを読み込んで解析した状態
            ui(() -> {
                frame.state().selectProject(projectId);
                frame.showTab(AppState.Tab.REGISTER);
                var v = (RegisterView) frame.view(AppState.Tab.REGISTER);
                v.preset(source, Path.of(source).getFileName().toString());
                v.runScan();
            });
            waitIdle(AppState.Tab.REGISTER);
            shot("01_register.png");

            // ② ソース閲覧
            ui(() -> frame.showTab(AppState.Tab.BROWSE));
            pause(800);
            ui(() -> ((SourceBrowserView) frame.view(AppState.Tab.BROWSE)).selectPath("src/main/java/kikan/app/win/FormBase.java"));
            pause(800);
            shot("02_browse.png");

            // ③ 解析結果（作る順番と依存関係）
            ui(() -> frame.showTab(AppState.Tab.ANALYSIS));
            waitIdle(AppState.Tab.ANALYSIS);
            ui(() -> ((AnalysisView) frame.view(AppState.Tab.ANALYSIS)).selectTab(4));
            shot("03_analysis_order.png");
            ui(() -> ((AnalysisView) frame.view(AppState.Tab.ANALYSIS)).selectTab(2));
            shot("03_analysis_maven.png");

            // ④ 手順書を作る（生成して章の一覧を出す）
            ui(() -> {
                frame.showTab(AppState.Tab.GENERATE);
                ((GenerateView) frame.view(AppState.Tab.GENERATE)).runGenerate();
            });
            waitIdle(AppState.Tab.GENERATE);
            shot("04_generate.png");
            var latest = latestTutorial(projectId);
            if (latest != null && !latest.equals(tutorialBefore)) createdTutorial = latest;

            // ⑤ 手順書を読む（ファイルを作る手順を開く）
            ui(() -> frame.showTab(AppState.Tab.READ));
            pause(1500);
            ui(() -> ((ReaderView) frame.view(AppState.Tab.READ)).select(stepIndexOfFile()));
            pause(800);
            shot("05_reader.png");

            // ⑥ 書き出し
            ui(() -> frame.showTab(AppState.Tab.EXPORT));
            pause(800);
            shot("06_export.png");

            // ⑦ 定義の更新（取り込んだキーワード・API と、版ごとの機能）
            ui(() -> frame.showTab(AppState.Tab.DEFINITIONS));
            pause(1500);
            shot("07_definitions.png");
            ui(() -> ((DefinitionView) frame.view(AppState.Tab.DEFINITIONS)).selectTab(4));
            pause(500);
            shot("07_definitions_features.png");

            // 一括登録
            final JDialog[] bulk = new JDialog[1];
            SwingUtilities.invokeLater(() -> {
                bulk[0] = new BulkRegisterDialog(frame, services, true);
                bulk[0].setVisible(true);
            });
            pause(1500);
            ui(() -> ((BulkRegisterDialog) bulk[0]).presetAndSearch(parent));
            waitUntil(() -> bulkIdle(bulk[0]), 300_000);
            pause(800);
            shotOf(bulk[0], "08_bulk.png");
            ui(() -> bulk[0].dispose());

            // 全消去の確認画面（実行はしない）
            final JDialog[] reset = new JDialog[1];
            SwingUtilities.invokeLater(() -> {
                reset[0] = new ResetDatabaseDialog(frame, services);
                reset[0].setVisible(true);
            });
            pause(1500);
            shotOf(reset[0], "09_reset.png");
            ui(() -> reset[0].dispose());

            System.out.println("撮影しました: " + written);
        } catch (Exception ex) {
            ex.printStackTrace();
        } finally {
            if (createdTutorial != null) {
                try {
                    services.tutorials.delete(createdTutorial);
                } catch (Exception ignored) {
                    // 片付けに失敗しても終わる
                }
            }
            SwingUtilities.invokeLater(() -> {
                frame.dispose();
                System.exit(0);
            });
        }
    }

    private Integer findProject() {
        try {
            var list = services.projects.list();
            for (var p : list) if (p.projectName.equals("ExpenseAccountingJava")) return p.projectId;
            return list.isEmpty() ? null : list.getFirst().projectId;
        } catch (Exception ex) {
            return null;
        }
    }

    private Integer latestTutorial(Integer projectId) {
        if (projectId == null) return null;
        try {
            var list = services.tutorials.list(projectId);
            return list.isEmpty() ? null : list.getFirst().tutorialId();
        } catch (Exception ex) {
            return null;
        }
    }

    private int stepIndexOfFile() {
        try {
            var id = frame.state().tutorialId();
            if (id == null) return 0;
            var doc = services.tutorials.load(id);
            for (int i = 0; i < doc.steps.size(); i++) {
                var t = doc.steps.get(i).targetPath;
                if (t != null && t.endsWith("AcceptanceIssueForm.java")) return i;
            }
            for (int i = 0; i < doc.steps.size(); i++) if (doc.steps.get(i).codeBlock != null && doc.steps.get(i).targetPath != null) return i;
        } catch (Exception ignored) {
            // 先頭を出す
        }
        return 0;
    }

    private boolean bulkIdle(JDialog dialog) {
        // 進み具合の表示が消えたら終わり（ProgressPanel の中止ボタンが見えなくなる）
        var found = new boolean[]{false};
        try {
            SwingUtilities.invokeAndWait(() -> found[0] = anyVisibleCancel(dialog.getContentPane()));
        } catch (Exception ex) {
            return true;
        }
        return !found[0];
    }

    private static boolean anyVisibleCancel(Component c) {
        if (c instanceof javax.swing.JButton b && b.getText().equals("中止") && b.isShowing()) return true;
        if (c instanceof java.awt.Container container) {
            for (var child : container.getComponents()) if (anyVisibleCancel(child)) return true;
        }
        return false;
    }

    private void waitIdle(AppState.Tab tab) throws InterruptedException {
        pause(600);
        waitUntil(() -> {
            var busy = new boolean[]{true};
            try {
                SwingUtilities.invokeAndWait(() -> busy[0] = frame.view(tab).busy());
            } catch (Exception ex) {
                return true;
            }
            return !busy[0];
        }, 600_000);
        pause(800);
    }

    private static void waitUntil(java.util.function.BooleanSupplier done, long timeoutMillis) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < end && !done.getAsBoolean()) Thread.sleep(300);
    }

    private static void pause(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    private static void ui(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private void shot(String name) throws Exception {
        shotOf(frame, name);
    }

    private void shotOf(RootPaneContainer window, String name) throws Exception {
        var image = new BufferedImage[1];
        ui(() -> {
            var root = window.getRootPane();
            root.validate();
            var img = new BufferedImage(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), BufferedImage.TYPE_INT_RGB);
            var g = img.createGraphics();
            root.printAll(g);
            g.dispose();
            image[0] = img;
        });
        try {
            ImageIO.write(image[0], "png", dir.resolve(name).toFile());
            written.add(name);
        } catch (IOException ex) {
            System.err.println(name + " を保存できませんでした: " + ex.getMessage());
        }
    }
}
