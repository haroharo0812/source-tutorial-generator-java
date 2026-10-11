package sourcetutor.app.forms;

import sourcetutor.app.UiTheme;
import sourcetutor.core.services.AppServices;
import sourcetutor.core.services.MaintenanceService;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.List;

/**
 * 全消去の確認画面。いまの件数と「消えるもの／残るもの」を見せ、
 * 「元に戻せないことを理解した」にチェックを入れるまで実行ボタンを押せなくする。
 */
public final class ResetDatabaseDialog extends JDialog {
    private static final List<String> REMOVED = List.of("t_project", "t_source_file", "t_code_element", "t_file_dependency",
            "t_project_package", "t_scan_log", "t_tutorial", "t_tutorial_step", "t_tutorial_term");
    private static final List<String> OPTIONAL = List.of("m_language_keyword", "m_language_feature", "t_definition_update_log");

    private final AppServices services;
    private final JCheckBox includeDefinitions = new JCheckBox("⑦ で取り込んだ公式の定義も消す（取り直しには通信と数分かかります）", false);
    private final JCheckBox understood = new JCheckBox("元に戻せないことを理解しました", false);
    private final JButton execute = UiTheme.primaryButton("すべて消して初期状態に戻す");
    private final JButton cancel = UiTheme.button("やめる");
    private final DefaultTableModel model = new DefaultTableModel(new Object[]{"表", "内容", "いまの件数", "どうなるか"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private boolean done;

    public ResetDatabaseDialog(Window owner, AppServices services) {
        super(owner, "すべて消して初期状態に戻す", ModalityType.APPLICATION_MODAL);
        this.services = services;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        var root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(UiTheme.padding(12, 12, 12, 12));
        root.setBackground(UiTheme.SURFACE);
        setContentPane(root);
        root.add(UiTheme.note("登録したソースと、そこから作った手順書をまとめて消し、データベースを setup-database.ps1 の直後と同じ状態に戻します。"
                + "マスタ（設定・作り方のテンプレート・用語集・定義の取得元）は残ります。書き出したファイルは消えません。"), BorderLayout.NORTH);
        UiTheme.styleTable(table);
        int[] widths = {200, 260, 90, 260};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(2).setCellRenderer(UiTheme.rightRenderer());
        root.add(UiTheme.scroll(table), BorderLayout.CENTER);
        var checks = new JPanel(new GridLayout(0, 1, 0, 2));
        checks.setOpaque(false);
        includeDefinitions.setOpaque(false);
        understood.setOpaque(false);
        understood.setForeground(UiTheme.DANGER);
        checks.add(includeDefinitions);
        checks.add(understood);
        var south = new JPanel(new BorderLayout(0, 8));
        south.setOpaque(false);
        south.add(checks, BorderLayout.CENTER);
        south.add(UiTheme.row(execute, cancel), BorderLayout.SOUTH);
        root.add(south, BorderLayout.SOUTH);

        includeDefinitions.addActionListener(e -> load());
        understood.addActionListener(e -> execute.setEnabled(understood.isSelected()));
        execute.addActionListener(e -> run());
        cancel.addActionListener(e -> dispose());
        execute.setEnabled(false);
        setSize(new Dimension(900, 640));
        setLocationRelativeTo(owner);
        load();
    }

    public boolean done() {
        return done;
    }

    private void load() {
        model.setRowCount(0);
        try {
            var counts = services.maintenance.counts();
            for (var e : counts.entrySet()) {
                var table = e.getKey();
                String what;
                if (REMOVED.contains(table)) what = "消える";
                else if (OPTIONAL.contains(table)) what = includeDefinitions.isSelected() ? "消える（チェックしたため）" : "残る（チェックすると消える）";
                else what = "残る（マスタ）";
                model.addRow(new Object[]{table, MaintenanceService.describe(table), UiTheme.n(e.getValue()), what});
            }
        } catch (Exception ex) {
            model.addRow(new Object[]{"（読めません）", ex.getMessage(), "", ""});
        }
    }

    private void run() {
        try {
            int n = services.maintenance.resetAll(includeDefinitions.isSelected());
            done = true;
            JOptionPane.showMessageDialog(this, "消しました（プロジェクト " + n + " 件）。初期状態に戻りました。", "完了", JOptionPane.INFORMATION_MESSAGE);
            dispose();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "消せませんでした: " + ex.getMessage(), "エラー", JOptionPane.ERROR_MESSAGE);
        }
    }
}
