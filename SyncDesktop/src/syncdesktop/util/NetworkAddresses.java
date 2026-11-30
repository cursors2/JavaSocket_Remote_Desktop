package syncdesktop.util;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 이 컴퓨터의 네트워크 정보. */
public final class NetworkAddresses {

    /** 이 컴퓨터의 주소 하나와, 그 주소가 붙은 네트워크 어댑터. */
    public record LocalAddress(String address, String adapterName, boolean virtual) {
    }

    /**
     * 가상 머신/VPN 어댑터로 볼 이름들 (어댑터 표시 이름에 들어 있으면 가상, 대소문자 무시).
     * 숨기지는 않고, 실제 어댑터 뒤에 나오도록 순서만 정하는 데 쓴다.
     * Java의 NetworkInterface.isVirtual()은 하위 인터페이스만 가상으로 보므로 이런 어댑터를 못 가린다.
     */
    private static final List<String> VIRTUAL_ADAPTER_KEYWORDS = List.of(
            "vmware", "virtualbox", "hyper-v", "vethernet", // 가상 머신, WSL
            "tailscale", "zerotier", "wireguard", "hamachi", // VPN
            "docker");

    private NetworkAddresses() {
    }

    /** 이 컴퓨터의 이름. 알 수 없으면 "Host". */
    public static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            return "Host";
        }
    }

    /**
     * 이 컴퓨터의 IPv4 주소들과 어댑터 이름. 꺼진 네트워크, 루프백, 링크 로컬(169.254.x.x) 주소는 뺀다.
     * 실제 어댑터(Wi-Fi, 이더넷)가 먼저, 가상 머신/VPN 어댑터가 뒤에 오도록 정렬한다.
     */
    public static List<LocalAddress> localIpv4() {
        List<LocalAddress> result = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                boolean virtual = isVirtualAdapter(nic);
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLinkLocalAddress()) {
                        result.add(new LocalAddress(address.getHostAddress(), adapterName(nic),
                                virtual || isCarrierGradeNat(address)));
                    }
                }
            }
        } catch (SocketException ignored) {
            // 목록을 못 읽으면 빈 목록
        }
        result.sort(Comparator.comparing(LocalAddress::virtual)); // false(실제)가 먼저, 같은 종류는 원래 순서 유지
        return result;
    }

    /**
     * 브로드캐스트를 보낼 주소들. 켜져 있는 각 네트워크의 브로드캐스트 주소(예: 192.168.0.255)와
     * 255.255.255.255를 함께 돌려준다. 가상 머신 네트워크에서 실행 중인 프로그램도 찾을 수 있게
     * 가상 어댑터 쪽에도 보낸다.
     */
    public static List<InetAddress> broadcastAddresses() {
        Set<InetAddress> result = new LinkedHashSet<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                    InetAddress broadcast = address.getBroadcast();
                    if (broadcast != null) {
                        result.add(broadcast);
                    }
                }
            }
        } catch (SocketException ignored) {
            // 목록을 못 읽으면 255.255.255.255만 사용
        }
        try {
            result.add(InetAddress.getByName("255.255.255.255"));
        } catch (UnknownHostException ignored) {
            // 숫자 주소라 발생하지 않음
        }
        return new ArrayList<>(result);
    }

    private static String adapterName(NetworkInterface nic) {
        String display = nic.getDisplayName();
        return (display == null || display.isBlank()) ? nic.getName() : display.trim();
    }

    /** 가상 머신/VPN 어댑터인지 어댑터 이름으로 판단한다. */
    private static boolean isVirtualAdapter(NetworkInterface nic) {
        String names = (nic.getDisplayName() + " " + nic.getName()).toLowerCase(Locale.ROOT);
        for (String keyword : VIRTUAL_ADAPTER_KEYWORDS) {
            if (names.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /** 100.64.0.0 ~ 100.127.255.255 (통신사 공유 대역). Tailscale 같은 VPN이 이 대역을 쓴다. */
    private static boolean isCarrierGradeNat(InetAddress address) {
        byte[] b = address.getAddress();
        return (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64;
    }
}
