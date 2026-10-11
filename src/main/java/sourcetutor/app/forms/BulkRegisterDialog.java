package sourcetutor.app.forms;

import sourcetutor.app.UiTheme;
import sourcetutor.app.controls.ProgressPanel;
import sourcetutor.core.models.BulkModels.Candidate;
import sourcetutor.core.models.BulkModels.Result;
import sourcetutor.core.services.AppServices;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 一括登録: 親フォルダーの下にある Maven プロジェクトを探して、まとめて登録する。
 * 1 件ずつ独立して登録し、失敗しても止めずに次へ進む。中止しても、それまでに登録した分は残る。
 */
public final class BulkRegisterDialog extends JDialog {
    private final AppServices services;
    private final JTextField parent = new JTextField(46);
    private final JSpinner depth = new JSpinner(new SpinnerNumberModel(1, 1, 5, 1));
    private final JButton browse = UiTheme.button("参照…");
    private final JButton search = UiTheme.primaryButton("候補を探す");
    private final JButton register = UiTheme.primaryButton("選んだ候補を登録する");
    private final JButton toGenerate = UiTheme.primaryButton("④ 手順書を作る へ進む");
    private final JButton close = UiTheme.button("閉じる");
    private final JTextArea reason = UiTheme.note("");
    private final JTextArea results = UiTheme.readOnlyText();
    private final ProgressPanel progress = new ProgressPanel();
    private final CandidateModel model = new CandidateModel();
    private final JTable table = new JTable(model);
    private boolean goToGenerate;
    private Integer lastRegisteredId;

    /**
     * @param fromMainWindow メイン画面から開いたか（--bulk の単独起動では ④ へ進むボタンを出さない）
     */
    public BulkRegisterDialog(Window owner, AppServices services, boolean fromMainWindow) {
        super(owner, "一括登録（親フォルダーの下の Maven プロジェクトをまとめて登録）", ModalityType.APPLICATION_MODAL);
        this.services = services;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        var root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(UiTheme.padding(12, 12, 12, 12));
        root.setBackground(UiTheme.SURFACE);
        setContentPane(root);

        var form = new JPanel(new BorderLayout(0, 4));
        form.setOpaque(false);
        form.add(UiTheme.row(UiTheme.label("親フォルダー"), parent, browse, UiTheme.label("探す深さ"), depth, search), BorderLayout.NORTH);
        form.add(UiTheme.note("直下に pom.xml があるフォルダーを 1 プロジェクトとみなし、その下は探しません。"
                + "pom.xml が無いフォルダーは、深さの分だけ子を先に探します（子が候補になれば親は候補にしません）。登録済みのフォルダーは最初からチェックを外しています。"), BorderLayout.CENTER);
        root.add(UiTheme.section("候補を探す", form), BorderLayout.NORTH);

        UiTheme.styleTable(table);
        table.setAutoCreateRowSorter(false);
        int[] widths = {40, 220, 110, 520, 220};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, UiTheme.section("候補（チェックしたものを登録）", UiTheme.scroll(table)),
                UiTheme.section("結果", UiTheme.scroll(results)));
        split.setResizeWeight(0.65);
        split.setBorder(null);
        root.add(split, BorderLayout.CENTER);

