package syncdesktop.protocol;

import static syncdesktop.header.MessageHeader.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import syncdesktop.header.MessageHeader;

/**
 * 프로토콜 상수와 메시지 생성 함수.
 * 마우스 좌표는 원격 화면 크기와 상관없도록 0~1 비율로 보낸다.
 */
public final class Protocol {

    // 버전과 매직은 모든 메시지의 헤더에 들어간다 (syncdesktop.header.HeaderCodec).

    /** 화면 공유(TCP) 포트 */
    public static final int DEFAULT_PORT = 9999;
    /** 주소 스캔(UDP 브로드캐스트) 포트 */
    public static final int DISCOVERY_PORT = 9998;

    private Protocol() {
    }

    // ---------------------------------------------------------------- 화면 공유

    public static Message welcome(String hostName) {
        return build(WELCOME, out -> out.writeUTF(hostName));
    }

    public static Message frame(byte[] jpeg) {
        return new Message(FRAME, jpeg);
    }

    public static Message controllerChanged(String controllerName) {
        return build(CONTROLLER_CHANGED, out -> out.writeUTF(controllerName == null ? "" : controllerName));
    }

    public static Message mouseMove(float x, float y) {
        return build(MOUSE_MOVE, out -> {
            out.writeFloat(x);
            out.writeFloat(y);
        });
    }

    public static Message mouseButton(boolean pressed, float x, float y, int button) {
        return build(pressed ? MOUSE_PRESS : MOUSE_RELEASE, out -> {
            out.writeFloat(x);
            out.writeFloat(y);
            out.writeInt(button);
        });
    }

    public static Message mouseWheel(int rotation) {
        return build(MOUSE_WHEEL, out -> out.writeInt(rotation));
    }

    public static Message key(boolean pressed, int keyCode) {
        return build(pressed ? KEY_PRESS : KEY_RELEASE, out -> out.writeInt(keyCode));
    }

    // ---------------------------------------------------------------- 주소 스캔

    public static Message discoverRequest(long senderId) {
        return build(DISCOVER_REQUEST, out -> out.writeLong(senderId));
    }

    public static Message discoverReply(long senderId, String hostName, int tcpPort) {
        return build(DISCOVER_REPLY, out -> {
            out.writeLong(senderId);
            out.writeUTF(hostName);
            out.writeInt(tcpPort);
        });
    }

    @FunctionalInterface
    private interface PayloadWriter {
        void write(DataOutputStream out) throws IOException;
    }

    private static Message build(MessageHeader header, PayloadWriter writer) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(32);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writer.write(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e); // 메모리 스트림이라 실제로는 발생하지 않음
        }
        return new Message(header, bytes.toByteArray());
    }
}
