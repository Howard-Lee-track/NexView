package cn.nexview.mobile;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;

@android.annotation.SuppressLint("ViewConstructor") // Constructed only with a live session, never from XML.
final class RemoteVideoView extends FrameLayout implements SurfaceHolder.Callback {
    private final SurfaceView video;
    private int preferredFrameRate;
    private final Cursor cursor;
    private final NativeSession session;
    final RemoteMouseInput mouseInput;
    Runnable remoteFocusChanged;
    Runnable remoteInputStarted = () -> { };
    private final RemoteCursorSprite cursorSprite;
    private final RemoteCursorState remoteCursor = new RemoteCursorState();
    private int cursorDisplay;
    private boolean pointerUsed;
    private long lastLocalMove = -1;
    private long lastHostMove = -1;

    void setHostCursor(boolean enabled) {
        session.hostCursor = enabled;
        updateCursorSprite();
    }
    private boolean surfaceAttached;

    private final GestureDetector gestures;
    private final int dragSlop;
    private final float pinchSlop;
    private final RemoteViewport viewport = new RemoteViewport();
    private int frameWidth = 16, frameHeight = 9;
    private float x = .5f, y = .5f, scrollY;
    private boolean dragging, twoFinger, relative, pinching, viewportPanActive;
    private float lastX,lastY,twoFingerX,twoFingerY;
    private float pinchSpan;
    private long touchRevision;
    private boolean suppressPointerGesture;
    private static final int NO_MOUSE = Integer.MIN_VALUE;
    private int hardwareDragDevice = NO_MOUSE;
    private enum TrackpadPress { NONE, PENDING }
    private TrackpadPress trackpadPress = TrackpadPress.NONE;
    private float trackpadDownX, trackpadDownY;
    private static final int REMOTE_MOUSE_BUTTONS =
            MotionEvent.BUTTON_PRIMARY | MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY;
    private final int[] inputLocation = new int[2];
    private float wheelX, wheelY;
    private boolean gameMode, nativeTouch;
    private final java.util.Set<Integer> contacts = new java.util.HashSet<>();

    void setCursorDisplay(int display) {
        cursorDisplay = display;
        pointerUsed = false;
        lastLocalMove = lastHostMove = -1;
        updateCursorSprite();
    }

    void remoteCursor(org.json.JSONObject state) {
        if (!remoteCursor.receive(state)) return;
        if (remoteCursor.positionUpdate && remoteCursor.positionValid
                && (remoteCursor.display < 0 || remoteCursor.display == cursorDisplay)) {
            lastHostMove = android.os.SystemClock.uptimeMillis();
            // Do not feed a delayed echo back into the next touchpad delta.
            if (lastLocalMove < 0 || lastHostMove - lastLocalMove >= 100) {
                x = remoteCursor.x;
                y = remoteCursor.y;
                mouseInput.syncHost(x, y);
            }
        }
        updateCursorSprite();
    }

