package syncdesktop.host;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import syncdesktop.protocol.Message;
import syncdesktop.protocol.MessageChannel;
import syncdesktop.util.Threads;

/**
 * 호스트에 접속한 뷰어 한 명과의 연결.
 * 받기는 전용 스레드에서, 보내기는 전용 전송 큐에서 처리해 느린 뷰어가 다른 뷰어를 막지 않는다.
 * 화면 프레임은 최신 것 하나만 보관하므로 느린 뷰어는 중간 프레임을 건너뛴다.
 */
final class ViewerSession {

    private final int id;
    private final MessageChannel channel;
    private final HostServer server;
    private final String name;
    private final ExecutorService sender;
    private final AtomicReference<Message> pendingFrame = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    ViewerSession(int id, MessageChannel channel, HostServer server) {
        this.id = id;
        this.channel = channel;
        this.server = server;
        this.name = "#" + id + " " + channel.remoteAddress();
        this.sender = Executors.newSingleThreadExecutor(r -> Threads.daemon("viewer-" + id + "-send", r));
    }

    String name() {
        return name;
    }

    void start() {
        Threads.daemon("viewer-" + id + "-read", this::readLoop).start();
    }

    /** 메시지를 전송 큐에 넣는다. 호출한 스레드를 막지 않는다. */
    void send(Message message) {
        submit(() -> write(message));
    }

    /** 최신 프레임을 넘긴다. 이전 프레임이 아직 안 나갔다면 새 프레임으로 바꿔치기한다. */
    void offerFrame(Message frame) {
        if (pendingFrame.getAndSet(frame) == null) {
            submit(this::flushFrame);
        }
    }

    void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        channel.close();
        sender.shutdownNow();
        server.onSessionClosed(this);
    }

    private void flushFrame() {
        Message frame = pendingFrame.getAndSet(null);
        if (frame != null) {
            write(frame);
        }
    }

    private void submit(Runnable task) {
        if (closed.get()) {
            return;
        }
        try {
            sender.execute(task);
        } catch (RejectedExecutionException ignored) {
            // 이미 닫힘
        }
    }

    private void write(Message message) {
        try {
            channel.send(message);
        } catch (IOException e) {
            close();
        }
    }

    private void readLoop() {
        try {
            while (!closed.get()) {
                server.onMessage(this, channel.read());
            }
        } catch (IOException e) {
            // 연결 끊김 또는 잘못된 데이터
        } finally {
            close();
        }
    }
}
