package io.captain.tools.ui.dex.utils;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.NonNull;

public class ViewAnimationHelper {

    public static void slideOutLeft(final View view) {
        ObjectAnimator slideOut = ObjectAnimator.ofFloat(view, "translationX", 0, -view.getWidth());
        slideOut.setDuration(200);
        slideOut.setInterpolator(new AccelerateDecelerateInterpolator());

        slideOut.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                view.setVisibility(View.GONE);
            }
        });

        slideOut.start();
    }

    public static void slideInRight(final View view) {
        view.setVisibility(View.VISIBLE);
        view.setTranslationX(-view.getWidth());

        ObjectAnimator slideIn = ObjectAnimator.ofFloat(view, "translationX", -view.getWidth(), 0);
        slideIn.setDuration(200);
        slideIn.setInterpolator(new AccelerateDecelerateInterpolator());

        slideIn.start();
    }

    public static void slideOutRight(final View view) {
        ObjectAnimator slideOut = ObjectAnimator.ofFloat(view, "translationX", 0, view.getWidth());
        slideOut.setDuration(200);
        slideOut.setInterpolator(new AccelerateDecelerateInterpolator());

        slideOut.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                view.setVisibility(View.GONE);
            }
        });

        slideOut.start();
    }

    public static void slideInLeft(final View view) {
        view.setVisibility(View.VISIBLE);
        view.setTranslationX(view.getWidth());

        ObjectAnimator slideIn = ObjectAnimator.ofFloat(view, "translationX", view.getWidth(), 0);
        slideIn.setDuration(200);
        slideIn.setInterpolator(new AccelerateDecelerateInterpolator());

        slideIn.start();
    }
    
    public static void hideViewAndShowViewWithAnimation(final View viewToHide, final View viewToShow) {
		slideOutLeft(viewToHide);
		slideInRight(viewToShow);
	}
    
    public static void enableSwipeViewToggle(final View visibleView, final View hiddenView) {
        final boolean[] switched = {false};
        final int touchSlop = android.view.ViewConfiguration.get(visibleView.getContext()).getScaledTouchSlop();

        final GestureDetector gestureDetector = new GestureDetector(visibleView.getContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return false;
            }

            @Override
            public boolean onFling(MotionEvent e1, @NonNull MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                
                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();
                
                if (Math.abs(diffX) > Math.abs(diffY) * 2 && Math.abs(diffX) > touchSlop * 3 && Math.abs(velocityX) > 500) {
                    if (diffX > 0) { // Swipe Right
                        if (switched[0]) {
                            slideOutRight(visibleView);
                            slideInLeft(hiddenView);
                            switched[0] = false;
                            return true;
                        }
                    } else { // Swipe Left
                        if (!switched[0]) {
                            slideOutLeft(visibleView);
                            slideInRight(hiddenView);
                            switched[0] = true;
                            return true;
                        }
                    }
                }
                return false;
            }
        });

        visibleView.setOnTouchListener(new View.OnTouchListener() {
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                gestureDetector.onTouchEvent(event);
                return false;
            }
        });
    }
}
