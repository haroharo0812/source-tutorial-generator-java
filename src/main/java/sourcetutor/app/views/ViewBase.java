package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.UiTheme;
import sourcetutor.core.services.AppServices;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.sql.SQLException;
import java.util.concurrent.CancellationException;

/**
 * 7 つのタブの共通の土台。中身（content）と、一番下の「次にやること」の帯を持つ。
 *
 * 登録しただけでは手順書は出てこない（① 登録 → ④ 生成 → ⑥ 書き出し は別の操作）。
 * タブの名前だけでは次にどれを押すかが分からないので、どのタブも同じ位置・同じ色の帯に、次へ進むボタンを置く。
 */
public abstract class ViewBase extends JPanel {
    protected final AppServices services;
    protected final AppState state;
    protected final JPanel content = new JPanel(new BorderLayout(8, 8));
    private final JLabel nextText = new JLabel(" ");
    private final JPanel nextButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

    protected ViewBase(AppServices services, AppState state) {
        super(new BorderLayout());
        this.services = services;
        this.state = state;
        setBackground(UiTheme.SURFACE);
        content.setOpaque(false);
        content.setBorder(UiTheme.padding(10, 12, 8, 12));
        add(content, BorderLayout.CENTER);

        var bar = new JPanel(new BorderLayout(10, 0));
        bar.setBackground(UiTheme.NEXT_BAR);
        bar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER), UiTheme.padding(8, 14, 8, 14)));
        var head = new JLabel("次にやること");
        head.setFont(UiTheme.BOLD);
        head.setForeground(UiTheme.PRIMARY_DARK);
        nextText.setFont(UiTheme.BASE);
        var left = new JPanel(new BorderLayout(10, 0));
        left.setOpaque(false);
        left.add(head, BorderLayout.WEST);
        left.add(nextText, BorderLayout.CENTER);
        nextButtons.setOpaque(false);
        bar.add(left, BorderLayout.CENTER);
        bar.add(nextButtons, BorderLayout.EAST);
        add(bar, BorderLayout.SOUTH);
    }

    /** 帯の文言とボタンを差し替える。 */
    protected void setNextStep(String text, JButton... buttons) {
        nextText.setText(text);
        nextButtons.removeAll();
        for (var b : buttons) nextButtons.add(b);
        nextButtons.revalidate();
        nextButtons.repaint();
    }

    protected void setNextText(String text) {
        nextText.setText(text);
    }

    /** そのタブへ移動するボタン（帯に置く）。 */
    protected JButton goButton(String text, AppState.Tab tab) {
        var b = UiTheme.primaryButton(text);
        b.addActionListener(e -> state.requestTab(tab));
        return b;
    }

    private final java.util.List<sourcetutor.app.controls.ProgressPanel> progressPanels = new java.util.ArrayList<>();

    /** 時間のかかる処理の表示を登録する（{@link #busy()} で処理中かどうかを返すため）。 */
    protected void track(sourcetutor.app.controls.ProgressPanel panel) {
        progressPanels.add(panel);
    }

    /** 裏で処理が動いているか。 */
    public boolean busy() {
        for (var p : progressPanels) if (p.isBusy()) return true;
        return false;
    }

    /** タブに移動してきたとき（表示を読み直し、次に押すボタンへフォーカスを移す）。 */
    public void onNavigatedTo() {
    }

    /** 登録・生成などでデータが変わったとき。 */
    public void onDataChanged() {
    }

    protected void showError(String title, Throwable ex) {
        if (ex instanceof CancellationException) {
            state.status("中止しました。");
            return;
        }
        var msg = ex instanceof SQLException sql ? sourcetutor.core.data.Database.explain(sql)
                : ex.getMessage() == null ? ex.toString() : ex.getMessage();
        JOptionPane.showMessageDialog(this, msg, title, JOptionPane.ERROR_MESSAGE);
        state.status(title + ": " + msg.lines().findFirst().orElse(""));
    }

    protected boolean confirm(String message, String title) {
        return JOptionPane.showConfirmDialog(this, message, title, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    protected void info(String message, String title) {
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.INFORMATION_MESSAGE);
    }

    /** 中身の部品を白い背景にそろえる。 */
    protected static void white(Component c) {
        c.setBackground(Color.WHITE);
    }
}
