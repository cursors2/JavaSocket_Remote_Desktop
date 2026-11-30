package syncdesktop.host;

import java.awt.AWTException;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.util.HashSet;
import java.util.Set;

/**
 * 뷰어가 보낸 입력을 호스트 컴퓨터에 실제로 적용한다.
 * 눌린 키와 버튼을 기억해 두었다가 제어권이 바뀌면 모두 떼어서 키가 눌린 채 남지 않게 한다.
 */
final class InputInjector {

    private final Robot robot;
    private final Rectangle bounds;
    private final Set<Integer> pressedButtons = new HashSet<>();
    private final Set<Integer> pressedKeys = new HashSet<>();

    InputInjector(Rectangle bounds) throws AWTException {
        this.robot = new Robot();
        this.robot.setAutoDelay(0);
        this.bounds = new Rectangle(bounds);
    }

    /** x, y는 0~1 비율 좌표. */
    synchronized void moveTo(float x, float y) {
        int px = bounds.x + Math.round(clamp01(x) * (bounds.width - 1));
        int py = bounds.y + Math.round(clamp01(y) * (bounds.height - 1));
        robot.mouseMove(px, py);
    }

    synchronized void mousePress(float x, float y, int button) {
        int mask = buttonMask(button);
        if (mask == 0) {
            return;
        }
        moveTo(x, y);
        robot.mousePress(mask);
        pressedButtons.add(button);
    }

    synchronized void mouseRelease(float x, float y, int button) {
        int mask = buttonMask(button);
        if (mask == 0) {
            return;
        }
        moveTo(x, y);
        robot.mouseRelease(mask);
        pressedButtons.remove(button);
    }

    synchronized void mouseWheel(int rotation) {
        robot.mouseWheel(rotation);
    }

    synchronized void keyPress(int keyCode) {
        try {
            robot.keyPress(keyCode);
            pressedKeys.add(keyCode);
        } catch (IllegalArgumentException ignored) {
            // 이 컴퓨터에서 지원하지 않는 키 코드
        }
    }

    synchronized void keyRelease(int keyCode) {
        try {
            robot.keyRelease(keyCode);
        } catch (IllegalArgumentException ignored) {
            // 이 컴퓨터에서 지원하지 않는 키 코드
        }
        pressedKeys.remove(keyCode);
    }

    /** 눌려 있는 키와 마우스 버튼을 모두 뗀다. */
    synchronized void releaseAll() {
        for (int keyCode : pressedKeys) {
            try {
                robot.keyRelease(keyCode);
            } catch (IllegalArgumentException ignored) {
                // 무시
            }
        }
        for (int button : pressedButtons) {
            robot.mouseRelease(buttonMask(button));
        }
        pressedKeys.clear();
        pressedButtons.clear();
    }

    private static int buttonMask(int button) {
        if (button < 1 || button > 3) {
            return 0;
        }
        return InputEvent.getMaskForButton(button);
    }

    private static float clamp01(float v) {
        if (Float.isNaN(v)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, v));
    }
}
