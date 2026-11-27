package io.captain.tools.ui.apps.details.info;

import android.content.Context;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.divider.MaterialDivider;

import java.util.Objects;

import io.captain.tools.R;
import io.captain.tools.util.UIUtils;

import static io.captain.tools.ui.apps.details.info.ListItem.LIST_ITEM_GROUP_BEGIN;
import static io.captain.tools.ui.apps.details.info.ListItem.LIST_ITEM_INLINE;
import static io.captain.tools.ui.apps.details.info.ListItem.LIST_ITEM_REGULAR;
import static io.captain.tools.ui.apps.details.info.ListItem.LIST_ITEM_REGULAR_ACTION;

class AppInfoRecyclerAdapter extends ListAdapter<ListItem, AppInfoRecyclerAdapter.ViewHolder> {
    private final Context mContext;
    private final float mCornerRadius;
    private final float mCornerRadiusInner;

    private static final DiffUtil.ItemCallback<ListItem> DIFF_CALLBACK = new DiffUtil.ItemCallback<ListItem>() {
        @Override
        public boolean areItemsTheSame(@NonNull ListItem oldItem, @NonNull ListItem newItem) {
            if (oldItem.type != newItem.type) return false;
            return Objects.equals(oldItem.getTitle(), newItem.getTitle());
        }
        @Override
        public boolean areContentsTheSame(@NonNull ListItem oldItem, @NonNull ListItem newItem) {
            if (!Objects.equals(oldItem.getSubtitle(), newItem.getSubtitle())) return false;
            if (oldItem.isSelectable() != newItem.isSelectable() || oldItem.isMonospace() != newItem.isMonospace()) return false;
            if (oldItem.type == ListItem.LIST_ITEM_REGULAR_ACTION) {
                if (oldItem.getActionIconRes() != newItem.getActionIconRes()) return false;
                if (!Objects.equals(oldItem.getActionContentDescription(), newItem.getActionContentDescription())) return false;
            }
            return true;
        }
    };

    AppInfoRecyclerAdapter(Context context) {
        super(DIFF_CALLBACK);
        mContext = context;
        mCornerRadius = mContext.getResources().getDimension(R.dimen.listItemCornerRadius);
        mCornerRadiusInner = mContext.getResources().getDimension(R.dimen.listItemCornerRadiusInner);
    }

    @Override
    public int getItemViewType(int position) { return getItem(position).type; }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        final View view;
        switch (viewType) {
            case LIST_ITEM_GROUP_BEGIN:
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.m3_preference_category, parent, false);
                break;
            case LIST_ITEM_REGULAR_ACTION: {
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.m3_preference, parent, false);
                View action = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_right_standalone_action, parent, false);
                LinearLayoutCompat layoutCompat = view.findViewById(android.R.id.widget_frame);
                layoutCompat.addView(action);
                break;
            }
            case LIST_ITEM_INLINE: {
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.m3_preference, parent, false);
                View action = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_right_summary, parent, false);
                LinearLayoutCompat layoutCompat = view.findViewById(android.R.id.widget_frame);
                layoutCompat.addView(action);
                break;
            }
            case LIST_ITEM_REGULAR:
            default:
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.m3_preference, parent, false);
                break;
        }
        return new ViewHolder(view, viewType);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ListItem listItem = getItem(position);
        holder.title.setText(listItem.getTitle());
        if (listItem.type == LIST_ITEM_GROUP_BEGIN) return;
        
        MaterialCardView cardView = (MaterialCardView) holder.itemView;
        boolean isFirst = isFirstInGroup(position);
        boolean isLast = isLastInGroup(position);

        if (isFirst && isLast) UIUtils.setCardRadius(cardView, mCornerRadius, mCornerRadius);
        else if (isFirst) UIUtils.setCardRadius(cardView, mCornerRadius, mCornerRadiusInner);
        else if (isLast) UIUtils.setCardRadius(cardView, mCornerRadiusInner, mCornerRadius);
        else UIUtils.setCardRadius(cardView, mCornerRadiusInner, mCornerRadiusInner);

        holder.subtitle.setText(listItem.getSubtitle());
        holder.subtitle.setTextIsSelectable(listItem.isSelectable());
        holder.subtitle.setTypeface(listItem.isMonospace() ? Typeface.MONOSPACE : Typeface.DEFAULT);
        
        if (listItem.type == LIST_ITEM_INLINE) return;
        if (listItem.type == LIST_ITEM_REGULAR_ACTION) {
            holder.actionDivider.setVisibility(listItem.getOnActionClickListener() != null ? View.VISIBLE : View.GONE);
            if (listItem.getActionIconRes() != 0) holder.actionIcon.setIconResource(listItem.getActionIconRes());
            if (listItem.getOnActionClickListener() != null) {
                holder.actionIcon.setVisibility(View.VISIBLE);
                holder.actionIcon.setOnClickListener(listItem.getOnActionClickListener());
            } else holder.actionIcon.setVisibility(View.GONE);
        }
    }

    private boolean isCategoryHeader(int position) { return getItem(position).type == LIST_ITEM_GROUP_BEGIN; }
    private boolean isFirstInGroup(int position) { return position == 0 || isCategoryHeader(position - 1); }
    private boolean isLastInGroup(int position) { return position == getCurrentList().size() - 1 || isCategoryHeader(position + 1); }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView title, subtitle;
        MaterialButton actionIcon;
        MaterialDivider actionDivider;
        public ViewHolder(@NonNull View itemView, int viewType) {
            super(itemView);
            View iconFrame = itemView.findViewById(R.id.icon_frame);
            if (iconFrame != null) iconFrame.setVisibility(View.GONE);
            switch (viewType) {
                case LIST_ITEM_GROUP_BEGIN:
                    title = itemView.findViewById(android.R.id.title);
                    break;
                case LIST_ITEM_REGULAR:
                case LIST_ITEM_REGULAR_ACTION:
                    title = itemView.findViewById(android.R.id.title);
                    subtitle = itemView.findViewById(android.R.id.summary);
                    actionDivider = itemView.findViewById(R.id.divider);
                    actionIcon = itemView.findViewById(android.R.id.button1);
                    break;
                case LIST_ITEM_INLINE:
                    title = itemView.findViewById(android.R.id.title);
                    subtitle = itemView.findViewById(android.R.id.text1);
                    break;
            }
        }
    }
}
