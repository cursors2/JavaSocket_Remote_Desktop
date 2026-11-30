package syncdesktop.header;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.net.ProtocolException;

/**
 * 모든 메시지 앞에 붙는 헤더를 읽고 쓴다.
 * <pre>
 * [매직 2바이트 "SD"][버전 1바이트][종류 1바이트]
 * </pre>
 * 매직과 버전은 항상 맨 앞 같은 자리에 둔다. 그래야 형식이 바뀐 뒤에도
 * 옛 버전 프로그램이 "버전이 다르다"는 것만은 알아차리고 안전하게 연결을 끊을 수 있다.
 * 매직은 같은 포트로 들어온 다른 프로그램의 데이터를 걸러낸다.
 */
public final class HeaderCodec {

    /** 매직. 값 'SD'.  */
    public static final short MAGIC = 0x5344;
    /** 메시지 형식 버전. 메시지 형식이나 내용 구성이 바뀌면 올린다. */
    public static final byte VERSION = 1;
    /** 헤더 크기 (바이트) */
    public static final int SIZE = 4;

    private HeaderCodec() {
    }

    public static void write(DataOutput out, MessageHeader header) throws IOException {
        out.writeShort(MAGIC);
        out.writeByte(VERSION);
        out.writeByte(header.code());
    }

    /**
     * 헤더를 읽어 메시지 종류를 돌려준다.
     *
     * @throws ProtocolException 이 프로그램의 메시지가 아닐 때
     * @throws VersionMismatchException 버전이 다를 때
     */
    public static MessageHeader read(DataInput in) throws IOException {
        if (in.readShort() != MAGIC) {
            throw new ProtocolException("Sync Desktop 메시지가 아닙니다.");
        }
        byte version = in.readByte();
        if (version != VERSION) {
            throw new VersionMismatchException(version);
        }
        return MessageHeader.fromCode(in.readByte());
    }
}
