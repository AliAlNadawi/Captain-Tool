package io.captain.tools.ui.apps.details.info;

import android.view.View;
import androidx.annotation.DrawableRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import io.captain.tools.R;

public class ListItem {
    @IntDef(value = { LIST_ITEM_GROUP_BEGIN, LIST_ITEM_REGULAR, LIST_ITEM_REGULAR_ACTION, LIST_ITEM_INLINE })
    public @interface ListItemType {}

    public static final int LIST_ITEM_GROUP_BEGIN = 0;
    public static final int LIST_ITEM_REGULAR = 1;
    public static final int LIST_ITEM_REGULAR_ACTION = 2;
    public static final int LIST_ITEM_INLINE = 3;

    @ListItemType public final int type;
    @Nullable private CharSequence mTitle;
    @Nullable private CharSequence mSubtitle;
    @DrawableRes private int mActionIconRes;
    @StringRes private int mActionContentDescriptionRes;
    @Nullable private CharSequence mActionContentDescription;
    @Nullable private View.OnClickListener mOnActionClickListener;
    private boolean mIsSelectable;
    private boolean mIsMonospace;

    public static ListItem newGroupStart(@Nullable CharSequence header) {
        ListItem item = new ListItem(LIST_ITEM_GROUP_BEGIN);
        item.mTitle = header;
        return item;
    }
    public static ListItem newInlineItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem item = new ListItem(LIST_ITEM_INLINE);
        item.mTitle = title;
        item.mSubtitle = subtitle;
        return item;
    }
    public static ListItem newRegularItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem item = new ListItem(LIST_ITEM_REGULAR);
        item.mTitle = title;
        item.mSubtitle = subtitle;
        return item;
    }
    public static ListItem newSelectableRegularItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem item = new ListItem(LIST_ITEM_REGULAR);
        item.mIsSelectable = true;
        item.mTitle = title;
        item.mSubtitle = subtitle;
        return item;
    }
    public static ListItem newSelectableRegularItem(@Nullable CharSequence title, @Nullable CharSequence subtitle, @Nullable View.OnClickListener listener) {
        ListItem item = new ListItem(LIST_ITEM_REGULAR_ACTION);
        item.mIsSelectable = true;
        item.mTitle = title;
        item.mSubtitle = subtitle;
        item.mActionIconRes = R.drawable.ic_open_link;
        item.mOnActionClickListener = listener;
        return item;
    }

    public ListItem(int listType) { this.type = listType; }
    @Nullable public CharSequence getTitle() { return mTitle; }
    public void setTitle(@Nullable CharSequence title) { this.mTitle = title; }
    @Nullable public CharSequence getSubtitle() { return mSubtitle; }
    public void setSubtitle(@Nullable CharSequence subtitle) { this.mSubtitle = subtitle; }
    @DrawableRes public int getActionIconRes() { return mActionIconRes; }
    public void setActionIcon(@DrawableRes int actionIcon) { this.mActionIconRes = actionIcon; }
    @Nullable public View.OnClickListener getOnActionClickListener() { return mOnActionClickListener; }
    public void setOnActionClickListener(@Nullable View.OnClickListener listener) { this.mOnActionClickListener = listener; }
    @StringRes public int getActionContentDescriptionRes() { return mActionContentDescriptionRes; }
    @Nullable public CharSequence getActionContentDescription() { return mActionContentDescription; }
    public void setActionContentDescription(@StringRes int res) { this.mActionContentDescriptionRes = res; }
    public void setActionContentDescription(@Nullable CharSequence desc) { this.mActionContentDescription = desc; }
    public boolean isMonospace() { return mIsMonospace; }
    public void setMonospace(boolean monospace) { mIsMonospace = monospace; }
    public boolean isSelectable() { return mIsSelectable; }
    public void setSelectable(boolean selectable) { mIsSelectable = selectable; }
}
