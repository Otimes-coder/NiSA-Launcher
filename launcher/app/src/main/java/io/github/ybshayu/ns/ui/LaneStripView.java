package io.github.ybshayu.ns.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import io.github.ybshayu.ns.data.DataHub;

public final class LaneStripView extends View {
    private static final int MAX_LANES = 8;
    private static final float ICON_RATIO = 44f / 58f;
    private final int[] icons = new int[MAX_LANES];
    private final boolean[] advised = new boolean[MAX_LANES];
    private final Drawable[] arrows = new Drawable[MAX_LANES];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private int laneCount;
    private int normalColor = Palette.TX;
    private int advisedColor = Palette.ACC;
    private int dividerColor = 0x2EFFFFFF;
    private float maxIconHeight = 56f;
    private float contentScale = 1f;
    private String recommendation = "";

    public LaneStripView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public int getLaneCount() { return laneCount; }

    public String getRecommendation() { return recommendation; }

    public void setColors(int normal, int recommended, int divider) {
        if (normalColor == normal && advisedColor == recommended && dividerColor == divider) return;
        normalColor = normal;
        advisedColor = recommended;
        dividerColor = divider;
        for (int index = 0; index < laneCount; index++) tint(index);
        invalidate();
    }

    public void setIconSize(float height, float scale) {
        if (height <= 0 || scale <= 0 || Float.isNaN(height) || Float.isNaN(scale)
                || Float.isInfinite(height) || Float.isInfinite(scale)) return;
        if (maxIconHeight == height && contentScale == scale) return;
        maxIconHeight = height;
        contentScale = scale;
        requestLayout();
        invalidate();
    }

    public void setLanes(DataHub.Lane[] lanes) {
        int nextCount = lanes == null ? 0 : Math.min(lanes.length, MAX_LANES);
        boolean countChanged = nextCount != laneCount;
        boolean changed = countChanged;
        for (int index = 0; index < nextCount; index++) {
            DataHub.Lane lane = lanes[index];
            int icon = lane == null ? -1 : lane.backIcon;
            boolean recommended = lane != null && lane.advised;
            boolean iconChanged = index >= laneCount || icons[index] != icon;
            if (iconChanged) {
                int resource = IconAssets.lane(icon);
                arrows[index] = resource == 0 ? null : getResources().getDrawable(resource).mutate();
                if (arrows[index] instanceof BitmapDrawable) {
                    ((BitmapDrawable) arrows[index]).setFilterBitmap(true);
                }
            }
            if (iconChanged || advised[index] != recommended) {
                icons[index] = icon;
                advised[index] = recommended;
                tint(index);
                changed = true;
            }
        }
        if (!changed) return;
        for (int index = nextCount; index < laneCount; index++) {
            arrows[index] = null;
            icons[index] = -1;
            advised[index] = false;
        }
        laneCount = nextCount;
        StringBuilder selected = new StringBuilder();
        StringBuilder description = new StringBuilder();
        for (int index = 0; index < laneCount; index++) {
            if (index > 0) description.append("；");
            description.append("第 ").append(index + 1).append(" 车道");
            if (arrows[index] == null) description.append("，方向待确认");
            if (advised[index]) {
                if (selected.length() > 0) selected.append("、");
                selected.append(index + 1);
                description.append("，推荐");
            }
        }
        recommendation = selected.length() == 0 ? "" : "请走第 " + selected + " 车道";
        setContentDescription(description.toString());
        if (countChanged) requestLayout();
        invalidate();
    }

    private void tint(int index) {
        if (arrows[index] != null) arrows[index].setColorFilter(
                advised[index] ? advisedColor : normalColor, PorterDuff.Mode.SRC_IN);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int desiredWidth = (int) Math.ceil(laneCount * (maxIconHeight * ICON_RATIO + 16f * contentScale))
                + getPaddingLeft() + getPaddingRight();
        int desiredHeight = (int) Math.ceil(maxIconHeight + 8f * contentScale)
                + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(Math.max(getSuggestedMinimumWidth(), desiredWidth), widthSpec),
                resolveSize(Math.max(getSuggestedMinimumHeight(), desiredHeight), heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float availableWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        float availableHeight = getHeight() - getPaddingTop() - getPaddingBottom();
        if (laneCount == 0 || availableWidth <= 0 || availableHeight <= 0) return;
        float cellWidth = Math.min(availableWidth / laneCount,
                maxIconHeight * ICON_RATIO + 16f * contentScale);
        float inset = Math.min(6f * contentScale, cellWidth * 0.18f);
        float markerHeight = Math.min(2.5f * contentScale, availableHeight * 0.08f);
        float markerGap = Math.min(4f * contentScale, availableHeight * 0.12f);
        float iconHeight = Math.min(maxIconHeight, Math.min(
                availableHeight - markerHeight - markerGap, (cellWidth - 2f * inset) / ICON_RATIO));
        if (iconHeight <= 0) return;
        float iconWidth = iconHeight * ICON_RATIO;
        float start = getPaddingLeft() + (availableWidth - cellWidth * laneCount) / 2f;
        float top = getPaddingTop() + (availableHeight - iconHeight - markerGap - markerHeight) / 2f;
        int checkpoint = canvas.save();
        canvas.clipRect(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom());
        for (int index = 0; index < laneCount; index++) {
            float center = start + cellWidth * (index + 0.5f);
            if (index > 0) {
                float dividerX = start + cellWidth * index;
                float dividerHeight = Math.min(24f * contentScale, iconHeight * 0.5f);
                float dividerTop = top + (iconHeight - dividerHeight) / 2f;
                paint.setColor(dividerColor);
                canvas.drawRect(dividerX - 0.5f * contentScale, dividerTop,
                        dividerX + 0.5f * contentScale, dividerTop + dividerHeight, paint);
            }
            if (arrows[index] == null) {
                float dashWidth = Math.min(14f * contentScale, iconWidth * 0.6f);
                float dashHeight = Math.min(2f * contentScale, iconHeight * 0.1f);
                paint.setColor(normalColor);
                bounds.set(center - dashWidth / 2f, top + (iconHeight - dashHeight) / 2f,
                        center + dashWidth / 2f, top + (iconHeight + dashHeight) / 2f);
                canvas.drawRoundRect(bounds, dashHeight / 2f, dashHeight / 2f, paint);
            } else {
                arrows[index].setBounds(Math.round(center - iconWidth / 2f), Math.round(top),
                        Math.round(center + iconWidth / 2f), Math.round(top + iconHeight));
                arrows[index].draw(canvas);
            }
            if (advised[index]) {
                float markerWidth = Math.min(16f * contentScale, cellWidth * 0.45f);
                float markerTop = top + iconHeight + markerGap;
                paint.setColor(advisedColor);
                bounds.set(center - markerWidth / 2f, markerTop,
                        center + markerWidth / 2f, markerTop + markerHeight);
                canvas.drawRoundRect(bounds, markerHeight / 2f, markerHeight / 2f, paint);
            }
        }
        canvas.restoreToCount(checkpoint);
    }
}
