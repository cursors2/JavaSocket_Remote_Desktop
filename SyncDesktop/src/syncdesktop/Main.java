package syncdesktop;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import syncdesktop.ui.MainFrame;

/** 프로그램 시작점. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        ImageIO.setUseCache(false); // 프레임마다 임시 파일을 만들지 않도록
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // 기본 모양 사용
            }
            new MainFrame().setVisible(true);
        });
    }
}
