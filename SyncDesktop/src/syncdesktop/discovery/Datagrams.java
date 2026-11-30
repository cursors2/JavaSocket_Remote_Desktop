package syncdesktop.discovery;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.DatagramPacket;
import java.security.SecureRandom;

import syncdesktop.header.HeaderCodec;
import syncdesktop.header.MessageHeader;
import syncdesktop.protocol.Message;

/** 주소 스캔용 UDP 패킷 변환. 형식은 [헤더 4바이트 (매직, 버전, 종류)][내용] 이다. */
final class Datagrams {

    static final int MAX_SIZE = 512;

    /** 이 프로그램 실행마다 다른 ID. 내 컴퓨터가 보낸 패킷을 걸러낼 때 쓴다. */
    static final long INSTANCE_ID = new SecureRandom().nextLong();

    private Datagrams() {
    }

    static byte[] encode(Message message) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(HeaderCodec.SIZE + message.payload().length);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            HeaderCodec.write(out, message.header());
            out.write(message.payload());
        } catch (IOException e) {
            throw new UncheckedIOException(e); // 메모리 스트림이라 실제로는 발생하지 않음
        }
        return bytes.toByteArray();
    }

    /**
     * 패킷을 메시지로 바꾼다. 다른 프로그램의 패킷이거나 버전이 다르면 예외를 던진다.
     */
    static Message decode(DatagramPacket packet) throws IOException {
        DataInputStream in = new DataInputStream(
                new ByteArrayInputStream(packet.getData(), packet.getOffset(), packet.getLength()));
        MessageHeader header = HeaderCodec.read(in);
        return new Message(header, in.readAllBytes());
    }
}
