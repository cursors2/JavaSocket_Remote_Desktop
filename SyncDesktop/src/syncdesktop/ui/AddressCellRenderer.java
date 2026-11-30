package syncdesktop.ui;

import java.awt.Component;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JLabel;
import javax.swing.JList;

import syncdesktop.discovery.DiscoveredHost;

/**
 * 주소 목록 한 줄. "주소   컴퓨터 이름 (self)" 뒤에 어댑터 이름을 흐리게 붙인다.
 * 어댑터 이름이 길어 잘릴 수 있으므로 마우스를 올리면 전체 내용을 보여준다.
 */
final class AddressCellRenderer extends DefaultListCellRenderer {

    private static final long serialVersionUID = 1L;
    private static final String ADAPTER_COLOR = String.format("#%06x", UiStyle.MUTED_TEXT.getRGB() & 0xFFFFFF);

    @Override
    public Component getListCellRendererComponent(JList<?> list, Object value, int index,
            boolean isSelected, boolean cellHasFocus) {
        JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
        if (value instanceof DiscoveredHost host) {
            StringBuilder html = new StringBuilder("<html>")
                    .append(escape(host.connectText())).append("&nbsp;&nbsp;&nbsp;").append(escape(host.hostName()));
            if (host.self()) {
                html.append(" (self)");
            }
            if (!host.adapterName().isEmpty()) {
                html.append("&nbsp;&nbsp;&nbsp;<font color='")
                        .append(isSelected ? "" : ADAPTER_COLOR).append("'>")
                        .append(escape(host.adapterName())).append("</font>");
            }
            label.setText(html.append("</html>").toString());
            label.setToolTipText(host.toString());
        } else {
            label.setToolTipText(null);
        }
        return label;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
