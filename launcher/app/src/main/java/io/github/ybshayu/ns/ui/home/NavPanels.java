package io.github.ybshayu.ns.ui.home;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.ybshayu.ns.data.DataHub;
import io.github.ybshayu.ns.ui.IconPaths;
import io.github.ybshayu.ns.ui.Palette;
import io.github.ybshayu.ns.ui.Ui;

/**
 * 信息主页的天气 / 时钟与导航区共用左侧竖列。
 *
 * <p>v2.3.0 起导航区（红绿灯 / 大导航条 / 电子眼卡 / 车道卡）抽到 {@link NavZone}，
 * 卡片主页复用同一个类 —— 两页的导航区永远是同一份版式与同一套门控逻辑。
 * 天气跟随可见灯条、车道卡片排列，无导航内容时回到顶部栏下方。
 */
public class NavPanels extends FrameLayout {

    public interface Listener {
        void onOpenNav();
    }

    /* ---------- 界面基准坐标（1920×1080 空间）→ 本项目（×2/3） ---------- */
    private static final float S = 2f / 3f;
    private static final int TS_TIME = (int) (84 * S);             // 56
    private static final int TS_CLOCK_SUB = (int) (34 * S);        // 23

    private final TextView timeText, weekdayText, dateText;
    private final LinearLayout clockBox;
    private final LinearLayout weatherBox;
    private final io.github.ybshayu.ns.ui.IconView weatherIcon;
    private final TextView weatherTemp, weatherText, weatherWind;
    private int lastWeatherCode = -2;

    /** v2.3.0：导航区（与卡片主页共用同一个组件）。 */
    private final NavZone zone;

    public NavPanels(Context c) {
        super(c);

        /* ---- 导航区：整屏叠一层，坐标由 NavZone 按界面基准值摆放 ---- */
        zone = new NavZone(c);
        addView(zone, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        /* ---- 左上：大时钟（x40 y24 w250，时间 84 + 星期/日期 34）----
         * v2.1.0：这块在信息主页改成天气；天气不可用时回落到时间/日期。
         * 位置、宽度、字号全部沿用原来的时钟槽位。 */
        clockBox = Ui.col(c);
        timeText = Ui.shadowText(c, "--:--", TS_TIME, Palette.TX, true);
        timeText.setTypeface(timeText.getTypeface(), Typeface.BOLD);
        clockBox.addView(timeText);
        LinearLayout clockSub = Ui.row(c);
        clockSub.setGravity(Gravity.CENTER_VERTICAL);
        weekdayText = Ui.shadowText(c, "周一", TS_CLOCK_SUB, Palette.TX, false);
        clockSub.addView(weekdayText);
        dateText = Ui.shadowText(c, "1月1日", TS_CLOCK_SUB, Palette.TX, false);
        clockSub.addView(dateText, Ui.lpm(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0, (int) (18 * S), 0, 0, 0));
        clockBox.addView(clockSub, Ui.lpm(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0, (int) (8 * S), 0, 0, 0));

        /* ---- 同一槽位的天气块（与时钟同宽同位置）---- */
        weatherBox = Ui.row(c);
        weatherBox.setGravity(Gravity.CENTER_VERTICAL);
        weatherBox.setVisibility(GONE);
        LinearLayout weatherTop = Ui.row(c);
        weatherTop.setGravity(Gravity.CENTER_VERTICAL);
        weatherIcon = Ui.icon(c, IconPaths.SUN, 40, Palette.AMB);
        weatherTop.addView(weatherIcon, Ui.lp(40, 40));
        weatherTemp = Ui.text(c, "--°", 48, Palette.TX, false);
        weatherTop.addView(weatherTemp, Ui.lpm(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0, (int) (10 * S), 0, 0, 0));
        weatherBox.addView(weatherTop, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout weatherSub = Ui.col(c);
        weatherSub.setGravity(Gravity.END);
        weatherText = Ui.text(c, "", 18, Palette.TX, false);
        weatherText.setSingleLine(true);
        weatherText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        weatherSub.addView(weatherText, Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        weatherWind = Ui.text(c, "", 15, Palette.TX2, false);
        weatherWind.setSingleLine(true);
        weatherWind.setEllipsize(android.text.TextUtils.TruncateAt.END);
        weatherSub.addView(weatherWind, Ui.lpm(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0, 0));
        weatherBox.addView(weatherSub, Ui.lpm(128,
                LinearLayout.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0, 0));
        LinearLayout leftFooter = Ui.col(c);
        leftFooter.setGravity(Gravity.CENTER_VERTICAL);
        leftFooter.setMinimumHeight(84);
        leftFooter.setPadding(16, 12, 16, 12);
        leftFooter.setBackground(Ui.glass(15f, Palette.card(), Palette.CARD_BD));
        leftFooter.addView(clockBox, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        leftFooter.addView(weatherBox, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        zone.setLeftFooter(leftFooter);
    }

    public void setListener(final Listener l) {
        zone.setListener(new NavZone.Listener() {
            public void onOpenNav() {
                if (l != null) l.onOpenNav();
            }
        });
    }

    public void setClock(String time, String weekday, String date) {
        if (time != null && !time.equals(timeText.getText().toString())) timeText.setText(time);
        if (weekday != null && !weekday.equals(weekdayText.getText().toString()))
            weekdayText.setText(weekday);
        if (date != null && !date.equals(dateText.getText().toString())) dateText.setText(date);
    }

    /**
     * 信息页天气显示在灯条与车道下方的同宽卡片中。
     * 天气不可用时回落到时间/日期（和原来一样），不会留空。
     */
    public void setWeather(DataHub.Weather w) {
        boolean ok = w != null && w.usable();
        if (ok) {
            if (lastWeatherCode != w.code) {
                lastWeatherCode = w.code;
                weatherIcon.setPath(IconPaths.weather(w.code),
                        IconPaths.VB, IconPaths.VB, IconPaths.STROKE);
            }
            weatherIcon.setColor(Palette.AMB);
            Ui.setText(weatherTemp, w.temp + "°");
            Ui.setText(weatherText, w.text == null ? "" : w.text);
            StringBuilder wind = new StringBuilder();
            if (w.windDir != null && w.windDir.length() > 0) {
                wind.append(w.windDir);
                if (!w.windDir.endsWith("风")) wind.append("风");
            }
            if (w.windPower != null && w.windPower.length() > 0) {
                if (wind.length() > 0) wind.append(" ");
                wind.append(w.windPower).append("级");
            }
            Ui.setText(weatherWind, wind.toString());
        }
        weatherBox.setVisibility(ok ? VISIBLE : GONE);
        clockBox.setVisibility(ok ? GONE : VISIBLE);
    }

    /** v2.3.0：导航区整体委托给 {@link NavZone}。 */
    public void updateNav(DataHub hub) {
        zone.updateNav(hub);
    }

    /** v2.5.0：导航区大字跟随壁纸亮暗切深浅。 */
    public void setNavTextLight(boolean light) {
        zone.setTextLight(light);
    }

    /** v2.4.4：设置页「信息页显示导航信息」开关。 */
    public void setNavInfoEnabled(boolean on) {
        zone.setUserEnabled(on);
    }
}
