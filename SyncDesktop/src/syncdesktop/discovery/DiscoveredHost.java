package syncdesktop.discovery;

import syncdesktop.protocol.Protocol;

/**
 * 접속 가능한 컴퓨터 하나. 주소 스캔으로 찾았거나, self가 true면 내 컴퓨터 자신이다.
 * adapterName은 내 주소일 때 그 주소가 붙은 네트워크 어댑터 이름이고, 다른 컴퓨터면 빈 문자열이다.
 */
public record DiscoveredHost(String address, int port, String hostName, boolean self, String adapterName) {

    public DiscoveredHost {
        adapterName = (adapterName == null) ? "" : adapterName;
    }

    /** 다른 컴퓨터 (어댑터 이름 없음). */
    public static DiscoveredHost remote(String address, int port, String hostName) {
        return new DiscoveredHost(address, port, hostName, false, "");
    }

    /** 접속 입력란에 넣을 문자열. 기본 포트면 주소만, 아니면 "주소:포트". */
    public String connectText() {
        return port == Protocol.DEFAULT_PORT ? address : address + ":" + port;
    }

    /** 목록에 보이는 문자열. 어댑터 이름이 길 수 있어 맨 뒤에 둔다. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder(connectText()).append("   ").append(hostName);
        if (self) {
            text.append(" (self)");
        }
        if (!adapterName.isEmpty()) {
            text.append("   ").append(adapterName);
        }
        return text.toString();
    }
}
