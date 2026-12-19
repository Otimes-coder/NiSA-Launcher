package io.github.ybshayu.ns.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

/**
 * 位图资源表：转向箭头与车道箭头。
 *
 * <p><b>转向箭头</b>：使用项目内置的 `hud_sou1..hud_sou28` 位图，
 * 按兼容协议中的 ICON 值一一对应（ICON K → hud_souK）。
 *
 * <p><b>车道箭头</b>：使用 `land_0..land_83`，与 `drive_way_lane_Back_icon` 一一对应。
 * 图标自带颜色在复杂壁纸上不易辨认，因此运行时按用途重着色；形状与抗锯齿保持不变。
 * 普通和推荐车道通过颜色区分，不再额外叠加 alpha。
 */
public final class IconAssets {

    private IconAssets() {
    }

    /* ---------- 转向箭头（高德 ICON → hud_souK，恒等映射） ---------- */

    private static final int[] HERO = new int[29];

    static {
        for (int i = 0; i < HERO.length; i++) HERO[i] = hudId(i == 0 ? 9 : i);
    }

    private static int hudId(int k) {
        try {
            return io.github.ybshayu.ns.R.drawable.class.getField("hud_sou" + k).getInt(null);
        } catch (Throwable t) {
            try {
                return io.github.ybshayu.ns.R.drawable.hud_sou9;
            } catch (Throwable t2) {
                return 0;
            }
        }
    }

    /** 高德 ICON → 转向箭头位图（越界回落直行）。 */
    public static int hero(int icon) {
        /* v1.9.15：实车日志证明 ICON=8 = 直行，而 hud_sou8 是掉头 → 用 hud_sou9。
         * 证据见 IconPaths.turnText 的同名注释。 */
        if (icon == 8) icon = 9;
        if (icon >= 1 && icon < HERO.length) return HERO[icon];
        return HERO[9];
    }

    /* ---------- 车道箭头（drive_way_lane_Back_icon → land_N，恒等） ---------- */

    private static final int[] LANE = new int[84];

    static {
        for (int i = 0; i < LANE.length; i++) LANE[i] = landId(i);
    }

    private static int landId(int i) {
        try {
            return io.github.ybshayu.ns.R.drawable.class.getField("land_" + i).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** backIcon 无效或资源缺失时返回 0，交给车道组件显示未知占位。 */
    public static int lane(int backIcon) {
        if (backIcon >= 0 && backIcon < LANE.length) return LANE[backIcon];
        return 0;
    }

    /* ---------- 环岛出口图标（v1.9.11） ----------
     * turnType 11/12 表示逆时针环岛，17/18 表示顺时针；
     * 出口号来自兼容协议中的 ROUNG_ABOUT_NUM。 */

    /**
     * 环岛出口图已改 RoundaboutPainter 绘制（三页同源）；
     * 本方法保留签名返回 0，调用方据此走绘制分支。
     */
    public static int roundabout(int turnType, int num) {
        return 0;
    }

    private static int id(String name) {
        try {
            return io.github.ybshayu.ns.R.drawable.class.getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }

    /* ---------- 推荐车道样式识别 ----------
     * 部分 land 图标用红色系表示推荐、深蓝灰表示普通。
     * 这里在**后台线程**扫一遍（每张 <1KB），扫完前一律返回 false（先按普通色渲染）。
     * 在主线程懒加载扫描会让车机卡 8~10 秒并触发看门狗，所以必须预热。 */

    private static boolean[] recStyle;
    private static volatile boolean recStyleReady;

    /** 启动时调一次（后台线程扫描，完成后回调主线程）。 */
    public static void warmUp(final Context c, final Runnable onDone) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                ensureClassified(app);
                if (onDone != null) new Handler(Looper.getMainLooper()).post(onDone);
            }
        }, "icons-warmup").start();
    }

    public static boolean isClassified() {
        return recStyleReady;
    }

    /** 这张图本身是否使用推荐红样式；扫描没完成前返回 false。 */
    public static boolean isRecommendedStyle(int backIcon) {
        if (!recStyleReady) return false;
        return backIcon >= 0 && backIcon < LANE.length && recStyle[backIcon];
    }

    private static synchronized void ensureClassified(Context c) {
        if (recStyleReady) return;
        boolean[] out = new boolean[LANE.length];
        for (int i = 0; i < LANE.length; i++) {
            try {
                Bitmap b = BitmapFactory.decodeResource(c.getResources(), LANE[i]);
                if (b != null) {
                    out[i] = redDominant(b);
                    b.recycle();
                }
            } catch (Throwable ignored) {
            }
        }
        recStyle = out;
        recStyleReady = true;
    }

    private static boolean redDominant(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int step = Math.max(1, Math.min(w, h) / 24);
        int red = 0, opaque = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int px = bmp.getPixel(x, y);
                if ((px >>> 24) < 128) continue;
                opaque++;
                int r = (px >> 16) & 0xFF, g = (px >> 8) & 0xFF, bl = px & 0xFF;
                if (r > 120 && r > g * 3 / 2 && r > bl * 3 / 2) red++;
            }
        }
        return opaque > 0 && red * 10 >= opaque * 4;
    }
}
