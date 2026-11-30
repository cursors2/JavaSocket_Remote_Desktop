package syncdesktop.util;

/** 데몬 스레드 생성 도우미. 창을 닫으면 프로그램이 바로 끝나도록 모든 작업 스레드를 데몬으로 만든다. */
public final class Threads {

    private Threads() {
    }

    public static Thread daemon(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }
}
