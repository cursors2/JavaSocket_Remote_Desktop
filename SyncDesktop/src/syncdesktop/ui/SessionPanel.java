package syncdesktop.ui;

/** 홈 화면 말고 공유/접속 중에 보이는 화면. 화면을 벗어날 때 연결을 정리한다. */
interface SessionPanel {

    /** EDT에서 호출된다. 여러 번 불려도 안전해야 한다. */
    void shutdown();
}
