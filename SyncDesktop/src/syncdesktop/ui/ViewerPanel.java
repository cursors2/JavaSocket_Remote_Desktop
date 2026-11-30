package syncdesktop.ui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import syncdesktop.viewer.ViewerClient;

/**
 * 원격 화면을 보는 화면. 제어권이 있을 때만 마우스와 키보드 입력을 호스트로 보낸다.
 * 모든 상태는 EDT에서만 바꾼다.
 */
final class ViewerPanel extends JPanel implements SessionPanel {

    private enum ControlState { NONE, REQUESTING, ACTIVE }

    private final MainFrame frame;
    private final String host;
    private final int port;
    private final ViewerClient client;

    private final ScreenView view = new ScreenView();
    private final JLabel statusLabel = new JLabel();
    private final JLabel controllerLabel = UiStyle.muted("");
    private final JButton controlButton = new JButton();
    private final JButton disconnectButton = new JButton("연결 끊기");

    private final Set<Integer> pressedButtons = new HashSet<>();
    private final Set<Integer> pressedKeys = new HashSet<>();
    private ControlState controlState = ControlState.NONE;
    private boolean connected;
    private boolean shutDown;

    ViewerPanel(MainFrame frame, String host, int port) {
        super(new BorderLayout());
        this.frame = frame;
        this.host = host;
        this.port = port;
        this.client = new ViewerClient(new ClientEvents());

        add(buildToolbar(), BorderLayout.NORTH);
        add(view, BorderLayout.CENTER);
        installInputHandlers();

        statusLabel.setText(host + ":" + port + " 에 연결 중...");
        view.setMessage("연결 중...");
        updateControls();
    }

    void connect() {
        client.connect(host, port);
    }

    @Override
    public void shutdown() {
        if (shutDown) {
            return;
        }
        shutDown = true;
        client.disconnect();
    }

    // ---------------------------------------------------------------- 화면 구성

