package syncdesktop.host;

import static syncdesktop.header.MessageHeader.*;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import syncdesktop.protocol.Message;
import syncdesktop.protocol.MessageChannel;
import syncdesktop.protocol.Protocol;
import syncdesktop.util.NetworkAddresses;
import syncdesktop.util.Threads;

/**
 * 화면을 공유하는 쪽(호스트)의 서버.
 * <ul>
 *   <li>정해진 FPS로 화면을 캡처해 모든 뷰어에게 보낸다.</li>
 *   <li>제어권은 한 번에 한 뷰어만 가질 수 있고, 그 뷰어의 입력만 적용한다.</li>
 * </ul>
 * Listener 콜백은 작업 스레드에서 호출되므로 UI에서는 EDT로 넘겨서 처리해야 한다.
 */
public final class HostServer {

    public record Settings(int port, int maxViewers, int fps) {
    }

    /** UI에 보여줄 서버 상태. controller가 null이면 제어 중인 사람이 없다. */
    public record Status(boolean running, int port, int maxViewers, List<String> viewers, String controller) {
    }

    public interface Listener {
        void onStatusChanged(Status status);

        void onError(String message);
    }

    private static final int MAX_FRAME_WIDTH = 1600;
    private static final float JPEG_QUALITY = 0.6f;

    private final Settings settings;
    private final Listener listener;
    private final List<ViewerSession> sessions = new CopyOnWriteArrayList<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Object statusLock = new Object();

    private final Object controlLock = new Object();
    private ViewerSession controller; // controlLock으로 보호

    private volatile boolean running;
    private volatile boolean captureErrorReported;
    private String hostName;
    private ServerSocket serverSocket;
    private ScheduledExecutorService captureLoop;
    private ScreenCapturer capturer;
    private InputInjector injector;

    public HostServer(Settings settings, Listener listener) {
        this.settings = settings;
        this.listener = listener;
    }

    /** 서버를 시작한다. 포트를 쓸 수 없으면 예외를 던진다. */
    public synchronized void start() throws IOException, AWTException {
        if (running) {
            return;
        }
        Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        ScreenCapturer newCapturer = new ScreenCapturer(bounds, MAX_FRAME_WIDTH, JPEG_QUALITY);
        try {
            injector = new InputInjector(bounds);
            serverSocket = new ServerSocket(settings.port());
        } catch (IOException | AWTException e) {
            newCapturer.dispose();
            throw e;
        }
        capturer = newCapturer;
        hostName = NetworkAddresses.hostName();
        running = true;

        Threads.daemon("host-accept", this::acceptLoop).start();
        captureLoop = Executors.newSingleThreadScheduledExecutor(r -> Threads.daemon("host-capture", r));
        long periodMs = Math.max(1, 1000L / Math.max(1, settings.fps()));
        captureLoop.scheduleAtFixedRate(this::broadcastFrame, 0, periodMs, TimeUnit.MILLISECONDS);
        publishStatus();
    }

