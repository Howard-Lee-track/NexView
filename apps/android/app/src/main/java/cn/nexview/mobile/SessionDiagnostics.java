package cn.nexview.mobile;

/** Only fixed labels, monotonic durations and aggregate counters may leave the session. */
final class SessionDiagnostics {
    private final long start;
    private volatile long ready = -1;
    private volatile long firstFrame = -1;
    private volatile String stage;
    private volatile int retries;
    private volatile int errorCode = -1;

    SessionDiagnostics(long now, boolean direct) {
        start = now;
        stage = direct ? "IP 直连" : "连接信令";
    }

    void checkingHost() { stage = "等待主机"; }
    void negotiating() { stage = "直连协商与身份验证"; }
    void failed(int code) { errorCode = code; }
    void connected(long now) { ready = now; }
    void rendered(long now) {
        if (firstFrame < 0) firstFrame = now;
    }

    // Called on the serialized RTC queue. A session has one retry budget.
    boolean requestFrame(long now) {
        if (ready < 0 || firstFrame >= 0 || retries >= 2) return false;
        if (now - ready < (retries == 0 ? 1500 : 4000)) return false;
        retries++;
        return true;
    }

    String firstFrameTime() {
        return firstFrame < 0 ? "—" : (firstFrame - start) + " ms";
    }

    String summary(long now) {
        String phase = firstFrame >= 0 ? "已出画面" : ready >= 0 ? "等待首帧" : stage;
        return phase + " · " + (now - start) + " ms"
                + " · 建连 " + (ready < 0 ? "—" : (ready - start) + " ms")
                + " · 首帧 " + firstFrameTime() + " · 请求补帧 " + retries
                + (errorCode < 0 ? "" : " · 连接状态码 " + errorCode);
    }
}