    private JPanel buildToolbar() {
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(statusLabel);
        left.add(controllerLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(controlButton);
        right.add(disconnectButton);

        controlButton.addActionListener(e -> toggleControl());
        disconnectButton.addActionListener(e -> frame.showHome());

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(UiStyle.BACKGROUND);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiStyle.BORDER),
                BorderFactory.createEmptyBorder(8, 4, 8, 8)));
        bar.add(left, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private void updateControls() {
        controlButton.setEnabled(connected && controlState != ControlState.REQUESTING);
        controlButton.setText(switch (controlState) {
            case NONE -> "제어권 요청";
            case REQUESTING -> "요청 중...";
            case ACTIVE -> "제어권 반납";
        });
        view.setCursor(controlState == ControlState.ACTIVE
                ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)
                : Cursor.getDefaultCursor());
    }

    private void toggleControl() {
        switch (controlState) {
            case NONE -> {
                controlState = ControlState.REQUESTING;
                client.requestControl();
            }
            case ACTIVE -> {
                // 바로 입력 전송을 멈추고, 호스트에도 반납을 알린다.
                releaseHeldKeys();
                controlState = ControlState.NONE;
                client.releaseControl();
            }
            case REQUESTING -> {
                // 응답을 기다리는 중
            }
        }
        updateControls();
    }

    private boolean controlling() {
        return controlState == ControlState.ACTIVE;
    }

    // ---------------------------------------------------------------- 입력 전달

    private void installInputHandlers() {
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                view.requestFocusInWindow();
                int button = remoteButton(e);
                if (!controlling() || button == 0) {
                    return;
                }
                Point2D.Float p = view.toRemote(e.getPoint(), false);
                if (p != null) {
                    pressedButtons.add(button);
                    client.mousePress(p.x, p.y, button);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int button = remoteButton(e);
                // 화면 안에서 누른 버튼만 뗀다. 밖으로 끌고 나가도 가장자리 좌표로 뗀다.
                if (!pressedButtons.remove(button) || !controlling()) {
                    return;
                }
                Point2D.Float p = view.toRemote(e.getPoint(), true);
                if (p != null) {
                    client.mouseRelease(p.x, p.y, button);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                if (!controlling()) {
                    return;
                }
                Point2D.Float p = view.toRemote(e.getPoint(), false);
                if (p != null) {
                    client.mouseMove(p.x, p.y);
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (!controlling()) {
                    return;
                }
                Point2D.Float p = view.toRemote(e.getPoint(), true);
                if (p != null) {
                    client.mouseMove(p.x, p.y);
                }
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (controlling() && e.getWheelRotation() != 0) {
                    client.mouseWheel(e.getWheelRotation());
                }
            }
        };
        view.addMouseListener(mouse);
        view.addMouseMotionListener(mouse);
        view.addMouseWheelListener(mouse);

        view.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int code = e.getKeyCode();
                if (controlling() && code != KeyEvent.VK_UNDEFINED) {
                    pressedKeys.add(code);
                    client.keyPress(code);
                    e.consume();
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                int code = e.getKeyCode();
                if (controlling() && code != KeyEvent.VK_UNDEFINED) {
                    pressedKeys.remove(code);
                    client.keyRelease(code);
                    e.consume();
                }
            }
        });

        // 키를 누른 채 다른 창으로 넘어가면 떼는 이벤트가 오지 않으므로 직접 뗀다.
        view.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                releaseHeldKeys();
            }
        });
    }

    private void releaseHeldKeys() {
        if (controlling()) {
            for (int code : pressedKeys) {
                client.keyRelease(code);
            }
        }
        pressedKeys.clear();
    }

    private static int remoteButton(MouseEvent e) {
        return switch (e.getButton()) {
            case MouseEvent.BUTTON1 -> 1;
            case MouseEvent.BUTTON2 -> 2;
            case MouseEvent.BUTTON3 -> 3;
            default -> 0;
        };
    }

    // ---------------------------------------------------------------- 네트워크 이벤트 (EDT로 넘김)

    private final class ClientEvents implements ViewerClient.Listener {

        @Override
        public void onConnected(String hostName) {
            SwingUtilities.invokeLater(() -> {
                connected = true;
                statusLabel.setText("연결됨: " + hostName + " (" + host + ":" + port + ")");
                if (!view.hasImage()) {
                    view.setMessage("화면을 받는 중...");
                }
                updateControls();
            });
        }

        @Override
        public void onFrame(BufferedImage frameImage) {
            SwingUtilities.invokeLater(() -> {
                if (!view.hasImage()) {
                    view.setMessage("");
                }
                view.setImage(frameImage);
            });
        }

        @Override
        public void onControlGranted() {
            SwingUtilities.invokeLater(() -> {
                controlState = ControlState.ACTIVE;
                updateControls();
                view.requestFocusInWindow();
            });
        }

        @Override
        public void onControlDenied() {
            SwingUtilities.invokeLater(() -> {
                controlState = ControlState.NONE;
                updateControls();
                JOptionPane.showMessageDialog(ViewerPanel.this,
                        "다른 사용자가 제어 중입니다. 제어권이 반납된 뒤 다시 요청하세요.",
                        "제어권 요청", JOptionPane.INFORMATION_MESSAGE);
            });
        }

        @Override
        public void onControlReleased() {
            SwingUtilities.invokeLater(() -> {
                pressedButtons.clear();
                pressedKeys.clear();
                controlState = ControlState.NONE;
                updateControls();
            });
        }

        @Override
        public void onControllerChanged(String controller) {
            SwingUtilities.invokeLater(() -> controllerLabel.setText(
                    controller.isEmpty() ? "제어 중인 사람 없음" : "제어 중: " + controller));
        }

        @Override
        public void onDisconnected(String reason) {
            SwingUtilities.invokeLater(() -> {
                if (shutDown) {
                    return;
                }
                frame.showError(reason);
                frame.showHome();
            });
        }
    }
}
