package syncdesktop.header;

import java.net.ProtocolException;

/** 상대 프로그램의 메시지 버전이 내 버전과 다를 때 발생한다. */
public final class VersionMismatchException extends ProtocolException {

    private static final long serialVersionUID = 1L;

    private final int remoteVersion;

    public VersionMismatchException(int remoteVersion) {
        super("프로그램 버전이 다릅니다. (상대 " + remoteVersion + ", 내 프로그램 " + HeaderCodec.VERSION + ")");
        this.remoteVersion = remoteVersion;
    }

    public int remoteVersion() {
        return remoteVersion;
    }
}
