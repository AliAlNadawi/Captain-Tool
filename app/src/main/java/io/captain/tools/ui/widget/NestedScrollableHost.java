package io.captain.tools.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StyleRes;
import androidx.viewpager2.widget.ViewPager2;

public class NestedScrollableHost extends FrameLayout {
    private int mTouchSlop = 0;
    private float mInitialX = 0f;
    private float mInitialY = 0f;

    public NestedScrollableHost(@NonNull Context context) { super(context); init(context); }
    public NestedScrollableHost(@NonNull Context context, @Nullable AttributeSet attrs) { super(context, attrs); init(context); }
    public NestedScrollableHost(@NonNull Context context, @Nullable AttributeSet attrs, @AttrRes int defStyleAttr) { super(context, attrs, defStyleAttr); init(context); }
    public NestedScrollableHost(@NonNull Context context, @Nullable AttributeSet attrs, @AttrRes int defStyleAttr, @StyleRes int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(context); }

    private void init(Context context) { mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop(); }

    @Nullable
    public ViewPager2 getParentViewPager() {
        View v = (View) getParent();
        while (v != null && !(v instanceof ViewPager2)) v = (View) v.getParent();
        return (ViewPager2) v;
    }

    @Nullable private View getChild() { return getChildCount() > 0 ? getChildAt(0) : null; }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { handleInterceptTouchEvent(e); return super.onInterceptTouchEvent(e); }

    private boolean canChildScroll(int orientation, float delta) {
        int direction = (int) -Math.signum(delta);
        View child = getChild();
        if (child == null) return false;
        if (orientation == 0) return child.canScrollHorizontally(direction);
        else if (orientation == 1) return child.canScrollVertically(direction);
        else throw new IllegalArgumentException();
    }

    private void handleInterceptTouchEvent(MotionEvent e) {
        ViewPager2 parentViewPager = getParentViewPager();
        if (parentViewPager == null) return;
        int orientation = parentViewPager.getOrientation();
        if (!canChildScroll(orientation, -1f) && !canChildScroll(orientation, 1f)) return;

        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            mInitialX = e.getX(); mInitialY = e.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
            float dx = e.getX() - mInitialX, dy = e.getY() - mInitialY;
            boolean isVpHorizontal = orientation == ViewPager2.ORIENTATION_HORIZONTAL;
            float scaledDx = Math.abs(dx) * (isVpHorizontal ? 0.5f : 1f), scaledDy = Math.abs(dy) * (isVpHorizontal ? 1f : 0.5f);
            if (scaledDx > mTouchSlop || scaledDy > mTouchSlop) {
                if (isVpHorizontal == (scaledDy > scaledDx)) getParent().requestDisallowInterceptTouchEvent(false);
                else {
                    if (canChildScroll(orientation, isVpHorizontal ? dx : dy)) getParent().requestDisallowInterceptTouchEvent(true);
                    else getParent().requestDisallowInterceptTouchEvent(false);
                }
            }
        }
    }
}
