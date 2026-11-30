package syncdesktop.ui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

import javax.swing.JComponent;

/**
 * 원격 화면을 그리는 컴포넌트.
 * 비율을 유지한 채 창 크기에 맞춰 가운데에 그리고, 마우스 좌표를 원격 화면 비율 좌표로 바꿔 준다.
 * EDT에서만 사용한다.
 */
final class ScreenView extends JComponent {

    private BufferedImage image;
    private String message = "";

    ScreenView() {
        setOpaque(true);
        setBackground(new Color(24, 26, 29));
        setForeground(new Color(220, 223, 228));
        setFocusable(true);
        setFocusTraversalKeysEnabled(false); // Tab 키도 원격으로 보내기 위해
        setPreferredSize(new Dimension(800, 500));
    }

    void setImage(BufferedImage image) {
        this.image = image;
        repaint();
    }

    boolean hasImage() {
        return image != null;
    }

    /** 화면 가운데에 띄울 안내 문구. 빈 문자열이면 숨긴다. */
    void setMessage(String message) {
        this.message = (message == null) ? "" : message;
        repaint();
    }

    /**
     * 컴포넌트 좌표를 원격 화면 기준 0~1 비율 좌표로 바꾼다.
     * clamp가 false이면 이미지 밖의 점은 null, true이면 가장자리로 붙인다.
     */
    Point2D.Float toRemote(Point p, boolean clamp) {
        Rectangle r = imageBounds();
        if (r.isEmpty() || (!clamp && !r.contains(p))) {
            return null;
        }
        float x = (p.x - r.x) / (float) Math.max(1, r.width - 1);
        float y = (p.y - r.y) / (float) Math.max(1, r.height - 1);
        return new Point2D.Float(clamp01(x), clamp01(y));
    }

    private Rectangle imageBounds() {
        BufferedImage img = image;
        if (img == null) {
            return new Rectangle();
        }
        Insets in = getInsets();
        int w = getWidth() - in.left - in.right;
        int h = getHeight() - in.top - in.bottom;
        if (w <= 0 || h <= 0) {
            return new Rectangle();
        }
        double scale = Math.min((double) w / img.getWidth(), (double) h / img.getHeight());
        int dw = Math.max(1, (int) Math.round(img.getWidth() * scale));
        int dh = Math.max(1, (int) Math.round(img.getHeight() * scale));
        return new Rectangle(in.left + (w - dw) / 2, in.top + (h - dh) / 2, dw, dh);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());

            if (image != null) {
                Rectangle r = imageBounds();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(image, r.x, r.y, r.width, r.height, null);
            }
            if (!message.isEmpty()) {
                paintMessage(g);
            }
        } finally {
            g.dispose();
        }
    }

    private void paintMessage(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(UiStyle.baseFont().deriveFont(15f));
        FontMetrics fm = g.getFontMetrics();
        int textWidth = fm.stringWidth(message);
        int boxW = textWidth + 40;
        int boxH = fm.getHeight() + 24;
        int x = (getWidth() - boxW) / 2;
        int y = (getHeight() - boxH) / 2;

        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.75f));
        g.setColor(Color.BLACK);
        g.fillRoundRect(x, y, boxW, boxH, 14, 14);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(getForeground());
        g.drawString(message, x + 20, y + 12 + fm.getAscent());
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
