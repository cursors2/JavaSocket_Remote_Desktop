package syncdesktop.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingWorker;

import syncdesktop.discovery.DiscoveredHost;
import syncdesktop.discovery.DiscoveryScanner;
import syncdesktop.header.HeaderCodec;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.NetworkAddresses;

/**
 * 첫 화면. 왼쪽 절반은 제목, 오른쪽 절반은
 * [접속 가능한 주소 목록 | 주소 스캔] 과 [직접 입력 | 접속] 두 줄로 되어 있다.
 * 버튼 두 개가 같은 열에 있어 폭이 같으므로, 주소 목록과 입력란의 폭도 같다.
 * 직접 입력은 "주소" 또는 "주소:포트" 형식이고, 포트를 생략하면 기본 포트를 쓴다.
 */
final class HomePanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int VISIBLE_ADDRESS_ROWS = 6;
    private static final Duration SCAN_DURATION = Duration.ofMillis(1500);

    private final MainFrame frame;
    private final DefaultListModel<DiscoveredHost> addressModel = new DefaultListModel<>();
    private final JList<DiscoveredHost> addressList = new JList<>(addressModel);
    private final JTextField targetField = new PlaceholderTextField("직접 입력...");
    private final JButton scanButton = new JButton("주소 스캔");
    private final JButton connectButton = new JButton("접속");
    private final DiscoveryScanner scanner = new DiscoveryScanner();
    private final List<DiscoveredHost> selfHosts = selfHosts();

    HomePanel(MainFrame frame) {
        super(new GridLayout(1, 2));
        this.frame = frame;
        setBackground(UiStyle.BACKGROUND);

        add(buildTitleSide());
        add(buildConnectSide());
        addressModel.addAll(selfHosts); // 처음에는 내 주소만 보인다

        scanButton.addActionListener(e -> scan());
        connectButton.addActionListener(e -> connect());
        targetField.addActionListener(e -> connect());

        // 목록에서 고르면 입력란에 채우고, 두 번 누르면 바로 접속한다.
        addressList.addListSelectionListener(e -> {
            DiscoveredHost selected = addressList.getSelectedValue();
            if (!e.getValueIsAdjusting() && selected != null) {
                targetField.setText(selected.connectText());
            }
        });
        addressList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && addressList.getSelectedValue() != null) {
                    connect();
                }
            }
        });
    }

    /** 내 컴퓨터의 접속 주소들. IPv4 주소가 하나도 없으면 127.0.0.1. */
    private static List<DiscoveredHost> selfHosts() {
        String name = NetworkAddresses.hostName();
        List<NetworkAddresses.LocalAddress> addresses = NetworkAddresses.localIpv4();
        if (addresses.isEmpty()) {
            return List.of(new DiscoveredHost("127.0.0.1", Protocol.DEFAULT_PORT, name, true, "loopback"));
        }
        return addresses.stream()
                .map(a -> new DiscoveredHost(a.address(), Protocol.DEFAULT_PORT, name, true, a.adapterName()))
                .toList();
    }

    /** 같은 네트워크에서 이 프로그램이 켜진 컴퓨터를 찾아 목록을 새로 채운다. */
    private void scan() {
        scanButton.setEnabled(false);
        new SwingWorker<List<DiscoveredHost>, Void>() {
            @Override
            protected List<DiscoveredHost> doInBackground() throws Exception {
                return scanner.scan(SCAN_DURATION);
            }

            @Override
            protected void done() {
                scanButton.setEnabled(true);
                try {
                    List<DiscoveredHost> hosts = get();
                    addressModel.clear();
                    addressModel.addAll(selfHosts); // 내 주소는 항상 맨 위
                    addressModel.addAll(hosts);
                } catch (ExecutionException e) {
                    frame.showError("주소 스캔에 실패했습니다.\n" + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private JPanel buildTitleSide() {
        JPanel titlePanel = new JPanel(new GridBagLayout()); // 제목을 가운데에
        titlePanel.setOpaque(false);
        titlePanel.add(UiStyle.title("Sync Desktop", 30f));

        // 왼쪽 아래 작은 버전 표시 (메시지 헤더 버전)
        JLabel versionLabel = UiStyle.muted("v" + HeaderCodec.VERSION);
        versionLabel.setFont(UiStyle.baseFont().deriveFont(11f));
        JPanel versionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        versionPanel.setOpaque(false);
        versionPanel.setBorder(BorderFactory.createEmptyBorder(0, 12, 10, 0));
        versionPanel.add(versionLabel);

        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.add(titlePanel, BorderLayout.CENTER);
        left.add(versionPanel, BorderLayout.SOUTH);
        return left;
    }

    private JPanel buildConnectSide() {
        addressList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // 6줄 높이까지만 보이고 나머지는 스크롤한다. 목록이 비어 있어도 줄 높이를 알 수 있게 견본 값을 둔다.
        addressList.setVisibleRowCount(VISIBLE_ADDRESS_ROWS);
        addressList.setPrototypeCellValue(new DiscoveredHost("255.255.255.255", 65535, "DESKTOP-XXXXXXX", true, ""));
        addressList.setCellRenderer(new AddressCellRenderer());
        JScrollPane addressScroll = new JScrollPane(addressList,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, UiStyle.BORDER),
                BorderFactory.createEmptyBorder(32, 24, 32, 32)));

        // 0행: 목록 제목 (목록과 같은 열)
        JPanel addressHeader = new JPanel(new BorderLayout());
        addressHeader.setOpaque(false);
        addressHeader.add(new JLabel("연결 가능한 주소"), BorderLayout.WEST);
        GridBagConstraints c = cell(0, 0);
        c.insets = new Insets(0, 0, 6, 0);
        right.add(addressHeader, c);

        // 1행: 주소 목록 | 주소 스캔
        c = cell(0, 1);
        right.add(addressScroll, c);

        c = buttonCell(1);
        c.anchor = GridBagConstraints.FIRST_LINE_START;
        right.add(scanButton, c);

        // 2행: 직접 입력 | 접속
        c = cell(0, 2);
        c.insets = new Insets(12, 0, 0, 0);
        right.add(targetField, c);

        c = buttonCell(2);
        c.insets = new Insets(12, 8, 0, 0);
        right.add(connectButton, c);
        return right;
    }

    private static GridBagConstraints cell(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        return c;
    }

    /** 버튼 열. 가로로 채워서 두 버튼의 폭을 맞춘다. */
    private static GridBagConstraints buttonCell(int y) {
        GridBagConstraints c = cell(1, y);
        c.weightx = 0;
        c.insets = new Insets(0, 8, 0, 0);
        return c;
    }

    private void connect() {
        String input = targetField.getText().trim();
        if (input.isEmpty()) {
            warn("접속할 주소를 입력하세요.");
            return;
        }

        String host = input;
        int port = Protocol.DEFAULT_PORT;
        int colon = input.lastIndexOf(':');
        if (colon > 0 && colon == input.indexOf(':')) { // 콜론이 하나일 때만 포트로 본다 (IPv6 제외)
            host = input.substring(0, colon).trim();
            port = parsePort(input.substring(colon + 1).trim());
            if (port < 0) {
                warn("포트는 1부터 65535 사이의 숫자여야 합니다.");
                return;
            }
        }
        frame.connectTo(host, port);
    }

    private static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text);
            return (port >= 1 && port <= 65535) ? port : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void warn(String message) {
        JOptionPane.showMessageDialog(this, message, "Sync Desktop", JOptionPane.WARNING_MESSAGE);
        targetField.requestFocusInWindow();
        targetField.selectAll();
    }
}