        var bottom = new JPanel(new BorderLayout(8, 4));
        bottom.setOpaque(false);
        bottom.add(UiTheme.row(register), BorderLayout.WEST);
        bottom.add(progress, BorderLayout.CENTER);
        bottom.add(reason, BorderLayout.SOUTH);
        var next = new JPanel(new BorderLayout(8, 0));
        next.setBackground(UiTheme.NEXT_BAR);
        next.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.BORDER), UiTheme.padding(6, 10, 6, 10)));
        var head = new JLabel("次にやること　登録が終わったら、④ で手順書を作ります。");
        head.setFont(UiTheme.BOLD);
        head.setForeground(UiTheme.PRIMARY_DARK);
        next.add(head, BorderLayout.CENTER);
        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        if (fromMainWindow) buttons.add(toGenerate);
        buttons.add(close);
        next.add(buttons, BorderLayout.EAST);
        var south = new JPanel(new BorderLayout(0, 8));
        south.setOpaque(false);
        south.add(bottom, BorderLayout.NORTH);
        south.add(next, BorderLayout.SOUTH);
        root.add(south, BorderLayout.SOUTH);

        browse.addActionListener(e -> {
            var chooser = new JFileChooser(parent.getText().isBlank() ? null : parent.getText());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) parent.setText(chooser.getSelectedFile().getAbsolutePath());
        });
        search.addActionListener(e -> runSearch());
        register.addActionListener(e -> runRegister());
        toGenerate.addActionListener(e -> {
            goToGenerate = true;
            dispose();
        });
        close.addActionListener(e -> dispose());
        model.addTableModelListener(e -> updateButtons());

        setSize(new Dimension(1160, 720));
        setMinimumSize(new Dimension(900, 560));
        setLocationRelativeTo(owner);
        updateButtons();
    }

    public boolean goToGenerate() {
        return goToGenerate;
    }

    public Integer lastRegisteredId() {
        return lastRegisteredId;
    }

    /** 親フォルダーを入れて候補を探す（撮影用）。 */
    public void presetAndSearch(String folder) {
        parent.setText(folder);
        runSearch();
    }

    private void runSearch() {
        var folder = parent.getText().strip();
        if (folder.isEmpty()) return;
        int d = (Integer) depth.getValue();
        var options = services.registration.loadScanOptions();
        progress.run("候補を探しています…", (p, cancel) -> services.bulk.findCandidates(Path.of(folder), d, options), list -> {
            model.setRows(list);
            progress.idle("候補が " + list.size() + " 件見つかりました（登録済み " + list.stream().filter(c -> c.alreadyRegistered).count() + " 件）。");
        }, ex -> {
            progress.idle("探せませんでした。");
            results.setText("候補を探せませんでした: " + ex.getMessage());
        }, this::updateButtons);
        updateButtons();
    }

    private void runRegister() {
        var options = services.registration.loadScanOptions();
        var list = new ArrayList<>(model.rows);
        results.setText("");
        progress.run("登録しています…", (p, cancel) -> services.bulk.registerAll(list, options, pr -> p.accept(pr.toString()), cancel), res -> {
            var sb = new StringBuilder();
            int ok = 0;
            for (Result r : res) {
                if (r.succeeded) {
                    ok++;
                    lastRegisteredId = r.projectId;
                }
                sb.append(r.succeeded ? "成功　" : r.skipped ? "見送り　" : "失敗　").append(r.projectName).append("　").append(r.message).append('\n');
            }
            results.setText("登録 " + ok + " 件 / 対象 " + res.size() + " 件\n" + sb);
            progress.idle("登録が終わりました（成功 " + ok + " 件）。");
            for (var c : model.rows) if (c.selected) {
                c.selected = false;
                c.alreadyRegistered = true;
                c.note = "登録しました";
            }
            model.fireTableDataChanged();
        }, ex -> {
            progress.idle("登録できませんでした。");
            results.setText("登録できませんでした: " + ex.getMessage());
        }, this::updateButtons);
        updateButtons();
    }

    private void updateButtons() {
        boolean busy = progress.isBusy();
        long selected = model.rows.stream().filter(c -> c.selected).count();
        search.setEnabled(!busy);
        register.setEnabled(!busy && selected > 0);
        toGenerate.setEnabled(!busy && lastRegisteredId != null);
        reason.setText(busy ? "処理中です（［中止］で止められます。それまでに登録した分は残ります）。"
                : model.rows.isEmpty() ? "［選んだ候補を登録する］は、［候補を探す］で候補が見つかると押せるようになります。"
                : selected == 0 ? "登録する候補にチェックを入れてください。"
                : selected + " 件を登録します。1 件ずつ独立して登録し、失敗しても次へ進みます。");
    }

    /** 候補の表（チェック欄つき）。 */
    private static final class CandidateModel extends AbstractTableModel {
        final List<Candidate> rows = new ArrayList<>();
        private final String[] names = {"登録", "プロジェクト名", "見つけ方", "フォルダー", "備考"};

        void setRows(List<Candidate> list) {
            rows.clear();
            rows.addAll(list);
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return names.length; }
        @Override public String getColumnName(int c) { return names[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { return c == 0 || c == 1; }

        @Override
        public Object getValueAt(int r, int c) {
            var x = rows.get(r);
            return switch (c) {
                case 0 -> x.selected;
                case 1 -> x.projectName;
                case 2 -> x.kind.label();
                case 3 -> x.path;
                default -> x.note;
            };
        }

        @Override
        public void setValueAt(Object value, int r, int c) {
            var x = rows.get(r);
            if (c == 0) x.selected = (Boolean) value;
            if (c == 1) x.projectName = String.valueOf(value);
            fireTableRowsUpdated(r, r);
        }
    }
}
