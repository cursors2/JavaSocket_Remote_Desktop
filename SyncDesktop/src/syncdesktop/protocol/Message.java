package syncdesktop.protocol;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.Objects;

import syncdesktop.header.MessageHeader;

/** 메시지 한 개. 헤더와 내용으로 이루어진다. */
public record Message(MessageHeader header, byte[] payload) {

    private static final byte[] EMPTY = new byte[0];

    public Message {
        Objects.requireNonNull(header, "header");
        payload = (payload == null) ? EMPTY : payload;
    }

    /** 내용이 없는 메시지. */
    public static Message of(MessageHeader header) {
        return new Message(header, EMPTY);
    }

    /** 내용을 읽기 위한 스트림. */
    public DataInputStream reader() {
        return new DataInputStream(new ByteArrayInputStream(payload));
    }
}
