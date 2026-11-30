package syncdesktop.protocol;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ProtocolException;
import java.net.Socket;

import syncdesktop.header.HeaderCodec;
import syncdesktop.header.MessageHeader;

/**
 * 소켓 하나를 감싸서 메시지 단위로 읽고 쓴다.
 * 형식: [헤더 4바이트 (매직, 버전, 종류)][내용 길이 4바이트][내용]
 * 화면과 명령이 모두 같은 형식으로 오가므로 스트림이 섞이지 않는다.
 * send()는 여러 스레드에서 불러도 안전하고, read()는 한 스레드에서만 부른다.
 */
public final class MessageChannel implements Closeable {

    private static final int MAX_PAYLOAD = 32 * 1024 * 1024;

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final Object writeLock = new Object();

    public MessageChannel(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), 64 * 1024));
    }

    public void send(Message message) throws IOException {
        synchronized (writeLock) {
            HeaderCodec.write(out, message.header());
            out.writeInt(message.payload().length);
            out.write(message.payload());
            out.flush();
        }
    }

    public Message read() throws IOException {
        MessageHeader header = HeaderCodec.read(in); // 버전이 다르면 VersionMismatchException
        int length = in.readInt();
        if (length < 0 || length > MAX_PAYLOAD) {
            throw new ProtocolException("잘못된 메시지 길이: " + length);
        }
        byte[] payload = new byte[length];
        in.readFully(payload);
        return new Message(header, payload);
    }

    public String remoteAddress() {
        return socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 닫는 중 오류는 무시
        }
    }
}
