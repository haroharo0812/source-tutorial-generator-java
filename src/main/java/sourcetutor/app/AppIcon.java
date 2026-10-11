package sourcetutor.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** ウィンドウのアイコン（青い角丸に、手順書の紙と「J」）。大きさ違いを描いて渡す。 */
public final class AppIcon {
    private AppIcon() { }

    public static List<Image> images() {
        var list = new ArrayList<Image>();
        for (int size : new int[]{16, 24, 32, 48, 64, 128, 256}) list.add(draw(size));
        return list;
    }

    static BufferedImage draw(int size) {
        var img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        float s = size;
        g.setColor(UiTheme.PRIMARY);
        g.fill(new RoundRectangle2D.Float(0, 0, s, s, s * 0.28f, s * 0.28f));
        // 紙
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(s * 0.22f, s * 0.14f, s * 0.56f, s * 0.72f, s * 0.08f, s * 0.08f));
        // 行
        g.setColor(new Color(180, 200, 220));
        g.setStroke(new BasicStroke(Math.max(1f, s * 0.04f)));
        for (int i = 0; i < 3; i++) {
            float y = s * (0.62f + i * 0.08f);
            g.drawLine(Math.round(s * 0.30f), Math.round(y), Math.round(s * 0.70f), Math.round(y));
        }
        // J
        g.setColor(new Color(0, 128, 110));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, Math.round(s * 0.42f))));
        var fm = g.getFontMetrics();
        g.drawString("J", (size - fm.stringWidth("J")) / 2f, s * 0.52f);
        g.dispose();
        return img;
    }
}
