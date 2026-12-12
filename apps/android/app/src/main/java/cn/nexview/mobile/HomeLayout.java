package cn.nexview.mobile;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Reflows the existing panels, keeping text, focus and scroll state during window resizing. */
@android.annotation.SuppressLint("ViewConstructor")
final class HomeLayout extends ScrollView {
    final LinearLayout panels;
    private final MobileUi ui;
    private int panelHeight;

    HomeLayout(MobileUi ui){
        super(ui.context);this.ui=ui;
        setFillViewport(true);setClipChildren(false);setClipToPadding(false);
        panels=new LinearLayout(ui.context){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                // ScrollView offers unbounded height even with an explicit LayoutParams height.
                super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(panelHeight,MeasureSpec.EXACTLY));
            }
        };panels.setGravity(Gravity.TOP);
        panels.setPadding(ui.dp(20),ui.dp(24),ui.dp(20),ui.dp(12));
        panels.setClipChildren(false);panels.setClipToPadding(false);
        addView(panels,new LayoutParams(-1,-1));
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        panels.setOrientation(LinearLayout.VERTICAL);
        boolean wide = MeasureSpec.getSize(widthSpec) >= ui.dp(740);
        int margin = ui.dp(wide ? 48 : 18);
        panels.setPadding(margin,ui.dp(14),margin,ui.dp(6));
        int minimum = ui.dp(wide ? 440 : 510);
        if (panels.getChildCount() > 3 && panels.getChildAt(3).getVisibility() == VISIBLE) {
            minimum += ui.dp(240);
        }
        panelHeight = Math.max(minimum,MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec,heightSpec);
    }
}
