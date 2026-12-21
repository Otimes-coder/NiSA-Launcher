package io.github.ybshayu.ns.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import io.github.ybshayu.ns.data.DataHub;
import io.github.ybshayu.ns.data.TrafficSignal;
import io.github.ybshayu.ns.recv.ANaviReceiver;
import io.github.ybshayu.ns.ui.Ui;

public final class TrafficReplay {
    public interface Listener {
        void onRefresh();
        void onHomePage(int page);
    }

    private static final String PACKAGE = "io.github.ybshayu.ns.trafficpreview";
    private static final String[] SCENES = {
            "日志样本：左转引导 / 红灯38秒",
            "日志样本：右转引导 / 绿灯16秒",
            "日志样本：绿灯41→36→31秒",
            "协议模拟：直行 / 红灯 / 推荐车道",
            "协议模拟：左转 / 红灯 / 推荐车道",
            "协议模拟：右转 / 绿灯 / 推荐车道",
            "协议模拟：有车道、无红绿灯",
            "协议模拟：有红绿灯、无车道",
            "协议模拟：两者缺失 / 天气上移",
            "协议模拟：有车道、无推荐标记",
            "协议模拟：超过100秒的红灯",
            "协议模拟：灯态断流 / 10秒后隐藏",
            "协议模拟：巡航 / 无目的地",
            "条件布局：三方向 / 本次左转",
            "条件布局：三方向 / 本次直行",
            "条件布局：三方向 / 本次右转",
            "条件布局：右转灯缺失 / 不错标其他灯",
            "条件布局：只剩直行灯 / 居中放大",
            "条件布局：仅灯色 / 未提供秒数",
            "条件布局：左转灯缺失 / 两灯等宽"
    };
    private static final String[] SHORT_NAMES = {
            "日志红灯", "日志绿灯", "绿灯连续样本",
            "直行", "左转", "右转", "无灯", "无车道", "天气上移",
            "无推荐", "长红灯", "灯态断流", "巡航",
            "三灯·左转", "三灯·直行", "三灯·右转",
            "缺右转灯", "仅直行灯", "仅灯色", "缺左转灯"
    };

