package syncdesktop.ui;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import syncdesktop.host.HostServer;
import syncdesktop.util.NetworkAddresses;

/**
 * 누군가 내 화면에 접속해 있는 동안 화면 오른쪽 아래에 떠 있는 작은 창.
 * 호스트 주소, 연결된 클라이언트, 제어 중인 클라이언트를 보여준다.
 * 창을 닫으면 모든 클라이언트의 연결을 끊는다. EDT에서만 사용한다.
 */
final class HostStatusWindow extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final int SCREEN_MARGIN = 16;
    private static final String NO_CONTROLLER = "없음";

    private final DefaultListModel<String> clientModel = new DefaultListModel<>();
    private final JLabel controllerValue = new JLabel(NO_CONTROLLER); // 빈 글자면 높이가 0이 되어 pack이 틀어진다

    /**
     * @param hostAddresses 내 접속 주소들과 어댑터 이름
     * @param port 접속 포트
     * @param onClose 사용자가 창을 닫을 때 할 일
     */
    HostStatusWindow(List<NetworkAddresses.LocalAddress> hostAddresses, int port, int visibleClientRows,
            Runnable onClose) {
        super("Sync Desktop - 공유 중");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setAlwaysOnTop(true); // 원격 조작 중에도 보이도록
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onClose.run();
            }
        });

        JLabel addressValue = new JLabel(addressHtml(hostAddresses, port));

        JList<String> clientList = new JList<>(clientModel);
        clientList.setVisibleRowCount(visibleClientRows);
        clientList.setPrototypeCellValue("#99 255.255.255.255:65535");
        clientList.setFocusable(false);

        JPanel content = new JPanel(new GridBagLayout());
        content.setBackground(UiStyle.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(12, 14, 14, 14));
        int row = 0;
        row = addField(content, row, "호스트 주소", addressValue);
        row = addField(content, row, "연결된 클라이언트", new JScrollPane(clientList));
        addField(content, row, "제어 중", controllerValue);
        setContentPane(content);

        // setResizable은 pack 전에: Windows에서는 창 테두리 두께가 바뀌어 pack 뒤에 부르면 내용이 눌린다.
        setResizable(false);
        pack();
        placeAtBottomRight();
    }

    void update(HostServer.Status status) {
        clientModel.clear();
        clientModel.addAll(status.viewers());
        controllerValue.setText(status.controller() == null ? NO_CONTROLLER : status.controller());

        // 긴 이름 등으로 내용이 창보다 커지면 다시 맞춘다 (작으면 GridBagLayout이 목록을 눌러 버린다).
        Dimension wanted = getContentPane().getPreferredSize();
        Dimension actual = getContentPane().getSize();
        if (wanted.width > actual.width || wanted.height > actual.height) {
            pack();
            placeAtBottomRight();
        }
    }

    /** 주소는 굵게, 그 아래 어댑터 이름은 작고 흐리게. */
    private static String addressHtml(List<NetworkAddresses.LocalAddress> addresses, int port) {
        String gray = String.format("#%06x", UiStyle.MUTED_TEXT.getRGB() & 0xFFFFFF);
        StringBuilder html = new StringBuilder("<html>");
        for (int i = 0; i < addresses.size(); i++) {
            NetworkAddresses.LocalAddress a = addresses.get(i);
            if (i > 0) {
                html.append("<br>");
            }
            html.append("<b>").append(a.address()).append(':').append(port).append("</b><br>")
                    .append("<font size='-2' color='").append(gray).append("'>")
                    .append(a.adapterName().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                    .append("</font>");
        }
        return html.append("</html>").toString();
    }

    private static int addField(JPanel panel, int row, String label, JComponent value) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.LINE_START;

        JLabel caption = UiStyle.muted(label);
        caption.setFont(UiStyle.baseFont().deriveFont(11f));
        c.gridy = row++;
        c.insets = new Insets(row == 1 ? 0 : 10, 0, 3, 0);
        panel.add(caption, c);

        c.gridy = row++;
        c.insets = new Insets(0, 0, 0, 0);
        panel.add(value, c);
        return row;
    }

    /** 작업 표시줄을 피해 화면 오른쪽 아래에 둔다. */
    private void placeAtBottomRight() {
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setLocation(usable.x + usable.width - getWidth() - SCREEN_MARGIN,
                usable.y + usable.height - getHeight() - SCREEN_MARGIN);
    }
}
