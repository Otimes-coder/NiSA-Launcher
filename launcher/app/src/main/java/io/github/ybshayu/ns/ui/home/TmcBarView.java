package io.github.ybshayu.ns.ui.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import io.github.ybshayu.ns.ui.Palette;

/**
 * 路况条（v1.7.4，对齐 参考桌面 的 TmcBarView）。
 *
 * <p>13011 TMC 各段按比例画成一条彩色带。**状态语义按高德自己的定义**：
 * <pre>
 *   status 0 = 未知 → 灰
 *          1 = 畅通 → 绿
 *          2 = 缓行 → 琥珀
 *          3 = 拥堵 → 红
 *          4 = 严重拥堵 → 深红 #8B1A1A
 * </pre>
 * 依据：高德车机版资源 array/trafficInfoAttr = ["未知状态","畅通","有缓行","有拥堵","严重拥堵"]
 * （5 项正好是 status 0..4）；参考桌面的六色表 0蓝/1绿/2黄/3橙/4玫红 也一致。
 * ⚠️ v1.7.3–v1.9.10 曾按参考桌面写成 1=缓行/2=拥堵，**整体错了一位**，v1.9.11 已纠正。
 *
 * <p>条子下方还有一行提示文字（参考桌面的 tmcTip）：`剩余距离 · 前方拥堵`。
 * 条子按路面来画：深色路基底 + 高德真实分段着色 + 左侧当前位置标记。
 * 没有分段数据时整条隐藏，不编造弯道或路口形状。
 */
public class TmcBarView extends android.view.View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private boolean visible;
    private int[] states = new int[0];
    private float[] ratios = new float[0];
    private String tip = "";

    public TmcBarView(Context c) {
        super(c);
    }

    /** ratios 会被归一化到和为 1；tip 为条子下方的说明（可空）。 */
    public void setSegments(int[] st, float[] ra, String tipText) {
        this.states = st == null ? new int[0] : st.clone();
        float[] in = ra == null ? new float[0] : ra.clone();
        float sum = 0f;
        for (float f : in) sum += Math.max(0.01f, f);
        this.ratios = new float[in.length];
        for (int i = 0; i < in.length; i++) this.ratios[i] = Math.max(0.01f, in[i]) / sum;
        this.tip = tipText == null ? "" : tipText;
        visible = this.states.length > 0;
        invalidate();
    }

    public void hide() {
        visible = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!visible) return;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        /* 路面：高度提到约 58%，先铺路基底，再按真实 TMC 分段上色。
         * 左侧小三角表示「当前位置」，因为 13011 给的是前方剩余路段，不是地图几何。 */
        float barH = Math.max(10f, h * 0.58f);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF1A222C);
        paint.setAlpha(230);
        r.set(0f, 0f, w, barH);
        canvas.drawRoundRect(r, barH / 2f, barH / 2f, paint);

        float x = 0f;
        int n = Math.min(states.length, ratios.length);
        for (int i = 0; i < n; i++) {
            float segW = w * ratios[i];
            paint.setColor(colorFor(states[i]));
            paint.setAlpha(235);
            float left = i == 0 ? 0f : x;
            float right = i == n - 1 ? w : x + segW - 1.5f;
            r.set(left, 1.5f, Math.max(left + 2f, right), barH - 1.5f);
            canvas.drawRoundRect(r, (barH - 3f) / 2f, (barH - 3f) / 2f, paint);
            x += segW;
        }
        paint.setAlpha(255);
        paint.setColor(0xFFF2F5F9);
        float cx = Math.max(7f, barH * 0.42f);
        float cy = barH / 2f;
        android.graphics.Path car = new android.graphics.Path();
        car.moveTo(cx - 4.5f, cy - 4.5f);
        car.lineTo(cx + 5.5f, cy);
        car.lineTo(cx - 4.5f, cy + 4.5f);
        car.close();
        canvas.drawPath(car, paint);

        // 参考桌面：条子下方一行提示（居中、贴底）
        if (tip.length() > 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(Math.max(11f, h * 0.44f));
            paint.setColor(Palette.TX);
            paint.setAlpha(180);
            canvas.drawText(tip, w / 2f, h * 0.96f, paint);
            paint.setAlpha(255);
        }
    }

    /** 高德语义：0未知 灰 / 1畅通 绿 / 2缓行 琥珀 / 3拥堵 红 / 4严重 深红。 */
    private static int colorFor(int state) {
        switch (state) {
            case 1: return Palette.GRN;
            case 2: return Palette.AMB;
            case 3: return Palette.RED;
            case 4: return 0xFF8B1A1A;
            default: return 0xFF9AA4B2;   // 未知/无数据
        }
    }
}
