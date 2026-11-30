package syncdesktop.header;

import java.net.ProtocolException;

/**
 * 이 프로그램이 주고받는 모든 메시지의 종류. 헤더 안에서 1바이트 코드로 전송된다.
 * <p>
 * 헤더 형식 ({@link HeaderCodec}): [매직 2바이트][버전 1바이트][종류 1바이트]<br>
 * TCP 메시지 형식: [헤더 4바이트][내용 길이 4바이트][내용]<br>
 * UDP 메시지 형식: [헤더 4바이트][내용]<br>
 * 각 종류 위의 주석은 내용 구성이다. 구성을 바꾸면 {@link HeaderCodec#VERSION}을 올린다.
 */
public enum MessageHeader {

    // ---------------------------------------------------------------- 호스트 → 뷰어 (TCP)
    /** UTF 컴퓨터 이름 */
    WELCOME(1),
    /** 내용 없음. 접속 인원 초과 */
    SERVER_FULL(2),
    /** JPEG 바이트 */
    FRAME(3),
    /** 내용 없음 */
    CONTROL_GRANTED(4),
    /** 내용 없음 */
    CONTROL_DENIED(5),
    /** 내용 없음. 스스로 반납했거나 호스트가 회수함 */
    CONTROL_RELEASED(6),
    /** UTF 현재 제어자 이름 (빈 문자열이면 없음) */
    CONTROLLER_CHANGED(7),

    // ---------------------------------------------------------------- 뷰어 → 호스트 (TCP)
    /** 내용 없음 */
    CONTROL_REQUEST(20),
    /** 내용 없음 */
    CONTROL_RELEASE(21),
    /** float x, float y (0~1 비율 좌표) */
    MOUSE_MOVE(30),
    /** float x, float y, int 버튼(1~3) */
    MOUSE_PRESS(31),
    /** float x, float y, int 버튼(1~3) */
    MOUSE_RELEASE(32),
    /** int 회전량 */
    MOUSE_WHEEL(33),
    /** int KeyEvent 키 코드 */
    KEY_PRESS(40),
    /** int KeyEvent 키 코드 */
    KEY_RELEASE(41),

    // ---------------------------------------------------------------- 주소 스캔 (UDP 브로드캐스트)
    /** long 보낸 프로그램 ID */
    DISCOVER_REQUEST(50),
    /** long 프로그램 ID, UTF 컴퓨터 이름, int TCP 포트 */
    DISCOVER_REPLY(51);

    private static final MessageHeader[] BY_CODE = new MessageHeader[128];

    static {
        for (MessageHeader header : values()) {
            BY_CODE[header.code] = header;
        }
    }

    private final byte code;

    MessageHeader(int code) {
        this.code = (byte) code;
    }

    public byte code() {
        return code;
    }

    public static MessageHeader fromCode(byte code) throws ProtocolException {
        MessageHeader header = (code >= 0 && code < BY_CODE.length) ? BY_CODE[code] : null;
        if (header == null) {
            throw new ProtocolException("알 수 없는 메시지 헤더: " + code);
        }
        return header;
    }
}
