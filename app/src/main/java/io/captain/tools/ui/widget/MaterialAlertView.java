package io.captain.tools.ui.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.method.LinkMovementMethod;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.widget.TextViewCompat;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputLayout;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import io.captain.tools.R;

public class MaterialAlertView extends TextInputLayout {
    @IntDef({ALERT_TYPE_INFO, ALERT_TYPE_WARN, ALERT_TYPE_CUSTOM})
    @Retention(RetentionPolicy.SOURCE)
    public @interface AlertType {}

    public static final int ALERT_TYPE_CUSTOM = -1;
    public static final int ALERT_TYPE_INFO = 0;
    public static final int ALERT_TYPE_WARN = 1;

    private final TextInputTextView mTextInputTextView;
    @AlertType private int mAlertType;

    public MaterialAlertView(@NonNull Context context) { this(context, null); }
    public MaterialAlertView(@NonNull Context context, @Nullable AttributeSet attrs) { this(context, attrs, 0); }
    public MaterialAlertView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mTextInputTextView = new TextInputTextView(getContext());
        mTextInputTextView.setMovementMethod(LinkMovementMethod.getInstance());
        addView(mTextInputTextView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mAlertType = ALERT_TYPE_INFO;
        applyAlertType();
    }

    public void setAlertType(@AlertType int alertType) { mAlertType = alertType; applyAlertType(); }
    public void setText(CharSequence text) { mTextInputTextView.setText(text); }
    public void setText(@StringRes int resid) { mTextInputTextView.setText(resid); }
    public void show() { setVisibility(View.VISIBLE); }
    public void hide() { setVisibility(View.GONE); }

    private void applyAlertType() {
        switch (mAlertType) {
            case ALERT_TYPE_INFO:
                setStartIconDrawable(R.drawable.ic_info);
                int infoFore = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimaryContainer);
                int infoBack = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer);
                setBoxBackgroundColor(infoBack);
                setStartIconTintList(ColorStateList.valueOf(infoFore));
                mTextInputTextView.setTextColor(infoFore);
                break;
            case ALERT_TYPE_WARN:
                setStartIconDrawable(R.drawable.ic_info); // Use info for now
                int warnFore = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnErrorContainer);
                int warnBack = MaterialColors.getColor(this, com.google.android.material.R.attr.colorErrorContainer);
                setBoxBackgroundColor(warnBack);
                setStartIconTintList(ColorStateList.valueOf(warnFore));
                mTextInputTextView.setTextColor(warnFore);
                break;
        }
    }
}
