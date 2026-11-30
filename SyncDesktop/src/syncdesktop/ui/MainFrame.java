package syncdesktop.ui;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.BindException;
import java.net.SocketException;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import syncdesktop.discovery.DiscoveryResponder;
import syncdesktop.host.HostServer;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.NetworkAddresses;

/**
 * 메인 창. 프로그램이 켜지면 바로 내 화면 공유를 시작한다.
 * 다른 컴퓨터에 접속하면 뷰어 화면으로 바뀌고, 나올 때 연결을 정리한다.
 * 누군가 내 화면에 접속하면 메인 창 대신 작은 상태 창({@link HostStatusWindow})을 띄운다.
 */
public final class MainFrame extends JFrame {

    static final int MAX_VIEWERS = 3;
    static final int FPS = 10;

    private static final String HOME = "home";
    private static final String SESSION = "session";

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final HostServer hostServer;
    private final DiscoveryResponder discoveryResponder =
            new DiscoveryResponder(NetworkAddresses.hostName(), Protocol.DEFAULT_PORT);
    private SessionPanel activeSession;
    private HostStatusWindow hostWindow;   // 누군가 내 화면에 접속해 있을 때만 있음
    private boolean hiddenForHosting;      // 그 때문에 메인 창을 숨겼는지

    public MainFrame() {
        super("Sync Desktop");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        root.add(new HomePanel(this), HOME);
        setContentPane(root);
        setSize(960, 640);
        setMinimumSize(new Dimension(480, 360));
        setLocationRelativeTo(null);

        hostServer = new HostServer(new HostServer.Settings(Protocol.DEFAULT_PORT, MAX_VIEWERS, FPS),
                new HostServer.Listener() {
                    @Override
                    public void onStatusChanged(HostServer.Status status) {
                        SwingUtilities.invokeLater(() -> onHostStatus(status));
                    }

                    @Override
                    public void onError(String message) {
                        System.err.println(message);
                    }
                });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeActiveSession();
                discoveryResponder.stop();
                hostServer.stop();
            }
        });

        startHosting();
    }

    /**
     * 내 화면의 접속 상태가 바뀌었을 때. 첫 클라이언트가 들어오면 홈 화면을 숨기고 상태 창을 띄우며,
     * 마지막 클라이언트가 나가면 상태 창을 닫고 홈 화면을 다시 보여준다.
     * 내가 다른 컴퓨터를 보고 있는 중이면 그 화면은 숨기지 않고 상태 창만 띄운다.
     */
    private void onHostStatus(HostServer.Status status) {
        if (!status.viewers().isEmpty()) {
            if (hostWindow == null) {
                hostWindow = new HostStatusWindow(hostAddresses(), Protocol.DEFAULT_PORT, MAX_VIEWERS,
                        hostServer::disconnectAll);
                if (activeSession == null && isVisible()) {
                    setVisible(false);
                    hiddenForHosting = true;
                }
                hostWindow.setVisible(true);
            }
            hostWindow.update(status);
        } else if (hostWindow != null) {
            hostWindow.dispose();
            hostWindow = null;
            if (hiddenForHosting) {
                hiddenForHosting = false;
                setVisible(true);
                toFront();
            }
        }
    }

    private static List<NetworkAddresses.LocalAddress> hostAddresses() {
        List<NetworkAddresses.LocalAddress> addresses = NetworkAddresses.localIpv4();
        if (addresses.isEmpty()) {
            return List.of(new NetworkAddresses.LocalAddress("127.0.0.1", "loopback", false));
        }
        return addresses;
    }

    void connectTo(String host, int port) {
        ViewerPanel panel = new ViewerPanel(this, host, port);
        showSession(panel);
        panel.connect();
    }

    void showHome() {
        closeActiveSession();
        cards.show(root, HOME);
    }

    void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Sync Desktop", JOptionPane.ERROR_MESSAGE);
    }

    private void startHosting() {
        String error = null;
        try {
            hostServer.start();
            startDiscoveryResponder(); // 공유가 켜졌을 때만 스캔에 응답한다
        } catch (BindException e) {
            error = "포트 " + Protocol.DEFAULT_PORT + "번을 다른 프로그램이 사용 중이라 화면 공유를 시작하지 못했습니다.";
        } catch (Exception e) {
            error = "화면 공유를 시작하지 못했습니다.\n" + e.getMessage();
        }
        if (error != null) {
            String message = error;
            SwingUtilities.invokeLater(() -> showError(message)); // 창이 뜬 뒤에 알림
        }
    }

    private void startDiscoveryResponder() {
        try {
            discoveryResponder.start();
        } catch (SocketException e) {
            // 스캔 응답만 안 될 뿐 화면 공유는 계속된다
            System.err.println("주소 스캔 응답을 시작하지 못했습니다 (UDP " + Protocol.DISCOVERY_PORT + "): " + e.getMessage());
        }
    }

    private <T extends JComponent & SessionPanel> void showSession(T panel) {
        closeActiveSession();
        root.add(panel, SESSION);
        activeSession = panel;
        cards.show(root, SESSION);
    }

    private void closeActiveSession() {
        if (activeSession == null) {
            return;
        }
        activeSession.shutdown();
        root.remove((Component) activeSession);
        activeSession = null;
    }
}
