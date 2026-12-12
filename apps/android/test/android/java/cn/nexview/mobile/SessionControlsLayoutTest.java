package cn.nexview.mobile;

import android.text.TextUtils;
import android.view.View;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SessionControlsLayoutTest {
    @Test public void menusReserveSpaceAndNeverCoverDesktopOrigin() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = instrumentation.getTargetContext();
            var ui = new MobileUi(context);
            var video = new RemoteVideoView(context, null);
            var preferences = context.getSharedPreferences("session_controls_layout_test", 0);
            var controls = new SessionControls(context, ui, video, preferences, new NoActions());
            for (int[] size : new int[][]{{800, 1280}, {1280, 800}}) {
                layout(controls, ui.dp(size[0]), ui.dp(size[1]));
                assertTrue(topIn(controls, video) >= ui.dp(52));

                // The capsule and expanded bar share an anchor independent of the IME.
                View menuTrigger = describedView(controls, L10n.tr("菜单"));
                assertTrue(topIn(controls, menuTrigger) < controls.getHeight() / 2);

                assertTrue(menuTrigger.performClick());
                layout(controls, ui.dp(size[0]), ui.dp(size[1]));
                assertTrue(topIn(controls, video) >= ui.dp(52));

                // Open side "操控" switch panel
                View controlsTab = describedView(controls, L10n.tr("操控"));
                assertTrue(topIn(controls, controlsTab) < controls.getHeight() / 2);
                assertTrue(leftIn(controls, describedView(controls, L10n.tr("断开"))) < leftIn(controls, controlsTab));
                assertTrue(controlsTab.performClick());
                video.remoteInputStarted.run();
                layout(controls, ui.dp(size[0]), ui.dp(size[1]));
                assertTrue(topIn(controls, video) >= ui.dp(52));

                View virtualMouseRow = describedView(controls, L10n.tr("虚拟鼠标"));
                assertTrue(leftIn(controls, virtualMouseRow) >= leftIn(controls, video) + video.getWidth());
                assertTrue(topIn(controls, virtualMouseRow) >= topIn(controls, controlsTab) + controlsTab.getHeight());

                int toolbarTop = topIn(controls, controlsTab);
                controls.keyboardInsets(ui.dp(240), true, 0);
                layout(controls, ui.dp(size[0]), ui.dp(size[1]));
                assertEquals(toolbarTop, topIn(controls, controlsTab));
                controls.keyboardInsets(0, false, 0);

                // Open side "工具" panel
                View toolsTab = describedView(controls, L10n.tr("工具"));
                assertTrue(toolsTab.performClick());
                layout(controls, ui.dp(size[0]), ui.dp(size[1]));
                View sendFile = describedView(controls, L10n.tr("发送文件"));
                assertTrue(leftIn(controls, sendFile) >= leftIn(controls, video) + video.getWidth());

                // Back closes submenu first, then collapses primary bar
                assertTrue(controls.closeTools());
                assertTrue(controls.closeTools());
                assertFalse(controls.closeTools());
            }
        });
    }

    private static View describedView(View root, String text) {
        var views = new ArrayList<View>();
        root.findViewsWithText(views, text, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return views.stream().filter(view -> view.isClickable() && visibleIn(root, view) &&
            TextUtils.equals(text, view.getContentDescription())).findFirst().orElseThrow();
    }

    private static boolean visibleIn(View root, View child) {
        while (child != root) {
            if (child.getVisibility() != View.VISIBLE) return false;
            child = (View) child.getParent();
        }
        return true;
    }

    private static int topIn(View root, View child) {
        int top = 0;
        while (child != root) {
            top += child.getTop();
            child = (View) child.getParent();
        }
        return top;
    }

    private static int leftIn(View root, View child) {
        int left = 0;
        while (child != root) {
            left += child.getLeft();
            child = (View) child.getParent();
        }
        return left;
    }

    private static void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static final class NoActions implements SessionControls.Actions {
        public void disconnect() {}
        public void display() {}
        public void clipboard() {}
        public void key(int code) {}
        public void chord(int code, int[] modifiers) {}
        public void shortcut(int code) {}
        public void text(String value) {}
        public void mute() {}
        public void mouse() {}
        public void videoSettings(int field, int value) {}
        public void sendFile() {}
        public void saveFile() {}
        public void secureAttention() {}
    }
}
