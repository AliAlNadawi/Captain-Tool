package io.captain.tools.ui.dex;

import android.animation.LayoutTransition;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.AdapterView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import io.github.rosemoe.sora.widget.component.EditorAutoCompletion;
import io.github.rosemoe.sora.widget.component.CompletionLayout;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

public class CustomCompletionLayout implements CompletionLayout {
	
	private ListView listView;
	private LinearLayout rootView;
	private EditorAutoCompletion editorAutoCompletion;
	
	private boolean enabledAnimation = false;
	
	@Override
	public void setEditorCompletion(@NonNull EditorAutoCompletion completion) {
		editorAutoCompletion = completion;
	}
	
	@Override
	public void setEnabledAnimation(boolean enabledAnimation) {
		this.enabledAnimation = enabledAnimation;
		
		if (enabledAnimation) {
			LayoutTransition transition = new LayoutTransition();
			transition.enableTransitionType(LayoutTransition.CHANGING);
			transition.enableTransitionType(LayoutTransition.APPEARING);
			transition.enableTransitionType(LayoutTransition.DISAPPEARING);
			transition.enableTransitionType(LayoutTransition.CHANGE_APPEARING);
			transition.enableTransitionType(LayoutTransition.CHANGE_DISAPPEARING);
			transition.addTransitionListener(new LayoutTransition.TransitionListener() {
				@Override
				public void startTransition(LayoutTransition transition, ViewGroup container, View view, int transitionType) {
				}
				
				@Override
				public void endTransition(LayoutTransition transition, ViewGroup container, View view, int transitionType) {
					if (view == listView) {
						view.requestLayout();
					}
				}
			});
			rootView.setLayoutTransition(transition);
			listView.setLayoutTransition(transition);
		} else {
			rootView.setLayoutTransition(null);
			listView.setLayoutTransition(null);
		}
	}
	
	@NonNull
	@Override
	public View inflate(@NonNull Context context) {
		LinearLayout rootLayout = new LinearLayout(context);
		rootView = rootLayout;
		listView = new ListView(context);
		
		rootLayout.setOrientation(LinearLayout.VERTICAL);
		setEnabledAnimation(false);
		
		rootLayout.addView(listView, new LinearLayout.LayoutParams(-1, -1));
		
		GradientDrawable gd = new GradientDrawable();
		gd.setCornerRadius(0);
		gd.setColor(Color.WHITE);
		rootLayout.setBackground(gd);
		
		setRootViewOutlineProvider(rootView);
		
		listView.setDividerHeight(2);
		
		listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			@Override
			public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
				try {
					editorAutoCompletion.select(position);
				} catch (Exception e) {
					e.printStackTrace(System.err);
					Toast.makeText(context, e.toString(), Toast.LENGTH_SHORT).show();
				}
			}
		});
		
		return rootLayout;
	}
	
	@Override
	public void onApplyColorScheme(@NonNull EditorColorScheme colorScheme) {
		GradientDrawable gd = new GradientDrawable();
		gd.setCornerRadius(0);
		gd.setStroke(1, colorScheme.getColor(EditorColorScheme.COMPLETION_WND_CORNER));
		gd.setColor(Color.WHITE);
		rootView.setBackground(gd);
		
		setRootViewOutlineProvider(rootView);
	}
	
	@Override
	public void setLoading(boolean state) {
	}
	
	@NonNull
	@Override
	public ListView getCompletionList() {
		return listView;
	}
	
	private void performScrollList(int offset) {
		ListView adpView = getCompletionList();        
		long down = SystemClock.uptimeMillis();
		
		MotionEvent ev = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 0, 0, 0);
		adpView.onTouchEvent(ev);
		ev.recycle();
		
		ev = MotionEvent.obtain(down, down, MotionEvent.ACTION_MOVE, 0, offset, 0);
		adpView.onTouchEvent(ev);
		ev.recycle();
		
		ev = MotionEvent.obtain(down, down, MotionEvent.ACTION_CANCEL, 0, offset, 0);
		adpView.onTouchEvent(ev);
		ev.recycle();
	}
	
	private void setRootViewOutlineProvider(View rootView) {
		rootView.setOutlineProvider(new ViewOutlineProvider() {
			@Override
			public void getOutline(View view, Outline outline) {
				outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 0);
			}
		});
		rootView.setClipToOutline(true);
	}
	
	@Override
	public void ensureListPositionVisible(int position, int increment) {
		listView.post(new Runnable() {
			@Override
			public void run() {
				while (listView.getFirstVisiblePosition() + 1 > position && listView.canScrollList(-1)) {
					performScrollList(increment / 2);
				}
				while (listView.getLastVisiblePosition() - 1 < position && listView.canScrollList(1)) {
					performScrollList(-increment / 2);
				}
			}
		});
	}
}
