package sourcetutor.app.controls;

import sourcetutor.app.UiTheme;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 時間のかかる処理の進み具合（プログレスバー・いまの状態・中止ボタン）。
 *
 * 処理は {@link SwingWorker} で裏のスレッドに出し、進み具合と結果だけを画面のスレッドへ戻す。
 * 画面のスレッドで直接回すと、数十秒のあいだ画面が固まって「落ちた」ように見えるため。
 */
public final class ProgressPanel extends JPanel {
    /** 裏で行う処理。 */
    @FunctionalInterface
    public interface Work<T> {
        T run(Consumer<String> progress, AtomicBoolean cancel) throws Exception;
    }

    private final JProgressBar bar = new JProgressBar();
    private final JLabel message = UiTheme.subLabel(" ");
    private final JButton cancelButton = UiTheme.button("中止");
    private AtomicBoolean cancelFlag;
    private boolean busy;

    public ProgressPanel() {
        super(new BorderLayout(8, 0));
        setOpaque(false);
        bar.setPreferredSize(new Dimension(180, 18));
        add(bar, BorderLayout.WEST);
        add(message, BorderLayout.CENTER);
        add(cancelButton, BorderLayout.EAST);
        cancelButton.addActionListener(e -> {
            if (cancelFlag != null) {
                cancelFlag.set(true);
                message.setText("中止しています…（いまの処理の区切りで止まります）");
                cancelButton.setEnabled(false);
            }
        });
        idle(" ");
    }

    public boolean isBusy() {
        return busy;
    }

    /** 待機中の表示。 */
    public void idle(String text) {
        busy = false;
        bar.setIndeterminate(false);
        bar.setValue(0);
        bar.setVisible(false);
        cancelButton.setVisible(false);
        message.setText(text == null || text.isEmpty() ? " " : text);
    }

    public void setMessage(String text) {
        message.setText(text);
    }

    /**
     * 裏で実行する。
     *
     * @param onSuccess 成功したとき（画面のスレッド）
     * @param onError   失敗・中止したとき（画面のスレッド。中止は CancellationException）
     * @param onFinally 成功でも失敗でも最後に（画面のスレッド。null 可）
     */
    public <T> void run(String startMessage, Work<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError, Runnable onFinally) {
        busy = true;
        cancelFlag = new AtomicBoolean(false);
        var flag = cancelFlag;
        bar.setVisible(true);
        bar.setIndeterminate(true);
        cancelButton.setVisible(true);
        cancelButton.setEnabled(true);
        message.setText(startMessage);
        new SwingWorker<T, String>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.run(this::publishMessage, flag);
            }

            private void publishMessage(String m) {
                publish(m);
            }

            @Override
            protected void process(List<String> chunks) {
                if (!chunks.isEmpty() && !flag.get()) message.setText(chunks.getLast());
            }

            @Override
            protected void done() {
                bar.setIndeterminate(false);
                bar.setVisible(false);
                cancelButton.setVisible(false);
                busy = false;
                try {
                    var result = get();
                    if (flag.get() && onError != null) onError.accept(new CancellationException("中止しました。"));
                    else if (onSuccess != null) onSuccess.accept(result);
                } catch (ExecutionException ex) {
                    var cause = ex.getCause() == null ? ex : ex.getCause();
                    if (onError != null) onError.accept(cause);
                } catch (InterruptedException | CancellationException ex) {
                    if (onError != null) onError.accept(ex);
                } finally {
                    if (onFinally != null) onFinally.run();
                }
            }
        }.execute();
    }

    /** 画面のスレッドで実行する（すでに画面のスレッドならそのまま）。 */
    public static void onUi(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) r.run();
        else SwingUtilities.invokeLater(r);
    }
}
