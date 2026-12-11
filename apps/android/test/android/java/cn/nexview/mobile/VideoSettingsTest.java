package cn.nexview.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class VideoSettingsTest {
    private final RemoteVideoSettings.Values first=new RemoteVideoSettings.Values(1,30,2),second=new RemoteVideoSettings.Values(0,60,1);
    private void same(RemoteVideoSettings.Values expected,RemoteVideoSettings.Values actual){assertEquals(expected.quality,actual.quality);assertEquals(expected.frameRate,actual.frameRate);assertEquals(expected.preference,actual.preference);}

    @Test public void acknowledgementCommitsAndRejectionRollsBack(){
        RemoteVideoSettings state=new RemoteVideoSettings(1);state.setSupported(true);long id=state.begin(first);assertTrue(state.pending);same(new RemoteVideoSettings.Values(1,30,1),state.applied);
        state.receive(first,id,true);same(first,state.selection);assertFalse(state.pending);assertFalse(state.failed);state.expire(id);assertFalse(state.failed);
        id=state.begin(second);state.receive(second,id,false);same(first,state.selection);assertTrue(state.failed);state.begin(second);assertFalse(state.failed);
    }

    @Test public void bitrateChangesRequireMatchingAcknowledgementAndRestoreAuto() throws Exception {
        RemoteVideoSettings state=new RemoteVideoSettings(1);
        RemoteVideoSettings.Values cap=new RemoteVideoSettings.Values(1,30,1,7);
        assertEquals(7_000_000,cap.bitrateBps());
        state.setSupported(true,false,false);
        assertEquals(-1,state.begin(cap));
        state.setSupported(true,false,true);
        long firstId=state.begin(cap);
        org.json.JSONObject reply=new org.json.JSONObject().put("type","deskhub_preview_status")
                .put("version",1).put("request_id",firstId-1).put("accepted",true);
        assertFalse(state.receivePreview(reply));
        assertTrue(state.pending);
        assertTrue(state.receivePreview(reply.put("request_id",firstId)));
        assertEquals(7,state.applied.bitrateMbps);
        long secondId=state.begin(new RemoteVideoSettings.Values(1,30,1));
        assertTrue(state.receivePreview(reply.put("request_id",secondId).put("accepted",false)));
        assertEquals(7,state.selection.bitrateMbps);
        long thirdId=state.begin(new RemoteVideoSettings.Values(1,30,1));
        assertTrue(state.receivePreview(reply.put("request_id",thirdId).put("accepted",true)));
        assertEquals(0,state.applied.bitrateMbps);
    }

    @Test public void timeoutLateReplyAndCapabilityLoss(){
        RemoteVideoSettings state=new RemoteVideoSettings(1);state.setSupported(true);long id=state.begin(first);state.expire(id);assertTrue(state.failed);same(new RemoteVideoSettings.Values(1,30,1),state.selection);
        state.receive(first,id,true);same(first,state.selection);assertFalse(state.failed);
        id=state.begin(second);state.setSupported(false);state.receive(second,id,true);state.expire(id);same(first,state.selection);assertFalse(state.failed);assertFalse(state.pending);
    }

}
