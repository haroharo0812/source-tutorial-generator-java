package sourcetutor.app;

import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 一覧を表に出すための汎用の表モデル。列は「見出し・幅・値の取り出し方」で定義する。
 * 選んだ行は {@link #selected(JTable)} で元のオブジェクトとして取り出す（並べ替えていても正しく引ける）。
 */
public final class ListTableModel<T> extends AbstractTableModel {

    /** 列 1 つ。 */
    public record Column<T>(String title, int width, Class<?> type, Function<T, Object> value) {
        public static <T> Column<T> text(String title, int width, Function<T, Object> value) {
            return new Column<>(title, width, String.class, value);
        }

        public static <T> Column<T> number(String title, int width, Function<T, Object> value) {
            return new Column<>(title, width, Integer.class, value);
        }
    }

    private final List<Column<T>> columns;
    private final List<T> rows = new ArrayList<>();

    @SafeVarargs
    public ListTableModel(Column<T>... columns) {
        this.columns = List.of(columns);
    }

    public void setRows(List<T> items) {
        rows.clear();
        if (items != null) rows.addAll(items);
        fireTableDataChanged();
    }

    public List<T> rows() {
        return rows;
    }

    public T row(int modelIndex) {
        return modelIndex < 0 || modelIndex >= rows.size() ? null : rows.get(modelIndex);
    }

    /** 選択している行（無ければ null）。 */
    public T selected(JTable table) {
        int view = table.getSelectedRow();
        if (view < 0) return null;
        return row(table.convertRowIndexToModel(view));
    }

    /** 列の幅を決めて表に付ける。 */
    public JTable createTable() {
        var table = new JTable(this);
        UiTheme.styleTable(table);
        for (int i = 0; i < columns.size(); i++) {
            var c = table.getColumnModel().getColumn(i);
            c.setPreferredWidth(columns.get(i).width());
            if (Number.class.isAssignableFrom(columns.get(i).type())) {
                c.setCellRenderer(UiTheme.rightRenderer());
                // 数の列は広げても読みやすくならないので、伸びすぎないようにする
                c.setMaxWidth(columns.get(i).width() + 50);
            }
        }
        return table;
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return columns.size();
    }

    @Override
    public String getColumnName(int column) {
        return columns.get(column).title();
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return columns.get(columnIndex).type();
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        return columns.get(columnIndex).value().apply(rows.get(rowIndex));
    }
}
