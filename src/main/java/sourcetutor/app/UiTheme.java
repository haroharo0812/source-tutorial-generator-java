package sourcetutor.app;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.plaf.FontUIResource;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 画面共通の色・フォント・部品の作り方。
 *
 * フォントの大きさは Windows と同じポイント数で指定する。Java は 72dpi で計算するため、
 * {@link #font(String, float, int)} で 96dpi 相当（×96/72）に直して作る。
 * 等幅のフォントは Consolas だと日本語が出ない（フォールバックしない）ので、日本語を持つ等幅を選ぶ。
 */
public final class UiTheme {
    private UiTheme() { }

    public static final Color PRIMARY = new Color(31, 95, 139);
    public static final Color PRIMARY_DARK = new Color(20, 66, 99);
    public static final Color PRIMARY_LIGHT = new Color(232, 241, 248);
    public static final Color ACCENT = new Color(0, 128, 110);
    public static final Color DANGER = new Color(176, 40, 40);
    public static final Color WARNING_BG = new Color(255, 248, 225);
    public static final Color WARNING_FG = new Color(138, 109, 31);
    public static final Color SURFACE = new Color(247, 248, 250);
    public static final Color BORDER = new Color(212, 218, 226);
    public static final Color TEXT = new Color(32, 38, 46);
    public static final Color TEXT_SUB = new Color(100, 108, 118);
    public static final Color NEXT_BAR = new Color(226, 238, 247);

    private static final String UI_FAMILY = pick("Yu Gothic UI", "Meiryo UI", "Meiryo", Font.DIALOG);
    private static final String MONO_FAMILY = pick("BIZ UDGothic", "BIZ UDゴシック", "MS Gothic", "ＭＳ ゴシック", Font.MONOSPACED);

    public static final Font BASE = font(UI_FAMILY, 9.5f, Font.PLAIN);
    public static final Font BOLD = font(UI_FAMILY, 9.5f, Font.BOLD);
    public static final Font SMALL = font(UI_FAMILY, 9f, Font.PLAIN);
    public static final Font HEADING = font(UI_FAMILY, 13f, Font.BOLD);
    public static final Font TITLE = font(UI_FAMILY, 11f, Font.BOLD);
    public static final Font MONO = font(MONO_FAMILY, 10f, Font.PLAIN);

    /** ポイント数で作る（×96/72）。 */
    public static Font font(String family, float points, int style) {
        return new Font(family, style, 1).deriveFont(style, points * 96f / 72f);
    }

    /** 候補のうち、このパソコンにある最初のフォント。 */
    static String pick(String... families) {
        var installed = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (var f : families) if (installed.contains(f)) return f;
        return families[families.length - 1];
    }

    public static String monoFamily() {
        return MONO_FAMILY;
    }

    /** 起動時に 1 回呼ぶ。 */
    public static void install() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 既定の見た目のまま
        }
        var keys = new ArrayList<Object>();
        var e = UIManager.getDefaults().keys();
        while (e.hasMoreElements()) keys.add(e.nextElement());
        for (var k : keys) {
            if (UIManager.get(k) instanceof FontUIResource) UIManager.put(k, new FontUIResource(BASE));
        }
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder(1, 4, 1, 4));
        UIManager.put("OptionPane.yesButtonText", "はい(Y)");
        UIManager.put("OptionPane.noButtonText", "いいえ(N)");
        UIManager.put("OptionPane.cancelButtonText", "キャンセル");
        UIManager.put("OptionPane.okButtonText", "OK");
        UIManager.put("FileChooser.cancelButtonText", "キャンセル");
        javax.swing.ToolTipManager.sharedInstance().setDismissDelay(15000);
    }

    // =====================================================================
    // 部品
    // =====================================================================

    /** 青い主ボタン。押せないときは灰色にする（色を塗ったボタンは無効でも押せそうに見えるため）。 */
    public static JButton primaryButton(String text) {
        var b = new JButton(text);
        b.setFont(BOLD);
        b.setForeground(Color.WHITE);
        b.setBackground(PRIMARY);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setMargin(new Insets(6, 14, 6, 14));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addPropertyChangeListener("enabled", ev -> {
            b.setBackground(b.isEnabled() ? PRIMARY : new Color(190, 198, 206));
            b.setForeground(b.isEnabled() ? Color.WHITE : new Color(245, 245, 245));
        });
        return b;
    }

    /** 普通のボタン。 */
    public static JButton button(String text) {
        var b = new JButton(text);
        b.setFont(BASE);
        b.setMargin(new Insets(4, 10, 4, 10));
        return b;
    }

    /** 危ない操作のボタン（赤い文字）。 */
    public static JButton dangerButton(String text) {
        var b = button(text);
        b.setForeground(DANGER);
        return b;
    }

    public static JLabel label(String text) {
        var l = new JLabel(text);
        l.setFont(BASE);
        l.setForeground(TEXT);
        return l;
    }

    public static JLabel subLabel(String text) {
        var l = new JLabel(text);
        l.setFont(SMALL);
        l.setForeground(TEXT_SUB);
        return l;
    }

    public static JLabel heading(String text) {
        var l = new JLabel(text);
        l.setFont(HEADING);
        l.setForeground(PRIMARY_DARK);
        return l;
    }

    /** 押せない理由などを出す、折り返す文字。 */
    public static JTextArea note(String text) {
        var t = new JTextArea(text);
        t.setEditable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(false);
        t.setOpaque(false);
        t.setFont(SMALL);
        t.setForeground(TEXT_SUB);
        t.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        t.setFocusable(false);
        return t;
    }

    /** 読み取り専用の複数行テキスト（スクロール付き）。 */
    public static JTextArea readOnlyText() {
        var t = new JTextArea();
        t.setEditable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(false);
        t.setFont(BASE);
        t.setMargin(new Insets(6, 8, 6, 8));
        return t;
    }

    public static JScrollPane scroll(JComponent c) {
        var s = new JScrollPane(c);
        s.setBorder(BorderFactory.createLineBorder(BORDER));
        s.getVerticalScrollBar().setUnitIncrement(18);
        return s;
    }

    /** 枠と見出し付きの入れ物。 */
    public static JPanel section(String title, JComponent body) {
        var p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(8, 10, 10, 10)));
        if (title != null) {
            var h = new JLabel(title);
            h.setFont(TITLE);
            h.setForeground(PRIMARY_DARK);
            p.add(h, BorderLayout.NORTH);
        }
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    public static Border padding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    /** 横に並べる入れ物（左寄せ）。 */
    public static JPanel row(JComponent... items) {
        var p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        p.setOpaque(false);
        for (var c : items) p.add(c);
        return p;
    }

    /** 表の見た目をそろえる。 */
    public static void styleTable(JTable table) {
        table.setFont(BASE);
        table.setRowHeight(Math.round(BASE.getSize2D() * 1.75f));
        table.getTableHeader().setFont(BOLD);
        table.getTableHeader().setReorderingAllowed(false);
        table.setFillsViewportHeight(true);
        table.setGridColor(new Color(232, 236, 240));
        table.setShowVerticalLines(false);
        table.setSelectionBackground(PRIMARY_LIGHT);
        table.setSelectionForeground(TEXT);
        table.setAutoCreateRowSorter(true);
    }

    /** 数値を右寄せで出す描き方。 */
    public static DefaultTableCellRenderer rightRenderer() {
        var r = new DefaultTableCellRenderer();
        r.setHorizontalAlignment(SwingConstants.RIGHT);
        return r;
    }

    /** 文字列を 1 行に収まる長さで切る。 */
    public static String ellipsis(String s, int max) {
        if (s == null) return "";
        var one = s.replace('\n', ' ');
        return one.length() <= max ? one : one.substring(0, max - 1) + "…";
    }

    /** 件数の書式（3 桁区切り）。 */
    public static String n(long value) {
        return String.format("%,d", value);
    }

    /** リストを ; でつなぐ。 */
    public static String join(List<String> list) {
        return String.join("; ", list);
    }
}
