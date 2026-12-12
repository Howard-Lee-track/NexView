package cn.nexview.mobile;

import org.json.JSONObject;

final class RemoteCursorState {
    private static final int LEGACY = 0, SEPARATE = 1, EMBEDDED = 2, HIDDEN = 3, UNKNOWN = 4;
    private static final int NO_POINTING_DEVICE = 3;
    private static final int DEFAULT = 0, NONE = 1, LAST_SHAPE = 28;
    private boolean received;
    private long sequence;
    private int renderMode = LEGACY;
    private int hiddenReason;
    private int shape = DEFAULT;
    private boolean visible = true;
    boolean positionUpdate, positionValid;
    int display = -1;
    float x = .5f, y = .5f, offsetX, offsetY;

    boolean receive(JSONObject state) {
        if (state == null) return false;
        long next = state.optLong("seq", -1);
        if (next < 0 || next > 0xffffffffL || (received && (int) (next - sequence) <= 0)) return false;
        received = true;
        sequence = next;
        int mode = state.optInt("render_mode", LEGACY);
        positionUpdate = mode != UNKNOWN && state.optBoolean("position_update", true);
        if (mode == UNKNOWN) return false;

        renderMode = mode >= LEGACY && mode <= HIDDEN ? mode : LEGACY;
        visible = state.optBoolean("visible", true);
        shape = state.optInt("shape", DEFAULT);
        if (shape < DEFAULT || shape > LAST_SHAPE) shape = DEFAULT;
        hiddenReason = state.optInt("hidden_reason", 0);
        offsetX = offset(state.optDouble("visual_offset_x", 0));
        offsetY = offset(state.optDouble("visual_offset_y", 0));
        if (positionUpdate) {
            positionValid = state.optBoolean("position_valid", false);
            display = state.optInt("display_id", -1);
            x = fraction(state.optDouble("x", .5));
            y = fraction(state.optDouble("y", .5));
        }
        return true;
    }

    void onLocalPointer(int localDisplay) {
        if (positionValid) display = localDisplay;
    }

    boolean shouldDraw(int localDisplay, boolean pointerUsed) {
        if (positionValid && display >= 0 && display != localDisplay) return false;
        if (renderMode == EMBEDDED) return false;
        if (renderMode == HIDDEN) return hiddenReason == NO_POINTING_DEVICE && pointerUsed;
        return (renderMode == SEPARATE || visible) && shape != NONE;
    }

    // Older hosts suppress position echoes during input. Fall back to local
    // motion if no fresh sample is available and resume on the next report.
    static boolean useHostPosition(long host, long local) {
        return host >= 0 && (local < 0 || local - host <= 180);
    }

    int shapeForDrawing() { return renderMode == HIDDEN ? DEFAULT : shape; }

    private static float fraction(double value) {
        return Double.isFinite(value) ? (float) Math.max(0, Math.min(1, value)) : .5f;
    }

    private static float offset(double value) {
        return Double.isFinite(value) ? (float) Math.max(-1, Math.min(1, value)) : 0f;
    }
}
