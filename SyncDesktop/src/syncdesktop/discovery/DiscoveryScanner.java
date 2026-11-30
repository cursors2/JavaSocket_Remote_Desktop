package syncdesktop.discovery;

import static syncdesktop.header.MessageHeader.DISCOVER_REPLY;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import syncdesktop.protocol.Message;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.NetworkAddresses;

/**
 * 같은 네트워크에서 이 프로그램이 켜져 있는 컴퓨터를 찾는다.
 * 스캔 요청을 브로드캐스트하고, 정해진 시간 동안 들어온 응답을 모은다.
 * 시간이 걸리므로 UI 스레드가 아닌 곳에서 호출해야 한다.
 */
public final class DiscoveryScanner {

    /** 요청을 보내는 횟수. 패킷이 유실될 수 있어 한 번 더 보낸다. */
    private static final int SEND_ROUNDS = 2;
    private static final int MAX_WAIT_SLICE_MS = 200;

    public List<DiscoveredHost> scan(Duration duration) throws IOException {
        byte[] request = Datagrams.encode(Protocol.discoverRequest(Datagrams.INSTANCE_ID));
        List<InetAddress> targets = NetworkAddresses.broadcastAddresses();
        Map<Long, DiscoveredHost> found = new LinkedHashMap<>(); // 프로그램 ID로 중복 제거

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            long start = System.nanoTime();
            long end = start + duration.toNanos();
            long roundInterval = duration.toNanos() / SEND_ROUNDS;
            int roundsSent = 0;
            byte[] buffer = new byte[Datagrams.MAX_SIZE];

            while (true) {
                long now = System.nanoTime();
                if (now >= end) {
                    break;
                }
                if (roundsSent < SEND_ROUNDS && now >= start + roundsSent * roundInterval) {
                    sendToAll(socket, request, targets);
                    roundsSent++;
                }
                long waitMs = Math.max(1, Math.min(MAX_WAIT_SLICE_MS, (end - now) / 1_000_000));
                socket.setSoTimeout((int) waitMs);

                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                readReply(packet, found);
            }
        }

        List<DiscoveredHost> hosts = new ArrayList<>(found.values());
        hosts.sort(Comparator.comparing(DiscoveredHost::hostName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(DiscoveredHost::address));
        return hosts;
    }

    private static void sendToAll(DatagramSocket socket, byte[] request, List<InetAddress> targets) {
        for (InetAddress target : targets) {
            try {
                socket.send(new DatagramPacket(request, request.length, target, Protocol.DISCOVERY_PORT));
            } catch (IOException ignored) {
                // 보낼 수 없는 네트워크는 건너뛴다
            }
        }
    }

    private static void readReply(DatagramPacket packet, Map<Long, DiscoveredHost> found) {
        try {
            Message message = Datagrams.decode(packet);
            if (message.header() != DISCOVER_REPLY) {
                return;
            }
            DataInputStream in = message.reader();
            long id = in.readLong();
            String hostName = in.readUTF();
            int port = in.readInt();
            if (id == Datagrams.INSTANCE_ID) {
                return; // 내 컴퓨터
            }
            found.putIfAbsent(id, DiscoveredHost.remote(packet.getAddress().getHostAddress(), port, hostName));
        } catch (IOException ignored) {
            // 다른 프로그램의 패킷, 버전이 다른 프로그램의 응답, 깨진 패킷은 무시
        }
    }
}
