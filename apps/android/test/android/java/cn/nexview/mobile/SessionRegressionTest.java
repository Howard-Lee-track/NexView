package cn.nexview.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SessionRegressionTest {
    @Test public void retriesWaitForReadinessAndStopAtTwo() {
        SessionDiagnostics d = new SessionDiagnostics(100, false);
        assertFalse(d.requestFrame(2000));
        d.connected(2100);
        assertFalse(d.requestFrame(3599));
        assertTrue(d.requestFrame(3600));
        assertFalse(d.requestFrame(6099));
        assertTrue(d.requestFrame(6100));
        assertFalse(d.requestFrame(9999));
        d.rendered(10500);
        d.rendered(10600);
        assertEquals("10400 ms", d.firstFrameTime());
    }

    @Test public void successfulFrameCancelsRetries() {
        SessionDiagnostics d = new SessionDiagnostics(0, true);
        d.connected(100);
        d.rendered(500);
        assertFalse(d.requestFrame(9000));
    }

    @Test public void samplingWrapsAndExpiresSeparatelyFromDecoderReports() throws Exception {
        RemoteNetworkStatistics s = new RemoteNetworkStatistics();
        for (int i = 1; i <= 300; i++) s.frame(i, i, 1920, 1080, i / 1000.0);
        assertEquals(240, s.snapshot(.5).fps);
        assertEquals(180.5, s.snapshot(.5).latency, .001);
        assertEquals(0, s.snapshot(1.31).fps);
        s.receive(new RemoteNetworkStatistics.Report(new JSONObject().put("decodedFrames", 10)), 2);
        s.receive(new RemoteNetworkStatistics.Report(new JSONObject().put("decodedFrames", 100)), 3.5);
        assertEquals(60, s.snapshot(3.5).decodedFps);
        assertEquals(-1, s.snapshot(6.5).decodedFps);
    }

    @Test public void cacheMatchesLegacyKeysAfterEvictionAndServerChange() throws Exception {
        for (String server : new String[]{"a:1", "b:1", "a:1"}) {
            for (int i = 0; i <= 25; ++i) {
                String id = "电脑" + (i % 25);
                byte[] data = new JSONArray().put(server).put(id).toString().getBytes(StandardCharsets.UTF_8);
                StringBuilder hex = new StringBuilder();
                for (byte b : MessageDigest.getInstance("SHA-256").digest(data))
                    hex.append(String.format(Locale.ROOT, "%02x", b & 255));
                assertEquals(hex.toString(), DeviceKey.forRemote(server, id));
                assertEquals(hex.toString(), DeviceKey.forRemote(server, id));
            }
        }
    }
}
