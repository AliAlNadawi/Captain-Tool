package io.captain.tools.ui.dex;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

public class FastScrollerRecyclerView extends RecyclerView {

    private final float thumbWidth;
    private final int thumbColor;
    private final boolean isScrollerEnabled = true;
    private final Paint scrollerPaint;
    private final RectF thumbRect;
    private final float thumbHeight;
    private final Runnable hideScrollerRunnable = new Runnable() {
        @Override
        public void run() {
            invalidate();
        }
    };
    private boolean isDragging = false;
    private boolean isScrollerCurrentlyVisible = false;
    private long lastInteractionTime = 0L;
    private float touchOffset;
    private float dragRelativeY = -1.0f;
    private boolean isDefaultScrollBarEnabled = true;
    private boolean isTrackVisible = true;
    private ItemAnimator savedAnimator;

    public FastScrollerRecyclerView(@NonNull Context context) {
        this(context, null);
    }

    public FastScrollerRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public FastScrollerRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);

        this.thumbRect = new RectF();
        this.scrollerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        float density = context.getResources().getDisplayMetrics().density;
        this.thumbColor = 0xDD777777;
        this.thumbWidth = 4.5f * density;  // Sleeker width
        this.thumbHeight = 36.0f * density; // Compact height

        setWillNotDraw(false);

        addOnScrollListener(new OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (!isDragging) {
                    lastInteractionTime = SystemClock.uptimeMillis();
                    removeCallbacks(hideScrollerRunnable);
                    postDelayed(hideScrollerRunnable, 1500);
                    dragRelativeY = -1.0f;
                    invalidate();
                }
            }
        });
    }

    @Override
    public void setLayoutManager(@Nullable LayoutManager layout) {
        if (layout instanceof LinearLayoutManager) {
            ((LinearLayoutManager) layout).setSmoothScrollbarEnabled(false);
        }
        super.setLayoutManager(layout);
    }

    public void setTrackVisible(boolean visible) {
        this.isTrackVisible = visible;
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);

        if (!isScrollerEnabled || getAdapter() == null) return;

        int itemCount = getAdapter().getItemCount();
        int childCount = getChildCount();

        if (childCount <= 0 || itemCount <= childCount * 2) {
            if (!isDefaultScrollBarEnabled) {
                isDefaultScrollBarEnabled = true;
                setVerticalScrollBarEnabled(true);
            }
            isScrollerCurrentlyVisible = false;
            return;
        }

        int range = computeVerticalScrollRange();
        int extent = computeVerticalScrollExtent();
        int offset = computeVerticalScrollOffset();
        int scrollableRange = range - extent;

        if (scrollableRange <= 0) {
            isScrollerCurrentlyVisible = false;
            return;
        }

        float alphaMultiplier = 1.0f;
        float slideOffset = 0.0f;

        if (!isDragging) {
            long timeSinceInteraction = SystemClock.uptimeMillis() - lastInteractionTime;
            if (timeSinceInteraction >= 1500) {
                float fadeProgress = Math.min(1.0f, (timeSinceInteraction - 1500) / 300.0f);
                alphaMultiplier = 1.0f - fadeProgress;
                slideOffset = thumbWidth * fadeProgress;
            }
        }

        if (alphaMultiplier <= 0.0f) {
            isScrollerCurrentlyVisible = false;
            return;
        }

        isScrollerCurrentlyVisible = true;
        if (isDefaultScrollBarEnabled) {
            isDefaultScrollBarEnabled = false;
            setVerticalScrollBarEnabled(false);
        }

        int width = getWidth();
        int height = getHeight();
        int paddingTop = getPaddingTop();
        int paddingBottom = getPaddingBottom();
        float usableHeight = height - paddingTop - paddingBottom;

        if (usableHeight <= thumbHeight) return;

        float maxThumbTop = usableHeight - thumbHeight;

        canvas.save();
        canvas.translate(slideOffset, 0);

        if (isTrackVisible) {
            int trackColor = 0x11000000;
            int trackAlpha = (int) (Color.alpha(trackColor) * alphaMultiplier);
            scrollerPaint.setColor((trackAlpha << 24) | (trackColor & 0x00FFFFFF));
            float trackLeft = width - thumbWidth;
            canvas.drawRect(trackLeft, paddingTop, width, height - paddingBottom, scrollerPaint);
        }

        int activeColor = isDragging ? 0xFF1E88E5 : thumbColor;
        int thumbAlpha = (int) (Color.alpha(activeColor) * alphaMultiplier);
        scrollerPaint.setColor((thumbAlpha << 24) | (activeColor & 0x00FFFFFF));

        float thumbTop;
        if (isDragging || dragRelativeY >= 0.0f) {
            thumbTop = paddingTop + (dragRelativeY * maxThumbTop);
        } else {
            float ratio = (float) offset / scrollableRange;
            thumbTop = paddingTop + (ratio * maxThumbTop);
        }

        // Clamp thumbTop safely within usable padded bounds
        thumbTop = Math.max((float) paddingTop, Math.min(paddingTop + maxThumbTop, thumbTop));

        float thumbBottom = thumbTop + thumbHeight;
        float thumbLeft = width - thumbWidth;

        float density = getContext().getResources().getDisplayMetrics().density;
        float touchWidth = 36.0f * density;
        float touchPaddingVertical = 8.0f * density;

        thumbRect.set(width - touchWidth,
                thumbTop - touchPaddingVertical,
                width,
                thumbBottom + touchPaddingVertical);

        // Draw sleek rounded thumb
        canvas.drawRoundRect(thumbLeft, thumbTop, width, thumbBottom, thumbWidth / 2f, thumbWidth / 2f, scrollerPaint);

        canvas.restore();

        if (alphaMultiplier < 1.0f) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (isScrollerEnabled && isScrollerCurrentlyVisible && ev.getAction() == MotionEvent.ACTION_DOWN) {
            if (thumbRect.contains(ev.getX(), ev.getY())) {
                isDragging = true;
                
                stopScroll();
                savedAnimator = getItemAnimator();
                setItemAnimator(null);

                float density = getContext().getResources().getDisplayMetrics().density;
                float actualThumbTop = thumbRect.top + 8.0f * density;
                touchOffset = ev.getY() - actualThumbTop;
                
                removeCallbacks(hideScrollerRunnable);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (isDragging) {
            lastInteractionTime = SystemClock.uptimeMillis();
            switch (ev.getAction()) {
                case MotionEvent.ACTION_MOVE: {
                    int height = getHeight();
                    int paddingTop = getPaddingTop();
                    int paddingBottom = getPaddingBottom();
                    float usableHeight = height - paddingTop - paddingBottom;

                    if (usableHeight <= thumbHeight) return true;
                    
                    float maxThumbTop = usableHeight - thumbHeight;
                    float currentThumbTop = (ev.getY() - touchOffset) - paddingTop;
                    float rawRatio = Math.max(0.0f, Math.min(1.0f, currentThumbTop / maxThumbTop));

                    int range = computeVerticalScrollRange();
                    int extent = computeVerticalScrollExtent();
                    int currentOffset = computeVerticalScrollOffset();
                    int scrollableRange = range - extent;

                    if (scrollableRange > 0) {
                        int targetOffset = (int) (rawRatio * scrollableRange);
                        int deltaY = targetOffset - currentOffset;
                        if (deltaY != 0) {
                            scrollBy(0, deltaY);
                        }
                        int actualOffset = computeVerticalScrollOffset();
                        dragRelativeY = (float) actualOffset / scrollableRange;
                    } else if (getAdapter() != null) {
                        int itemCount = getAdapter().getItemCount();
                        int position = Math.max(0, Math.min(itemCount - 1, (int) ((itemCount - 1) * rawRatio)));
                        LayoutManager lm = getLayoutManager();
                        if (lm instanceof LinearLayoutManager) {
                            ((LinearLayoutManager) lm).scrollToPositionWithOffset(position, 0);
                        } else {
                            scrollToPosition(position);
                        }
                        dragRelativeY = rawRatio;
                    }
                    postInvalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    isDragging = false;
                    if (getItemAnimator() == null && savedAnimator != null) {
                        setItemAnimator(savedAnimator);
                    }
                    removeCallbacks(hideScrollerRunnable);
                    postDelayed(hideScrollerRunnable, 1500);
                    invalidate();
                    return true;
                }
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
