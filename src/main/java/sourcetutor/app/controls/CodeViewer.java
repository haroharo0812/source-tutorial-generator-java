package sourcetutor.app.controls;

import sourcetutor.app.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.text.BadLocationException;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;

/** 行番号つきのコード表示（読み取り専用）。日本語を含むので、日本語を持つ等幅のフォントで出す。 */
public final class CodeViewer extends JScrollPane {
    private final JTextArea area = new JTextArea();
    private final Gutter gutter = new Gutter();

    public CodeViewer() {
        area.setEditable(false);
        area.setFont(UiTheme.MONO);
        area.setTabSize(4);
        area.setMargin(new Insets(4, 6, 4, 6));
        area.setLineWrap(false);
        setViewportView(area);
        setRowHeaderView(gutter);
        setBorder(BorderFactory.createLineBorder(UiTheme.BORDER));
        getVerticalScrollBar().setUnitIncrement(18);
    }

    public void setText(String text) {
        area.setText(text == null ? "" : text.replace("\r\n", "\n"));
        area.setCaretPosition(0);
        gutter.revalidate();
        gutter.repaint();
    }

    public String getText() {
        return area.getText();
    }

    public JTextArea area() {
        return area;
    }

    /** 指定の行を見える位置に出す（1 から）。 */
    public void showLine(int line) {
        try {
            int offset = area.getLineStartOffset(Math.max(0, Math.min(area.getLineCount() - 1, line - 1)));
            area.setCaretPosition(offset);
            var r = area.modelToView2D(offset).getBounds();
            r.height = getViewport().getHeight() / 2;
            area.scrollRectToVisible(new Rectangle(0, Math.max(0, r.y - 40), 1, getViewport().getHeight()));
        } catch (BadLocationException ignored) {
            // 範囲外は無視
        }
    }

    /** 行番号の列。 */
    private final class Gutter extends JComponent {
        Gutter() {
            setFont(UiTheme.MONO);
            setBackground(new Color(245, 247, 250));
            setOpaque(true);
        }

        @Override
        public Dimension getPreferredSize() {
            int digits = Math.max(3, String.valueOf(area.getLineCount()).length());
            int w = getFontMetrics(getFont()).charWidth('0') * digits + 14;
            return new Dimension(w, area.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            var g2 = (java.awt.Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var clip = g.getClipBounds();
            g.setColor(getBackground());
            g.fillRect(clip.x, clip.y, clip.width, clip.height);
            g.setColor(new Color(150, 160, 170));
            var fm = g.getFontMetrics();
            int lineHeight = fm.getHeight();
            int top = area.getInsets().top;
            int first = Math.max(0, (clip.y - top) / lineHeight);
            int last = Math.min(area.getLineCount(), (clip.y + clip.height - top) / lineHeight + 1);
            for (int i = first; i < last; i++) {
                var s = String.valueOf(i + 1);
                int y = top + i * lineHeight + fm.getAscent();
                g.drawString(s, getWidth() - fm.stringWidth(s) - 6, y);
            }
        }
    }
}