    private void updateCursorSprite() {
        if (cursorSprite == null) return;
        boolean visible = cursor.getVisibility() == VISIBLE
                && viewport.width() > 0 && viewport.height() > 0
                && remoteCursor.shouldDraw(cursorDisplay, pointerUsed);
        int visibility = visible ? VISIBLE : INVISIBLE;
        if (cursorSprite.getVisibility() != visibility) cursorSprite.setVisibility(visibility);
        if (!visible) return;
        cursorSprite.setShape(remoteCursor.shapeForDrawing());
        float anchor = cursorSprite.anchor();
        boolean fromHost = session.hostCursor && remoteCursor.positionValid
                && RemoteCursorState.useHostPosition(lastHostMove, lastLocalMove);
        float drawX = fromHost ? remoteCursor.x : x;
        float drawY = fromHost ? remoteCursor.y : y;
        cursorSprite.setTranslationX(viewport.left() + (drawX + remoteCursor.offsetX) * viewport.width() - anchor);
        cursorSprite.setTranslationY(viewport.top() + (drawY + remoteCursor.offsetY) * viewport.height() - anchor);
    }
    boolean nativeTouchEnabled() { return nativeTouch; }
    void setNativeTouch(boolean enabled) {
        releaseMouse();
        nativeTouch = enabled && session.supportsNativeTouch();
    }
    private void cancelContacts() {
        if (contacts.isEmpty()) return;
        contacts.clear();
        session.touch(new float[0]);
    }
    private void nativeTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) { cancelContacts(); return; }
        float[] frame = new float[4 * Math.min(event.getPointerCount(), 10)];
        int size = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (event.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) continue;
            int id = event.getPointerId(i);
            float px = event.getX(i), py = event.getY(i);
            int phase = 1;
            if (action != MotionEvent.ACTION_MOVE) {
                if (i != event.getActionIndex()) continue;
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    if (!viewport.contains(px, py) || contacts.size() >= 10 || !contacts.add(id)) continue;
                    if (contacts.size() == 1 && remoteFocusChanged != null) remoteFocusChanged.run();
                    phase = 0;
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                    phase = 2;
                } else continue;
            }
            if (!contacts.contains(id)) continue;
            frame[size++] = id;
            frame[size++] = phase;
            frame[size++] = viewport.normalizedX(px);
            frame[size++] = viewport.normalizedY(py);
            if (phase == 2) contacts.remove(id);
        }
        if (size > 0) {
            remoteInputStarted.run();
            session.touch(size == frame.length ? frame : java.util.Arrays.copyOf(frame, size));
        }
    }
    void refreshCursorVisibility() {
        boolean hide = (gameMode && session.supportsRelativeMouse());
        cursor.setVisibility(hide ? GONE : VISIBLE);
        updateCursorSprite();
    }
    void setGameMode(boolean active) {
        releaseMouse();
        gameMode = active;
        refreshCursorVisibility();
    }
    void setRelative(boolean value) { releaseMouse(); relative=value; }
    void releaseMouse() {
        clearHardwarePress();
        wheelX = wheelY = 0;
        cancelContacts();
        mouseInput.releaseAll();
        dragging = false;
        suppressPointerGesture = true;
    }
    private boolean suppressPointerGesture() {
        return suppressPointerGesture || mouseInput.hasVirtualButton() || touchRevision != mouseInput.revision();
    }
    RemoteVideoView(Context context, NativeSession session) {
        super(context); this.session = session;
        mouseInput = new RemoteMouseInput(this::sendMouse);
        mouseInput.relativeMotion = this::moveRelative;
        setBackgroundColor(Color.BLACK);
        setFocusable(true);
        setFocusableInTouchMode(true);
        PointerIcon hiddenPointer = PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL);
        setPointerIcon(hiddenPointer);
        video = new SurfaceView(context); video.getHolder().addCallback(this);
        video.setPointerIcon(hiddenPointer);
        addView(video, new LayoutParams(1, 1, android.view.Gravity.CENTER));
        cursor = new Cursor(context);
        cursorSprite = new RemoteCursorSprite(context);
        cursor.setPointerIcon(hiddenPointer);
        // Keep input in container coordinates so transforms never move its hit area.
        addView(cursor, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(cursorSprite, new LayoutParams(cursorSprite.edge(), cursorSprite.edge(), android.view.Gravity.TOP | android.view.Gravity.LEFT));
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return point(e); }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (!twoFinger && !suppressPointerGesture() && point(e)) {
                    cursor.performClick();
                }
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { if (!twoFinger && !dragging && !suppressPointerGesture() && point(e)) click(3, 4); }
            @Override public boolean onScroll(MotionEvent first, MotionEvent current, float dx, float dy) {
                if (twoFinger) return true;
                if (!usesRelativeMotion(current) && !dragging && !suppressPointerGesture()) {
                    if (!point(first)) return true;
                    mouseInput.gestureLeft(true); dragging = true;
                }
                point(current);
                return true;
            }
        });
        // Let the remote desktop detect double-clicks; the default listener consumes the second tap.
        gestures.setOnDoubleTapListener(null);
        // Detect a change in finger spacing even when the fingers start close together.
        dragSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        pinchSlop = dragSlop * .5f;
        cursor.setOnGenericMotionListener((v, event) -> {
            if (isMouse(event)) return hardwareMouse(event);
            if (!point(event)) return true;
            if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                float delta = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                if (delta != 0) session.pointer(x, y, 7, delta > 0 ? 1 : -1);
            }
            return true;
        });
        setContentDescription(L10n.tr("远程桌面：轻触点击，拖动移动，长按右键，双指捏合缩放，放大后三指平移，双指上下滚动"));
    }
    void videoSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        frameWidth = width; frameHeight = height; fit();
    }
    void resetViewport() { releaseMouse(); viewport.reset(); applyViewport(); }
    static Rect previewCrop(int width,int height){
        int w=width,h=height;
        if((long)width*RemotePreviewStore.HEIGHT>(long)height*RemotePreviewStore.WIDTH)w=Math.max(1,height*RemotePreviewStore.WIDTH/RemotePreviewStore.HEIGHT);
        else h=Math.max(1,width*RemotePreviewStore.HEIGHT/RemotePreviewStore.WIDTH);
        return new Rect((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2);
    }
    void capturePreview(java.util.function.Consumer<Bitmap> completion){
        // Copy only the decoded-video Surface, excluding cursor, controls, keyboard and black margins.
        if(!isAttachedToWindow()||!video.getHolder().getSurface().isValid()){completion.accept(null);return;}
        Bitmap image=Bitmap.createBitmap(RemotePreviewStore.WIDTH,RemotePreviewStore.HEIGHT,Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(video.getHolder().getSurface(),previewCrop(frameWidth,frameHeight),image,result->{
                if(result==PixelCopy.SUCCESS)completion.accept(image);else{image.recycle();completion.accept(null);}
            },new Handler(Looper.getMainLooper()));
        }catch(IllegalArgumentException error){image.recycle();completion.accept(null);}
    }
    private void fit() {
        if (getWidth() == 0 || getHeight() == 0) return;
        RemoteViewport active=viewport;
        active.fit(getWidth(), getHeight(), frameWidth, frameHeight);
        video.setLayoutParams(new LayoutParams(active.baseWidth(),active.baseHeight(),android.view.Gravity.CENTER));
        applyViewport();
    }
    private void applyViewport() {
        // Transform the existing Surface without enlarging its decoder buffers.
        RemoteViewport active=viewport;
        video.setScaleX(active.scale()); video.setScaleY(active.scale());
        video.setTranslationX(active.offsetX()); video.setTranslationY(active.offsetY());
        mouseInput.viewportWidth = active.width(); mouseInput.viewportHeight = active.height();
        updateCursorSprite();
    }
    private void sendMouse(float x, float y, int flag, int wheel) {
        this.x = x; this.y = y;
        lastLocalMove = android.os.SystemClock.uptimeMillis();
        if (flag == 1 || flag == 3 || flag == 5) remoteInputStarted.run();
        if((flag==1||flag==3||flag==5)&&remoteFocusChanged!=null)remoteFocusChanged.run();
        session.pointer(x,y,flag,wheel);
        pointerUsed = true;
        remoteCursor.onLocalPointer(cursorDisplay);
        updateCursorSprite();
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        cancelContacts();
        post(this::fit);
    }
    private void moveRelative(float dx, float dy) {
        if (viewport.width() <= 0 || viewport.height() <= 0) return;
        if (!Float.isFinite(dx) || !Float.isFinite(dy) || (dx == 0 && dy == 0)) return;
        float nextX = Math.max(0, Math.min(1, x + dx / viewport.width()));
        float nextY = Math.max(0, Math.min(1, y + dy / viewport.height()));
        viewport.panForPointer(nextX, nextY, y, dy, 18 * getResources().getDisplayMetrics().density);
        applyViewport();
        mouseInput.move(nextX, nextY);
    }
    private boolean usesRelativeMotion(MotionEvent event) {
        return relative && !isMouse(event);
    }
    private boolean point(MotionEvent e) {
        if (gameMode || session.viewOnly) return false;
        boolean touchpad = usesRelativeMotion(e);
        float px=e.getX(),py=e.getY();
        if (!touchpad && !viewport.contains(px,py)) return false;
        if(touchpad){
            if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
                moveRelative(px-lastX,py-lastY);
                lastX=px;lastY=py;
                return true;
            }
        }else{
            int action = e.getActionMasked();
            if ((action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE) &&
                    (px != lastX || py != lastY) &&
                    viewport.panForAbsolutePointer(px, py, 18 * getResources().getDisplayMetrics().density)) {
                applyViewport();
            }
            x=viewport.normalizedX(px);
            y=viewport.normalizedY(py);
        }
        lastX=px;lastY=py;
        mouseInput.move(x,y);
        return true;
    }
    private void click(int down, int up) { mouseInput.click(down,up); }
    private boolean isMouse(MotionEvent event) {
        // Some tablet firmware labels wheel packets as touchpad/finger events.
        return event.getActionMasked() == MotionEvent.ACTION_SCROLL ||
            event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ||
            event.isFromSource(android.view.InputDevice.SOURCE_MOUSE);
    }

    void inputDeviceRemoved(int id) {
        if (hardwareDragDevice == id) {
            mouseInput.hardwareButtons(0);
            clearHardwarePress();
        }
    }

    private void clearHardwarePress() {
        hardwareDragDevice = NO_MOUSE;
        trackpadPress = TrackpadPress.NONE;
    }

    private void pressTrackpadPrimary() {
        float startX = viewport.normalizedX(trackpadDownX);
        float startY = viewport.normalizedY(trackpadDownY);
        if (x != startX || y != startY) mouseInput.move(startX, startY);
        mouseInput.hardwareButtons(MotionEvent.BUTTON_PRIMARY);
    }

    boolean dispatchActiveMouseButton(MotionEvent event) {
        int action = event.getActionMasked();
        if (!isMouse(event) || hardwareDragDevice != event.getDeviceId()
                || (action != MotionEvent.ACTION_BUTTON_PRESS
                    && action != MotionEvent.ACTION_BUTTON_RELEASE)) return false;
        getLocationOnScreen(inputLocation);
        MotionEvent local = MotionEvent.obtain(event);
        local.setLocation(event.getRawX() - inputLocation[0], event.getRawY() - inputLocation[1]);
        try {
            return hardwareMouse(local);
        } finally {
            local.recycle();
        }
    }

    private boolean hardwareMouse(MotionEvent event) {
        if (session.viewOnly) return true;
        if (gameMode || !hasWindowFocus()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) return true;
        int device = event.getDeviceId();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            if (hardwareDragDevice == device) {
                if (action == MotionEvent.ACTION_UP) {
                    if (trackpadPress == TrackpadPress.PENDING) pressTrackpadPrimary();
                    point(event);
                }
                mouseInput.hardwareButtons(0);
                clearHardwarePress();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && hardwareDragDevice == device
                && trackpadPress == TrackpadPress.PENDING) {
            if ((event.getButtonState() & REMOTE_MOUSE_BUTTONS) != 0) {
                mouseInput.hardwareButtons(event.getButtonState());
            } else {
                if (Math.hypot(event.getX() - trackpadDownX, event.getY() - trackpadDownY) <= dragSlop) return true;
                pressTrackpadPrimary();
            }
            trackpadPress = TrackpadPress.NONE;
            point(event);
            return true;
        }
        boolean inside = action == MotionEvent.ACTION_SCROLL ? viewport.contains(event.getX(), event.getY()) : point(event);
        if (action == MotionEvent.ACTION_SCROLL && inside) {
            wheelX += event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            wheelY += event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            int dx = (int) wheelX, dy = (int) wheelY;
            mouseInput.hardwareScroll(dx, dy);
            wheelX -= dx;
            wheelY -= dy;
        } else if (action == MotionEvent.ACTION_BUTTON_RELEASE && hardwareDragDevice == device) {
            int button = event.getActionButton() & REMOTE_MOUSE_BUTTONS;
            if (button != 0) {
                // A real release also invalidates a speculative buttonless trackpad tap.
                trackpadPress = TrackpadPress.NONE;
                mouseInput.hardwareButton(button, false);
            }
        } else if (inside && action == MotionEvent.ACTION_BUTTON_PRESS) {
            int button = event.getActionButton() & REMOTE_MOUSE_BUTTONS;
            if (button == 0) return true;
            if (hardwareDragDevice != device) mouseInput.hardwareButtons(0);
            hardwareDragDevice = device;
            trackpadPress = TrackpadPress.NONE;
            mouseInput.hardwareButton(button, true);
        } else if (inside && action == MotionEvent.ACTION_DOWN) {
            int buttons = event.getButtonState() & REMOTE_MOUSE_BUTTONS;
            if (hardwareDragDevice == device && mouseInput.hasHardwareButtons()) return true;
            mouseInput.hardwareButtons(0);
            hardwareDragDevice = device;
            if (buttons == 0) {
                trackpadDownX = event.getX();
                trackpadDownY = event.getY();
                trackpadPress = TrackpadPress.PENDING;
            } else {
                trackpadPress = TrackpadPress.NONE;
                mouseInput.hardwareButtons(buttons);
            }
        }
        return true;
    }
    private boolean touch(MotionEvent e) {
        if (isMouse(e)) return hardwareMouse(e);
        if (!gameMode && nativeTouchEnabled() && session.supportsNativeTouch()
                && e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
            nativeTouch(e);
            return true;
        }
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            twoFinger = pinching = viewportPanActive = false;
            touchRevision = mouseInput.revision();
            suppressPointerGesture = mouseInput.hasVirtualButton();
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (dragging) { mouseInput.gestureLeft(false); dragging = false; }
            twoFinger = true;
            MotionEvent cancel = MotionEvent.obtain(e); cancel.setAction(MotionEvent.ACTION_CANCEL);
            gestures.onTouchEvent(cancel); cancel.recycle();
        }
        if (twoFinger && e.getPointerCount() >= 2 && (action == MotionEvent.ACTION_MOVE ||
                action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)) {
            updateTwoFingers(e);
        } else if (!twoFinger) {
            gestures.onTouchEvent(e);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragging) mouseInput.gestureLeft(false);
            dragging = false;
            viewport.finishGesture(); applyViewport();
            viewportPanActive = false;
        }
        return true;
    }
    private boolean panWithThree;
    private void updateTwoFingers(MotionEvent event) {
        int action = event.getActionMasked();
        int lifted = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
        int count = event.getPointerCount() - (lifted >= 0 ? 1 : 0);
        panWithThree = count >= 3;
        float focusX = 0, focusY = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == lifted) continue;
            focusX += event.getX(i);
            focusY += event.getY(i);
        }
        focusX /= count;
        focusY /= count;
        float radiusSum = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == lifted) continue;
            radiusSum += (float) Math.hypot(event.getX(i) - focusX, event.getY(i) - focusY);
        }
        float span = Math.max(pinchSlop, 2 * radiusSum / count);
        boolean canMoveViewport = !mouseInput.hasVirtualButton() && viewport.width() > 0;
        if (action == MotionEvent.ACTION_MOVE && canMoveViewport) {
            moveTwoFingers(focusX, focusY, span);
        } else {
            // A change of contacts establishes a new baseline without moving the image.
            pinchSpan = span;
            pinching = false;
            viewportPanActive = viewport.isZoomed() && viewport.contains(focusX, focusY);
            scrollY = focusY;
        }
        twoFingerX = focusX;
        twoFingerY = focusY;
    }
    private void moveTwoFingers(float focusX, float focusY, float span) {
        // Accumulate small span changes until the pinch threshold is crossed.
        if (!panWithThree && Math.abs(span - pinchSpan) >= pinchSlop) pinching = true;
        if (pinching) {
            viewport.zoomBy(span / pinchSpan, twoFingerX, twoFingerY);
            pinchSpan = span;
        }
        if (pinching || (viewport.isZoomed() && (session.viewOnly || panWithThree))) {
            // Pinches can start in the letterbox. A pan alone starts over the image.
            if (pinching || viewportPanActive || viewport.contains(focusX, focusY)) {
                viewportPanActive = true;
                viewport.panBy(focusX - twoFingerX, focusY - twoFingerY);
                applyViewport();
            }
        } else if (viewport.contains(focusX, focusY)) {
            float delta = focusY - scrollY;
            if (Math.abs(delta) > 16 * getResources().getDisplayMetrics().density) {
                session.pointer(x, y, 7, delta > 0 ? 1 : -1);
                scrollY = focusY;
            }
        }
    }
    @Override public boolean onCheckIsTextEditor() { return false; }
    @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) { return null; }
    @Override public PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
        if (!gameMode && viewport.contains(event.getX(), event.getY())) {
            return PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_NULL);
        }
        return super.onResolvePointerIcon(event, pointerIndex);
    }
    @Override public boolean performClick() { super.performClick(); return true; }
    void setStreamFrameRate(int fps) {
        int preferred = fps > 60 ? fps : 0;
        if (preferred == preferredFrameRate) return;
        preferredFrameRate = preferred;
        applySurfaceFrameRate(video.getHolder().getSurface());
    }
    private void applySurfaceFrameRate(Surface surface) {
        if (Build.VERSION.SDK_INT >= 30 && surface.isValid())
            surface.setFrameRate(preferredFrameRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
    }
    boolean isSurfaceAttached() { return surfaceAttached; }
    void markSurfaceDetached() { surfaceAttached = false; }
    void attachSurfaceIfValid() {
        if (session == null) return;
        Surface surface = video.getHolder().getSurface();
        if (surface != null && surface.isValid()) {
            if (preferredFrameRate != 0) applySurfaceFrameRate(surface);
            session.surface(surface);
            surfaceAttached = true;
        }
    }
    @Override public void surfaceCreated(SurfaceHolder holder) {
        attachSurfaceIfValid();
        post(this::fit);
    }
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int width,int height) {
        if (!surfaceAttached) attachSurfaceIfValid();
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        releaseMouse();
        surfaceAttached = false;
        if (session != null) session.surface(null);
    }
    @Override protected void onDetachedFromWindow() { releaseMouse(); super.onDetachedFromWindow(); }
    private final class Cursor extends View {
        Cursor(Context context) {
            super(context);
            setClickable(true);
            setFocusable(false);
            setContentDescription(L10n.tr("远程桌面触控区域"));
        }
        @Override public boolean onCheckIsTextEditor() { return false; }
        @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) { return null; }
        @Override public PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
            if (!gameMode && viewport.contains(event.getX(), event.getY())) {
                return PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_NULL);
            }
            return super.onResolvePointerIcon(event, pointerIndex);
        }
        // GestureDetector calls performClick only after resolving tap vs drag/long press.
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent event) { return touch(event); }
        @Override public boolean performClick() { super.performClick(); click(1, 2); return true; }
    }
}
