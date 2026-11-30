package syncdesktop.ui;

import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;

import javax.swing.JTextField;

/** 비어 있을 때 흐린 안내 문구를 보여주는 입력란. */
final class PlaceholderTextField extends JTextField {

    private static final long serialVersionUID = 1L;

    private final String placeholder;

    PlaceholderTextField(String placeholder) {
        this.placeholder = placeholder;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (!getText().isEmpty()) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont());
            g.setColor(UiStyle.MUTED_TEXT);
            Insets in = getInsets();
            FontMetrics fm = g.getFontMetrics();
            int y = in.top + (getHeight() - in.top - in.bottom - fm.getHeight()) / 2 + fm.getAscent();
            g.drawString(placeholder, in.left, y);
        } finally {
            g.dispose();
        }
    }
}
