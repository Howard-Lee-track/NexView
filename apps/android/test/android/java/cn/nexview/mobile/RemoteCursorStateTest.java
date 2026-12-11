package cn.nexview.mobile;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RemoteCursorStateTest {
    private JSONObject cursor(long id, int mode, int shape, boolean position, int display) throws Exception {
        return new JSONObject().put("seq", id).put("visible", true).put("shape", shape)
                .put("render_mode", mode).put("position_valid", true).put("position_update", position)
                .put("display_id", display).put("x", .25).put("y", .75);
    }

    @Test public void shapeOnlyPacketsKeepPositionAndOlderPacketsAreIgnored() throws Exception {
        RemoteCursorState state = new RemoteCursorState();
        assertTrue(state.receive(cursor(0xffffffffL, 1, 7, true, 1)));
        assertFalse(state.shouldDraw(0, false));
        assertTrue(state.receive(cursor(0, 1, 3, false, 0)));
        assertFalse(state.positionUpdate);
        assertEquals(1, state.display);
        assertEquals(.25f, state.x, 0f);
        assertEquals(3, state.shapeForDrawing());
        assertFalse(state.receive(cursor(0xffffffffL, 1, 0, true, 0)));
    }

    @Test public void embeddedAndHiddenCursorAvoidDuplicates() throws Exception {
        RemoteCursorState state = new RemoteCursorState();
        assertTrue(state.receive(cursor(10, 2, 0, true, 0)));
        assertFalse(state.shouldDraw(0, true));
        assertFalse(state.receive(cursor(11, 4, 0, false, 0)));
        assertFalse(state.shouldDraw(0, true));
        assertTrue(state.receive(cursor(12, 3, 1, true, 0).put("hidden_reason", 3)));
        assertFalse(state.shouldDraw(0, false));
        assertTrue(state.shouldDraw(0, true));
    }
}
