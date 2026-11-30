package syncdesktop.discovery;

import static syncdesktop.header.MessageHeader.DISCOVER_REQUEST;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;

import syncdesktop.protocol.Message;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.Threads;

/**
 * 주소 스캔에 응답한다. 화면 공유가 켜져 있는 동안에만 실행해서,
 * 이 프로그램이 켜져 있는 컴퓨터만 스캔 목록에 나타나게 한다.
 * UDP {@link Protocol#DISCOVERY_PORT}로 들어온 스캔 요청에, 보낸 쪽 주소로 내 정보를 돌려보낸다.
 */
public final class DiscoveryResponder {

    private final String hostName;
    private final int tcpPort;
    private volatile boolean running;
    private DatagramSocket socket;

    public DiscoveryResponder(String hostName, int tcpPort) {
        this.hostName = hostName;
        this.tcpPort = tcpPort;
    }

    /** UDP 포트를 열고 응답을 시작한다. 포트를 쓸 수 없으면 예외를 던진다. */
    public synchronized void start() throws SocketException {
        if (running) {
            return;
        }
        socket = new DatagramSocket(Protocol.DISCOVERY_PORT);
        running = true;
        Threads.daemon("discovery-responder", this::loop).start();
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        socket.close();
    }

    private void loop() {
        byte[] reply = Datagrams.encode(Protocol.discoverReply(Datagrams.INSTANCE_ID, hostName, tcpPort));
        byte[] buffer = new byte[Datagrams.MAX_SIZE];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                if (isRequestFromOtherInstance(packet)) {
                    socket.send(new DatagramPacket(reply, reply.length, packet.getSocketAddress()));
                }
            } catch (IOException e) {
                // 잘못된 패킷은 무시하고, 소켓이 닫혔으면 끝낸다.
                if (!running || socket.isClosed()) {
                    break;
                }
            }
        }
    }

    private static boolean isRequestFromOtherInstance(DatagramPacket packet) throws IOException {
        Message message = Datagrams.decode(packet);
        if (message.header() != DISCOVER_REQUEST) {
            return false;
        }
        DataInputStream in = message.reader();
        return in.readLong() != Datagrams.INSTANCE_ID;
    }
}
