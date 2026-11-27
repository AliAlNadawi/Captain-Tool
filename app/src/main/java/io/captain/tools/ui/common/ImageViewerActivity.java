package io.captain.tools.ui.common;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager2.widget.ViewPager2;

import android.content.Intent;
import android.transition.TransitionSet;
import android.transition.ChangeBounds;
import android.transition.ChangeImageTransform;
import android.transition.ChangeClipBounds;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.ui.adapter.ImagePagerAdapter;

/**
 * شاشة عرض الصور مع دعم التصفح (ViewPager2).
 * تدعم الـ Swipe والـ Zoom والحركة الانسيابية.
 */
public class ImageViewerActivity extends AppCompatActivity {

    private ViewPager2 viewPager;
    private List<String> imageList;
    private int startIndex;
    private boolean isTransitionStarted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 1. إعداد حركة الانتقال المشترك
        TransitionSet transitionSet = new TransitionSet();
        transitionSet.addTransition(new ChangeBounds());
        transitionSet.addTransition(new ChangeImageTransform());
        transitionSet.addTransition(new ChangeClipBounds());
        transitionSet.setDuration(250);
        transitionSet.setInterpolator(new DecelerateInterpolator());
        
        getWindow().setSharedElementEnterTransition(transitionSet);
        getWindow().setSharedElementReturnTransition(transitionSet);

        super.onCreate(savedInstanceState);
        
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        
        setContentView(R.layout.activity_image_viewer);

        viewPager = findViewById(R.id.viewPager);
        
        imageList = getIntent().getStringArrayListExtra("image_list");
        startIndex = getIntent().getIntExtra("start_index", 0);
        String transitionName = getIntent().getStringExtra("transition_name");

        if (imageList == null || imageList.isEmpty()) {
            finish();
            return;
        }

        supportPostponeEnterTransition();

        ImagePagerAdapter adapter = new ImagePagerAdapter(imageList, position -> {
            if (position == startIndex && !isTransitionStarted) {
                isTransitionStarted = true;
                supportStartPostponedEnterTransition();
                // إخفاء الأشرطة بعد السلاسة
                viewPager.postDelayed(() -> {
                    getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
                }, 300);
            }
            return null;
        });

        viewPager.setAdapter(adapter);
        viewPager.setCurrentItem(startIndex, false);

        // ضبط اسم الانتقال فقط للصفحة الأولى المختارة
        viewPager.setTransitionName(transitionName);

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // إذا تغيرت الصورة أثناء التصفح، نلغي الانتقال المشترك عند العودة
                if (viewPager.getCurrentItem() != startIndex) {
                    finish();
                } else {
                    supportFinishAfterTransition();
                }
            }
        });
    }
}