    /** 서버를 멈추고 모든 뷰어 연결을 끊는다. */
    public void stop() {
        synchronized (this) {
            if (!running) {
                return;
            }
            running = false;
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // 무시
        }
        captureLoop.shutdownNow();
        try {
            captureLoop.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        for (ViewerSession session : sessions) {
            session.close();
        }
        sessions.clear();
        synchronized (controlLock) {
            controller = null;
        }
        injector.releaseAll();
        capturer.dispose();
        publishStatus();
    }

    /** 접속한 모든 뷰어의 연결을 끊는다. 서버는 계속 새 접속을 받는다. */
    public void disconnectAll() {
        for (ViewerSession session : sessions) {
            session.close();
        }
    }

    /** 호스트가 현재 제어자의 제어권을 강제로 회수한다. */
    public void revokeControl() {
        ViewerSession previous;
        synchronized (controlLock) {
            previous = controller;
            controller = null;
        }
        if (previous != null) {
            injector.releaseAll();
            previous.send(Message.of(CONTROL_RELEASED));
            controllerChanged();
        }
    }

    // ---------------------------------------------------------------- 접속 처리

    private void acceptLoop() {
        while (running) {
            try {
                admit(serverSocket.accept());
            } catch (IOException e) {
                if (!running || serverSocket.isClosed()) {
                    break;
                }
                listener.onError("접속 처리 중 오류: " + e.getMessage());
            }
        }
    }

    private void admit(Socket socket) {
        MessageChannel channel;
        try {
            channel = new MessageChannel(socket);
        } catch (IOException e) {
            closeQuietly(socket);
            return;
        }

        if (sessions.size() >= settings.maxViewers()) {
            try {
                channel.send(Message.of(SERVER_FULL));
            } catch (IOException ignored) {
                // 어차피 끊을 연결
            }
            channel.close();
            return;
        }

        ViewerSession session = new ViewerSession(nextId.getAndIncrement(), channel, this);
        sessions.add(session);
        session.send(Protocol.welcome(hostName));
        session.send(Protocol.controllerChanged(controllerName()));
        session.start();
        if (!running) { // 접속 도중에 서버가 멈춘 경우
            session.close();
            return;
        }
        publishStatus();
    }

    void onSessionClosed(ViewerSession session) {
        sessions.remove(session);
        boolean wasController;
        synchronized (controlLock) {
            wasController = (controller == session);
            if (wasController) {
                controller = null;
            }
        }
        if (wasController) {
            injector.releaseAll();
            controllerChanged();
        } else {
            publishStatus();
        }
    }

    // ---------------------------------------------------------------- 화면 전송

    private void broadcastFrame() {
        if (sessions.isEmpty()) {
            return;
        }
        // 여기서 예외가 밖으로 나가면 스케줄이 멈추므로 모두 잡는다.
        try {
            Message frame = Protocol.frame(capturer.captureJpeg());
            for (ViewerSession session : sessions) {
                session.offerFrame(frame);
            }
            captureErrorReported = false;
        } catch (Throwable t) {
            if (running && !captureErrorReported) {
                captureErrorReported = true;
                listener.onError("화면 캡처 실패: " + t);
            }
        }
    }

    // ---------------------------------------------------------------- 메시지 처리

    void onMessage(ViewerSession session, Message message) throws IOException {
        switch (message.header()) {
            case CONTROL_REQUEST -> requestControl(session);
            case CONTROL_RELEASE -> releaseControl(session);
            case MOUSE_MOVE, MOUSE_PRESS, MOUSE_RELEASE, MOUSE_WHEEL, KEY_PRESS, KEY_RELEASE -> {
                if (hasControl(session)) {
                    inject(message);
                }
            }
            default -> {
                // 뷰어가 보낼 수 없는 메시지는 무시
            }
        }
    }

    private void inject(Message message) throws IOException {
        DataInputStream in = message.reader();
        switch (message.header()) {
            case MOUSE_MOVE -> {
                float x = in.readFloat();
                float y = in.readFloat();
                injector.moveTo(x, y);
            }
            case MOUSE_PRESS -> {
                float x = in.readFloat();
                float y = in.readFloat();
                injector.mousePress(x, y, in.readInt());
            }
            case MOUSE_RELEASE -> {
                float x = in.readFloat();
                float y = in.readFloat();
                injector.mouseRelease(x, y, in.readInt());
            }
            case MOUSE_WHEEL -> injector.mouseWheel(in.readInt());
            case KEY_PRESS -> injector.keyPress(in.readInt());
            case KEY_RELEASE -> injector.keyRelease(in.readInt());
            default -> {
                // 입력 메시지가 아님
            }
        }
    }

    private void requestControl(ViewerSession session) {
        boolean granted;
        synchronized (controlLock) {
            granted = (controller == null || controller == session);
            if (granted) {
                controller = session;
            }
        }
        session.send(Message.of(granted ? CONTROL_GRANTED : CONTROL_DENIED));
        if (granted) {
            controllerChanged();
        }
    }

    private void releaseControl(ViewerSession session) {
        boolean released;
        synchronized (controlLock) {
            released = (controller == session);
            if (released) {
                controller = null;
            }
        }
        if (released) {
            injector.releaseAll();
            session.send(Message.of(CONTROL_RELEASED));
            controllerChanged();
        }
    }

    private boolean hasControl(ViewerSession session) {
        synchronized (controlLock) {
            return controller == session;
        }
    }

    // ---------------------------------------------------------------- 상태 알림

    private void controllerChanged() {
        Message message = Protocol.controllerChanged(controllerName());
        for (ViewerSession session : sessions) {
            session.send(message);
        }
        publishStatus();
    }

    private String controllerName() {
        synchronized (controlLock) {
            return controller == null ? null : controller.name();
        }
    }

    /**
     * 상태를 알린다. 여러 스레드에서 불리므로, 상태를 만드는 것과 알리는 것을 한 번에 묶어
     * 나중 상태가 먼저 도착하는 일이 없게 한다. (리스너는 EDT로 넘기기만 하므로 막히지 않는다)
     */
    private void publishStatus() {
        synchronized (statusLock) {
            List<String> viewers = sessions.stream().map(ViewerSession::name).toList();
            listener.onStatusChanged(new Status(running, settings.port(), settings.maxViewers(), viewers, controllerName()));
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 무시
        }
    }
}
