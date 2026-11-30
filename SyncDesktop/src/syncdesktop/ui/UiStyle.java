package syncdesktop.ui;

import java.awt.Color;
import java.awt.Font;

import javax.swing.JLabel;
import javax.swing.UIManager;

/** 화면 전체에서 같이 쓰는 색과 글꼴. */
final class UiStyle {

    static final Color BACKGROUND = new Color(245, 246, 248);
    static final Color BORDER = new Color(222, 226, 230);
    static final Color MUTED_TEXT = new Color(108, 117, 125);

    private UiStyle() {
    }

    static Font baseFont() {
        Font font = UIManager.getFont("Label.font");
        return font != null ? font : new Font(Font.DIALOG, Font.PLAIN, 12);
    }

    static JLabel title(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(baseFont().deriveFont(Font.BOLD, size));
        return label;
    }

    static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(MUTED_TEXT);
        return label;
    }
}
