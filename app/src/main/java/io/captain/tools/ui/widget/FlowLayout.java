package io.captain.tools.ui.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;

@SuppressWarnings("unused")
public class FlowLayout extends ViewGroup {
    private static final String TAG = FlowLayout.class.getSimpleName();

    public static final int SPACING_AUTO = -65536;
    public static final int SPACING_ALIGN = -65537;
    private static final int SPACING_UNDEFINED = -65538;
    private static final int UNSPECIFIED_GRAVITY = -1;
    private static final int ROW_VERTICAL_GRAVITY_AUTO = -65536;

    private boolean mSingleLine;
    private int mChildSpacing;
    private int mMinChildSpacing;
    private int mChildSpacingForLastRow;
    private float mRowSpacing;
    private float mAdjustedRowSpacing = 0;
    private int mMaxRows;
    private int mGravity;
    private int mRowVerticalGravity;
    private int mExactMeasuredHeight;

    private final List<Float> mHorizontalSpacingForRow = new ArrayList<>();
    private final List<Integer> mHeightForRow = new ArrayList<>();
    private final List<Integer> mWidthForRow = new ArrayList<>();
    private final List<Integer> mChildNumForRow = new ArrayList<>();

    public FlowLayout(Context context) { this(context, null); }
    public FlowLayout(Context context, AttributeSet attrs) { this(context, attrs, 0); }
    public FlowLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) { this(context, attrs, defStyleAttr, 0); }

    public FlowLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        TypedArray array = context.getTheme().obtainStyledAttributes(attrs, R.styleable.FlowLayout, 0, 0);
        try {
            mSingleLine = array.getBoolean(R.styleable.FlowLayout_singleLine, false);
            mChildSpacing = getDimensionOrInt(array, R.styleable.FlowLayout_childSpacing, 0);
            mMinChildSpacing = getDimensionOrInt(array, R.styleable.FlowLayout_minChildSpacing, 0);
            mChildSpacingForLastRow = getDimensionOrInt(array, R.styleable.FlowLayout_childSpacingForLastRow, SPACING_UNDEFINED);
            mRowSpacing = getDimensionOrInt(array, R.styleable.FlowLayout_rowSpacing, 0);
            mMaxRows = array.getInt(R.styleable.FlowLayout_maxRows, Integer.MAX_VALUE);
            mGravity = array.getInt(R.styleable.FlowLayout_android_gravity, UNSPECIFIED_GRAVITY);
            mRowVerticalGravity = array.getInt(R.styleable.FlowLayout_rowVerticalGravity, ROW_VERTICAL_GRAVITY_AUTO);
        } finally {
            array.recycle();
        }
    }

    private int getDimensionOrInt(@NonNull TypedArray a, int index, int defValue) {
        TypedValue tv = new TypedValue();
        a.getValue(index, tv);
        if (tv.type == TypedValue.TYPE_DIMENSION) return a.getDimensionPixelSize(index, defValue);
        else return a.getInt(index, defValue);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        final int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        final int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        final int heightMode = MeasureSpec.getMode(heightMeasureSpec);

        mHorizontalSpacingForRow.clear();
        mHeightForRow.clear();
        mWidthForRow.clear();
        mChildNumForRow.clear();

        int measuredHeight = 0;
        int measuredWidth = 0;
        int childCount = getChildCount();
        int rowWidth = 0;
        int maxChildHeightInRow = 0;
        int childNumInRow = 0;
        final int rowSize = widthSize - getPaddingLeft() - getPaddingRight();
        int rowTotalChildWidth = 0;
        final boolean allowFlow = widthMode != MeasureSpec.UNSPECIFIED && !mSingleLine;
        final int childSpacing = mChildSpacing == SPACING_AUTO && widthMode == MeasureSpec.UNSPECIFIED ? 0 : mChildSpacing;
        final float tmpSpacing = childSpacing == SPACING_AUTO ? mMinChildSpacing : childSpacing;

        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;

            LayoutParams childParams = child.getLayoutParams();
            int horizontalMargin = 0;
            int verticalMargin = 0;
            if (childParams instanceof MarginLayoutParams) {
                measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, measuredHeight);
                MarginLayoutParams marginParams = (MarginLayoutParams) childParams;
                horizontalMargin = marginParams.leftMargin + marginParams.rightMargin;
                verticalMargin = marginParams.topMargin + marginParams.bottomMargin;
            } else {
                measureChild(child, widthMeasureSpec, heightMeasureSpec);
            }

            int childWidth = child.getMeasuredWidth() + horizontalMargin;
            int childHeight = child.getMeasuredHeight() + verticalMargin;
            if (allowFlow && rowWidth + childWidth > rowSize) {
                mHorizontalSpacingForRow.add(getSpacingForRow(childSpacing, rowSize, rowTotalChildWidth, childNumInRow));
                mChildNumForRow.add(childNumInRow);
                mHeightForRow.add(maxChildHeightInRow);
                mWidthForRow.add(rowWidth - (int) tmpSpacing);
                if (mHorizontalSpacingForRow.size() <= mMaxRows) measuredHeight += maxChildHeightInRow;
                measuredWidth = Math.max(measuredWidth, rowWidth);
                childNumInRow = 1;
                rowWidth = childWidth + (int) tmpSpacing;
                rowTotalChildWidth = childWidth;
                maxChildHeightInRow = childHeight;
            } else {
                childNumInRow++;
                rowWidth += childWidth + (int) tmpSpacing;
                rowTotalChildWidth += childWidth;
                maxChildHeightInRow = Math.max(maxChildHeightInRow, childHeight);
            }
        }

        if (mChildSpacingForLastRow == SPACING_ALIGN) {
            if (mHorizontalSpacingForRow.size() >= 1) mHorizontalSpacingForRow.add(mHorizontalSpacingForRow.get(mHorizontalSpacingForRow.size() - 1));
            else mHorizontalSpacingForRow.add(getSpacingForRow(childSpacing, rowSize, rowTotalChildWidth, childNumInRow));
        } else if (mChildSpacingForLastRow != SPACING_UNDEFINED) {
            mHorizontalSpacingForRow.add(getSpacingForRow(mChildSpacingForLastRow, rowSize, rowTotalChildWidth, childNumInRow));
        } else {
            mHorizontalSpacingForRow.add(getSpacingForRow(childSpacing, rowSize, rowTotalChildWidth, childNumInRow));
        }

        mChildNumForRow.add(childNumInRow);
        mHeightForRow.add(maxChildHeightInRow);
        mWidthForRow.add(rowWidth - (int) tmpSpacing);
        if (mHorizontalSpacingForRow.size() <= mMaxRows) measuredHeight += maxChildHeightInRow;
        measuredWidth = Math.max(measuredWidth, rowWidth);

        if (childSpacing == SPACING_AUTO) measuredWidth = widthSize;
        else if (widthMode == MeasureSpec.UNSPECIFIED) measuredWidth = measuredWidth + getPaddingLeft() + getPaddingRight();
        else measuredWidth = Math.min(measuredWidth + getPaddingLeft() + getPaddingRight(), widthSize);

        measuredHeight += getPaddingTop() + getPaddingBottom();
        int rowNum = Math.min(mHorizontalSpacingForRow.size(), mMaxRows);
        float rowSpacing = mRowSpacing == SPACING_AUTO && heightMode == MeasureSpec.UNSPECIFIED ? 0 : mRowSpacing;
        if (rowSpacing == SPACING_AUTO) {
            if (rowNum > 1) mAdjustedRowSpacing = (heightSize - measuredHeight) / (rowNum - 1f);
            else mAdjustedRowSpacing = 0;
            measuredHeight = heightSize;
        } else {
            mAdjustedRowSpacing = rowSpacing;
            if (rowNum > 1) {
                measuredHeight = heightMode == MeasureSpec.UNSPECIFIED ? ((int) (measuredHeight + mAdjustedRowSpacing * (rowNum - 1)))
                        : (Math.min((int) (measuredHeight + mAdjustedRowSpacing * (rowNum - 1)), heightSize));
            }
        }

        mExactMeasuredHeight = measuredHeight;
        measuredWidth = widthMode == MeasureSpec.EXACTLY ? widthSize : measuredWidth;
        measuredHeight = heightMode == MeasureSpec.EXACTLY ? heightSize : measuredHeight;
        setMeasuredDimension(measuredWidth, measuredHeight);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int paddingStart = getPaddingStart();
        final int paddingTop = getPaddingTop();
        final int paddingBottom = getPaddingBottom();
        final boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int x;
        int y = paddingTop;

        final int verticalGravity = mGravity & Gravity.VERTICAL_GRAVITY_MASK;
        final int horizontalGravity = mGravity & Gravity.HORIZONTAL_GRAVITY_MASK;

        switch (verticalGravity) {
            case Gravity.CENTER_VERTICAL: y += (b - t - paddingTop - paddingBottom - mExactMeasuredHeight) / 2; break;
            case Gravity.BOTTOM: y += b - t - paddingTop - paddingBottom - mExactMeasuredHeight; break;
        }

        final int horizontalPadding = paddingStart + getPaddingEnd();
        final int layoutWidth = r - l;
        int verticalRowGravity = mRowVerticalGravity & Gravity.VERTICAL_GRAVITY_MASK;
        int childIdx = 0;

        for (int row = 0; row < Math.min(mChildNumForRow.size(), mMaxRows); row++) {
            int childNum = mChildNumForRow.get(row);
            int rowHeight = mHeightForRow.get(row);
            float spacing = mHorizontalSpacingForRow.get(row);
            x = paddingStart + getHorizontalGravityOffsetForRow(horizontalGravity, layoutWidth, horizontalPadding, row);
            if (isRtl) x = layoutWidth - x;
            for (int i = 0; i < childNum && childIdx < getChildCount(); ) {
                View child = getChildAt(childIdx++);
                if (child.getVisibility() == GONE) continue;
                else i++;

                LayoutParams childParams = child.getLayoutParams();
                int marginStart = 0, marginTop = 0, marginBottom = 0, marginEnd = 0;
                if (childParams instanceof MarginLayoutParams) {
                    MarginLayoutParams marginParams = (MarginLayoutParams) childParams;
                    marginStart = marginParams.getMarginStart();
                    marginEnd = marginParams.getMarginEnd();
                    marginTop = marginParams.topMargin;
                    marginBottom = marginParams.bottomMargin;
                }

                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();
                int tt = y + marginTop;
                if (verticalRowGravity == Gravity.BOTTOM) tt = y + rowHeight - marginBottom - childHeight;
                else if (verticalRowGravity == Gravity.CENTER_VERTICAL) tt = y + marginTop + (rowHeight - marginTop - marginBottom - childHeight) / 2;
                
                if (isRtl) child.layout(x - marginStart - childWidth, tt, x - marginStart, tt + childHeight);
                else child.layout(x + marginStart, tt, x + marginStart + childWidth, tt + childHeight);
                
                int consumedWidth = childWidth + (int) spacing + marginStart + marginEnd;
                x = x + (isRtl ? -consumedWidth : consumedWidth);
            }
            y += rowHeight + (int) mAdjustedRowSpacing;
        }
    }

    private int getHorizontalGravityOffsetForRow(int horizontalGravity, int parentLayoutWidth, int horizontalPadding, int row) {
        if (mChildSpacing == SPACING_AUTO || row >= mWidthForRow.size() || row >= mChildNumForRow.size() || mChildNumForRow.get(row) <= 0) return 0;
        switch (horizontalGravity) {
            case Gravity.CENTER_HORIZONTAL: return (parentLayoutWidth - horizontalPadding - mWidthForRow.get(row)) / 2;
            case Gravity.END: return parentLayoutWidth - horizontalPadding - mWidthForRow.get(row);
            default: return 0;
        }
    }

    @Override protected LayoutParams generateLayoutParams(LayoutParams p) { return new MarginLayoutParams(p); }
    @Override public LayoutParams generateLayoutParams(AttributeSet attrs) { return new MarginLayoutParams(getContext(), attrs); }

    private float getSpacingForRow(int spacingAttribute, int rowSize, int usedSize, int childNum) {
        if (spacingAttribute == SPACING_AUTO) return childNum > 1 ? (rowSize - usedSize) / (childNum - 1f) : 0;
        return spacingAttribute;
    }
}
