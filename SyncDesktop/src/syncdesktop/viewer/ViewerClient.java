package syncdesktop.viewer;

import static syncdesktop.header.MessageHeader.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.ProtocolException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;

import syncdesktop.header.VersionMismatchException;
import syncdesktop.protocol.Message;
import syncdesktop.protocol.MessageChannel;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.Threads;

/**
 * 원격 화면을 보는 쪽(뷰어)의 네트워크 클라이언트.
 * Listener 콜백은 수신 스레드에서 호출되므로 UI에서는 EDT로 넘겨서 처리해야 한다.
 * 보내는 함수들은 호출한 스레드(EDT)를 막지 않는다.
 */
public final class ViewerClient {

    public interface Listener {
        void onConnected(String hostName);

        void onFrame(BufferedImage frame);

        void onControlGranted();

        void onControlDenied();

        void onControlReleased();

        /** controller가 빈 문자열이면 제어 중인 사람이 없다. */
        void onControllerChanged(String controller);

        /** 사용자가 직접 끊은 경우에는 호출되지 않는다. */
        void onDisconnected(String reason);
    }

    /** 서버가 알려준 이유로 연결을 끝낼 때 쓴다. */
    private static final class HostClosedException extends IOException {
        HostClosedException(String message) {
            super(message);
        }
    }

    private static final int CONNECT_TIMEOUT_MS = 5000;

    private final Listener listener;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> Threads.daemon("viewer-send", r));
    private final AtomicReference<Message> pendingMove = new AtomicReference<>();
    private volatile MessageChannel channel;
    private volatile boolean closedByUser;

    public ViewerClient(Listener listener) {
        this.listener = listener;
    }

    /** 백그라운드에서 접속을 시작한다. */
    public void connect(String host, int port) {
        Threads.daemon("viewer-receive", () -> run(host, port)).start();
    }

    public void disconnect() {
        closedByUser = true;
        close();
    }

    public void requestControl() {
        send(Message.of(CONTROL_REQUEST));
    }

    public void releaseControl() {
        send(Message.of(CONTROL_RELEASE));
    }

    /** 마우스 이동은 자주 발생하므로 아직 안 나간 이동이 있으면 최신 위치로 덮어쓴다. */
    public void mouseMove(float x, float y) {
        if (pendingMove.getAndSet(Protocol.mouseMove(x, y)) == null) {
            submit(() -> {
                Message move = pendingMove.getAndSet(null);
                if (move != null) {
                    write(move);
                }
            });
        }
    }

    public void mousePress(float x, float y, int button) {
        send(Protocol.mouseButton(true, x, y, button));
    }

    public void mouseRelease(float x, float y, int button) {
        send(Protocol.mouseButton(false, x, y, button));
    }

    public void mouseWheel(int rotation) {
        send(Protocol.mouseWheel(rotation));
    }

    public void keyPress(int keyCode) {
        send(Protocol.key(true, keyCode));
    }

    public void keyRelease(int keyCode) {
        send(Protocol.key(false, keyCode));
    }

    // ---------------------------------------------------------------- 수신

    private void run(String host, int port) {
        String reason = "호스트와의 연결이 끊어졌습니다.";
        try {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                channel = new MessageChannel(socket);
            } catch (IOException e) {
                socket.close();
                throw e;
            }
            if (closedByUser) {
                return;
            }
            while (true) {
                handle(channel.read());
            }
        } catch (HostClosedException | VersionMismatchException e) {
            reason = e.getMessage();
        } catch (ProtocolException e) {
            reason = "Sync Desktop 호스트가 아니거나 잘못된 데이터를 받았습니다.";
        } catch (UnknownHostException e) {
            reason = "주소를 찾을 수 없습니다: " + host;
        } catch (SocketTimeoutException e) {
            reason = "연결 시간이 초과되었습니다. 주소와 방화벽 설정을 확인하세요.";
        } catch (ConnectException e) {
            reason = "호스트에 연결할 수 없습니다. 주소와 포트를 확인하세요.";
        } catch (EOFException e) {
            // 기본 메시지 사용
        } catch (IOException e) {
            reason = "연결 오류: " + e.getMessage();
        } finally {
            close();
            if (!closedByUser) {
                listener.onDisconnected(reason);
            }
        }
    }

    private void handle(Message message) throws IOException {
        DataInputStream in = message.reader();
        switch (message.header()) {
            case WELCOME -> listener.onConnected(in.readUTF());
            case SERVER_FULL -> throw new HostClosedException("호스트의 접속 인원이 가득 찼습니다.");
            case FRAME -> {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(message.payload()));
                if (image != null) {
                    listener.onFrame(image);
                }
            }
            case CONTROL_GRANTED -> listener.onControlGranted();
            case CONTROL_DENIED -> listener.onControlDenied();
            case CONTROL_RELEASED -> listener.onControlReleased();
            case CONTROLLER_CHANGED -> listener.onControllerChanged(in.readUTF());
            default -> {
                // 호스트가 보낼 수 없는 메시지는 무시
            }
        }
    }

    // ---------------------------------------------------------------- 송신

    /** 쌓여 있는 마우스 이동을 먼저 보낸 뒤 메시지를 보내 순서가 뒤바뀌지 않게 한다. */
    private void send(Message message) {
        Message move = pendingMove.getAndSet(null);
        submit(() -> {
            if (move != null) {
                write(move);
            }
            write(message);
        });
    }

    private void submit(Runnable task) {
        if (closedByUser) {
            return;
        }
        try {
            sender.execute(task);
        } catch (RejectedExecutionException ignored) {
            // 이미 닫힘
        }
    }

    private void write(Message message) {
        MessageChannel current = channel;
        if (current == null) {
            return;
        }
        try {
            current.send(message);
        } catch (IOException e) {
            current.close(); // 수신 스레드가 끊김을 감지해 알린다
        }
    }

    private void close() {
        MessageChannel current = channel;
        if (current != null) {
            current.close();
        }
        sender.shutdownNow();
    }
}