    private static TrafficReplay active;
    private final Activity activity;
    private final DataHub hub;
    private final Listener listener;
    private final SharedPreferences preferences;
    private final ANaviReceiver receiver;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView chip;
    private AlertDialog dialog;
    private boolean running, resumed, automatic, isolated;
    private int scene;
    private long startedAt;
    private int lastSecond = -1;
    private TrafficSignal[] snapshot;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!running || !resumed) return;
            int second = (int) ((SystemClock.elapsedRealtime() - startedAt) / 1000);
            if (automatic && second >= (scene == 11 ? 24 : 20)) {
                select((scene + 1) % SCENES.length);
                return;
            }
            if (second != lastSecond) {
                apply(second);
                lastSecond = second;
                listener.onRefresh();
            }
            handler.postDelayed(this, 250);
        }
    };

    public static boolean available(Context context) {
        return PACKAGE.equals(context.getPackageName());
    }

    public static TrafficSignal[] signalSnapshot(DataHub hub) {
        TrafficReplay replay = active;
        return replay != null && replay.hub == hub && replay.running
                ? replay.snapshot : null;
    }

    public TrafficReplay(Activity activity, DataHub hub, FrameLayout stage, Listener listener) {
        if (!available(activity)) throw new IllegalArgumentException("Preview package required");
        this.activity = activity;
        this.hub = hub;
        this.listener = listener;
        receiver = new ANaviReceiver(hub);
        preferences = activity.getSharedPreferences("traffic_replay", Context.MODE_PRIVATE);
        automatic = preferences.getBoolean("automatic", false);
        scene = Math.max(0, Math.min(SCENES.length - 1, preferences.getInt("scene", 0)));
        chip = Ui.text(activity, "", 20, 0xFFFFFFFF, true);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setBackground(Ui.glass(24, 0xEB172332, 0xFF58B7FF));
        chip.setContentDescription("导航模拟控制：选择场景、切换主页、重播或恢复真实数据");
        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View view) { showMenu(); }
        });
        chip.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View view) {
                select((scene + 1) % SCENES.length);
                return true;
            }
        });
        stage.addView(chip, Ui.flpm(340, 48, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                0, 0, 0, 100));
        active = this;
        if (preferences.getBoolean("running", true)) select(scene);
        else updateChip();
    }

    public void handleIntent(Intent intent) {
        if (intent == null) return;
        if (intent.hasExtra("replayAuto")) {
            automatic = intent.getBooleanExtra("replayAuto", false);
            preferences.edit().putBoolean("automatic", automatic).apply();
        }
        if (intent.getBooleanExtra("replayLive", false)) stop();
        else if (intent.hasExtra("replayScene")) select(intent.getIntExtra("replayScene", 0));
        if (intent.getBooleanExtra("replayMenu", false)) showMenu();
    }

    public void resume() {
        resumed = true;
        if (running) select(scene);
    }

    public void pause() {
        resumed = false;
        handler.removeCallbacks(tick);
    }

    public void destroy() {
        pause();
        dismissDialog();
        release();
        if (active == this) active = null;
    }

    private void select(int value) {
        if (value < 0 || value >= SCENES.length) return;
        handler.removeCallbacks(tick);
        if (!isolated) {
            hub.stop();
            isolated = true;
        }
        scene = value;
        running = true;
        snapshot = null;
        resetNavigation();
        startedAt = SystemClock.elapsedRealtime();
        lastSecond = -1;
        preferences.edit().putBoolean("running", true).putInt("scene", scene).apply();
        hub.logPublic("REPLAY", SCENES[scene] + "；仅预览进程内解析，不向高德发送模拟广播");
        apply(0);
        lastSecond = 0;
        updateChip();
        listener.onRefresh();
        if (resumed) handler.postDelayed(tick, 250);
    }

    private void resetNavigation() {
        hub.clearNavigation();
        synchronized (hub.guide) {
            hub.guide.curRoad = "";
            hub.guide.nextRoad = "";
            hub.guide.nextNextRoad = "";
            hub.guide.cruiseRoad = "";
            hub.guide.cruiseRoadAt = 0;
            hub.guide.amapStateAt = 0;
            hub.guide.cameraDist = -1;
            hub.guide.cameraType = -1;
            hub.guide.cameraSpeed = -1;
            hub.guide.curSpeed = -1;
            hub.guide.limitedSpeed = 0;
        }
        deliver(frame(13011).putExtra("EXTRA_TMC_SEGMENT",
                "{\"tmc_segment_enabled\":false,\"tmc_info\":[]}"));
    }

    private void stop() {
        handler.removeCallbacks(tick);
        running = false;
        preferences.edit().putBoolean("running", false).apply();
        release();
        updateChip();
        listener.onRefresh();
    }

    private void release() {
        snapshot = null;
        if (isolated) {
            resetNavigation();
            isolated = false;
            hub.start();
        }
    }

    private void apply(int second) {
        if (scene == 12) {
            deliver(frame(10019).putExtra("EXTRA_STATE", 40));
            deliver(frame(60021).putExtra("curRoadName", "同华大道"));
            return;
        }
        int icon = scene == 1 || scene == 5 || scene == 15 || scene == 16 ? 3
                : scene == 0 || scene == 2 || scene == 4 || scene == 13 ? 2 : 9;
        deliver(guide(icon));
        deliver(frame(10019).putExtra("EXTRA_STATE", 15));
        if (scene >= 13) {
            snapshot = conditionalSignals(second);
        } else if (scene == 0 || scene == 1) {
            if (second % 9 == 0) light(scene == 0 ? 1 : 4, scene == 0 ? 38 : 16,
                    scene == 0 ? 0 : 3, scene == 0 ? 1 : 2);
        } else if (scene == 2) {
            if (second % 5 == 0) light(4, 41 - (second % 15 / 5) * 5, 3, 4);
        } else if (scene == 11) {
            if (second % 24 == 0) light(1, 38, 0, 1);
        } else if (scene == 6 || scene == 8) {
            if (second % 5 == 0) light(-1, 0, 0, 0);
        } else {
            int period = scene == 10 ? 120 : 32;
            light(scene == 5 ? 4 : 1, period + 3 - second % period,
                    scene == 5 ? 3 : 0, 0);
        }
        if (second % 5 == 0) {
            boolean lanes = scene >= 3 && scene != 7 && scene != 8;
            deliver(frame(13012).putExtra("EXTRA_DRIVE_WAY", lanes
                    ? laneJson(icon, scene != 9)
                    : "{\"drive_way_enabled\":true,\"drive_way_info\":[]}"));
            if (scene == 3 || scene == 4 || scene == 5) deliver(frame(13011)
                    .putExtra("EXTRA_TMC_SEGMENT", tmcJson()));
        }
    }

    private Intent guide(int icon) {
        String current = "韶关路", next = "东莞路二段";
        int distance = 1152, remaining = 3805, seconds = 603, speed = 53;
        int cameraDistance = -1, cameraType = -1, cameraSpeed = -1;
        int totalDistance = 3989, totalTime = 623, heading = 170;
        if (scene == 1) {
            current = "红阳路"; next = "凤祥路"; distance = 302;
            remaining = 939; seconds = 174; speed = 39; heading = 135;
            totalDistance = 2250; totalTime = 434; cameraDistance = 121;
            cameraType = 18; cameraSpeed = 0;
        } else if (scene == 2) {
            current = "同华大道"; next = "凤凰西二路"; distance = 1476;
            remaining = 2999; seconds = 466; speed = 0; heading = 88;
            totalDistance = 2999; totalTime = 466; cameraDistance = 456; cameraType = 12;
        } else if (scene >= 3) {
            current = "模拟路段"; next = icon == 2 ? "左转测试路"
                    : icon == 3 ? "右转测试路" : "直行测试路";
            distance = 320; remaining = 3800; seconds = 600; speed = 45;
            totalDistance = 5000; totalTime = 780; cameraDistance = 200;
            cameraType = 0; cameraSpeed = 60;
        }
        Intent intent = frame(10001).putExtra("CUR_ROAD_NAME", current)
                .putExtra("NEXT_ROAD_NAME", next).putExtra("NEXT_NEXT_ROAD_NAME", "")
                .putExtra("ICON", icon).putExtra("NEW_ICON", icon)
                .putExtra("NEXT_NEXT_TURN_ICON", 0).putExtra("NEXT_SEG_REMAIN_DIS", 0)
                .putExtra("SEG_REMAIN_DIS", distance).putExtra("NEXT_SEG_REMAIN_TIME", 0)
                .putExtra("ROUTE_REMAIN_DIS", remaining).putExtra("ROUTE_REMAIN_TIME", seconds)
                .putExtra("LIMITED_SPEED", scene >= 2 ? 60 : -1)
                .putExtra("CAMERA_DIST", cameraDistance).putExtra("CAMERA_TYPE", cameraType)
                .putExtra("CAMERA_SPEED", cameraSpeed).putExtra("CUR_SPEED", speed)
                .putExtra("CAR_DIRECTION", heading).putExtra("ROUTE_ALL_DIS", totalDistance)
                .putExtra("ROUTE_ALL_TIME", totalTime).putExtra("ROUNG_ABOUT_NUM", 0);
        return intent;
    }

    private static String laneJson(int icon, boolean recommended) {
        StringBuilder json = new StringBuilder("{\"drive_way_enabled\":true,\"drive_way_info\":[");
        int selected = icon == 2 ? 0 : icon == 3 ? 3 : 1;
        int[] icons = {16, 15, 15, 18};
        for (int index = 0; index < icons.length; index++) {
            if (index > 0) json.append(',');
            json.append("{\"drive_way_number\":").append(index)
                    .append(",\"trafficLaneType\":-1,\"drive_way_lane_Back_icon\":\"")
                    .append(icons[index]).append("\",\"trafficLaneAdvised\":")
                    .append(recommended && index == selected).append('}');
        }
        return json.append("]}").toString();
    }

    private static String tmcJson() {
        return "{\"tmc_segment_enabled\":true,\"finish_distance\":1200,"
                + "\"residual_distance\":3800,\"total_distance\":5000,\"tmc_info\":["
                + "{\"tmc_segment_number\":1,\"tmc_segment_distance\":1200,\"tmc_segment_percent\":24,\"tmc_status\":10},"
                + "{\"tmc_segment_number\":2,\"tmc_segment_distance\":1900,\"tmc_segment_percent\":38,\"tmc_status\":1},"
                + "{\"tmc_segment_number\":3,\"tmc_segment_distance\":1140,\"tmc_segment_percent\":23,\"tmc_status\":2},"
                + "{\"tmc_segment_number\":4,\"tmc_segment_distance\":760,\"tmc_segment_percent\":15,\"tmc_status\":3}]}";
    }

    private TrafficSignal[] conditionalSignals(int second) {
        int elapsed = second % 20;
        TrafficSignal left = new TrafficSignal(TrafficSignal.LEFT, 1, 38 - elapsed);
        TrafficSignal straight = new TrafficSignal(TrafficSignal.STRAIGHT, 4, 27 - elapsed);
        TrafficSignal right = new TrafficSignal(TrafficSignal.RIGHT, 1, 42 - elapsed);
        if (scene == 16) return new TrafficSignal[]{left, straight};
        if (scene == 17) return new TrafficSignal[]{straight};
        if (scene == 18) return new TrafficSignal[]{
                new TrafficSignal(TrafficSignal.LEFT, 1, -1),
                new TrafficSignal(TrafficSignal.STRAIGHT, 4, -1),
                new TrafficSignal(TrafficSignal.RIGHT, 1, -1)};
        if (scene == 19) return new TrafficSignal[]{straight, right};
        return new TrafficSignal[]{left, straight, right};
    }

    private Intent frame(int type) {
        return new Intent(ANaviReceiver.ACTION).setPackage(PACKAGE).putExtra("KEY_TYPE", type);
    }

    private void deliver(Intent intent) {
        receiver.onReceive(activity.getApplicationContext(), intent);
    }

    private void light(int status, int seconds, int greenLast, int direction) {
        deliver(frame(60073).putExtra("trafficLightStatus", status)
                .putExtra("redLightCountDownSeconds", seconds)
                .putExtra("greenLightLastSecond", greenLast).putExtra("dir", direction)
                .putExtra("waitRound", 0));
    }

    private void updateChip() {
        String kind = scene < 3 ? "日志复现" : scene < 13 ? "协议模拟" : "布局模拟";
        chip.setText(running ? kind + " " + (scene + 1) + "/" + SCENES.length + " · "
                + SHORT_NAMES[scene] + (automatic ? " · 自动" : " · 切换")
                : "模拟已停止 · 点击选择场景");
    }

    public void showMenu() {
        dismissDialog();
        String[] actions = {
                "选择场景（20种）", "下一个场景", "上一个场景", "重播当前场景",
                automatic ? "关闭自动切换" : "开启自动切换（每20秒）",
                "查看卡片主页", "查看信息主页", "查看极简主页"
        };
        dialog = new AlertDialog.Builder(activity)
                .setTitle(running ? SCENES[scene] : "导航模拟已停止")
                .setItems(actions, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface selectedDialog, int action) {
                        if (action == 0) showScenes();
                        else if (action == 1) select((scene + 1) % SCENES.length);
                        else if (action == 2) select((scene + SCENES.length - 1) % SCENES.length);
                        else if (action == 3) select(scene);
                        else if (action == 4) {
                            automatic = !automatic;
                            preferences.edit().putBoolean("automatic", automatic).apply();
                            select(scene);
                        } else if (action >= 5 && action <= 7) listener.onHomePage(action - 5);
                    }
                }).setNegativeButton("关闭", null)
                .setPositiveButton("恢复真实数据", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface selectedDialog, int button) { stop(); }
                })
                .setNeutralButton("数据说明", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface selectedDialog, int button) { showDetails(); }
                }).create();
        dialog.show();
    }

    private void showScenes() {
        dismissDialog();
        dialog = new AlertDialog.Builder(activity).setTitle("选择模拟场景")
                .setSingleChoiceItems(SCENES, scene, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface selectedDialog, int value) {
                        selectedDialog.dismiss();
                        select(value);
                    }
                }).setNegativeButton("返回", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface selectedDialog, int button) { showMenu(); }
                }).create();
        dialog.show();
    }

    private void showDetails() {
        dismissDialog();
        String details = "仅在 NiSA 红绿灯预览中运行，不修改原桌面，不向高德或其他应用发送模拟广播。\n\n"
                + "1—3：复现实车日志里已经记录的导航和单组灯态字段，按原接收器解析。"
                + "样本循环重播，不代表完整原始行程。1—2每9秒重新送入同一样本，3按5秒间隔循环41/36/31秒。"
                + "桌面保留原有3秒校准，显示秒数会比广播值少3秒。\n\n"
                + "4—13：使用高德现有字段构造测试数据，不是真实行车记录；车道、路况也由同一接收器解析。"
                + "断流场景持续24秒，其中灯态仅在开始发送一次，过期后自动隐藏。\n\n"
                + "14—20：仅验证已确认的三方向布局、强调和缺失处理。现有高德60073只有单组灯态，"
                + "dir的左右直映射未核实，三方向不是高德实际推送。\n\n"
                + "点击底部模拟按钮打开菜单；长按直接下一场景。同一场景可从菜单切换三个主页，"
                + "没有改变NiSA点击切昼夜、长按锁定的操作。";
        dialog = new AlertDialog.Builder(activity).setTitle("模拟数据来源与边界")
                .setMessage(details).setPositiveButton("知道了", null).create();
        dialog.show();
    }

    private void dismissDialog() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }
}
