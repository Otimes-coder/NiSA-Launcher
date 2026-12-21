package io.github.ybshayu.ns.data;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

/**
 * 第三方音乐应用桥：选中某个已安装应用后，用媒体键控制它，
 * 并从通知 / 远程控制元数据 / 无障碍界面里读取它真正暴露出来的歌名和歌词。
 *
 * <p>不绑定任何一家播放器，也不依赖破解包。应用自己不给的字段就空着。
 */
public final class AppMusic {

    /** 与车机 SourceConst 错开：5 = 用户选中的第三方音乐应用。 */
    public static final int SRC_APP = 5;

    private AppMusic() {
    }

    public static boolean listenerEnabled(Context c) {
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(),
                    "enabled_notification_listeners");
            if (flat == null || flat.length() == 0) return false;
            String me = c.getPackageName();
            String[] parts = flat.split(":");
            for (int i = 0; i < parts.length; i++) {
                ComponentName cn = ComponentName.unflattenFromString(parts[i]);
                if (cn != null && me.equals(cn.getPackageName())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean accessEnabled(Context c) {
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (flat == null || flat.length() == 0) return false;
            String want = c.getPackageName() + "/"
                    + MusicAccessService.class.getName();
            String[] parts = flat.split(":");
            for (int i = 0; i < parts.length; i++) {
                if (want.equalsIgnoreCase(parts[i].trim())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void openListenerSettings(Context c) {
        try {
            Intent i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    public static void openAccessSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    public static String labelOf(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return "";
        try {
            PackageManager pm = c.getPackageManager();
            CharSequence n = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (n != null && n.length() > 0) return n.toString();
        } catch (Throwable ignored) {
        }
        return pkg;
    }

    public static boolean installed(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 把媒体键发给指定包。先定向广播，失败再走系统分发。 */
    public static void sendKey(Context c, String pkg, int keyCode) {
        if (c == null || pkg == null || pkg.length() == 0) return;
        long now = SystemClock.uptimeMillis();
        sendOne(c, pkg, new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        sendOne(c, pkg, new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
    }

    private static void sendOne(Context c, String pkg, KeyEvent ev) {
        try {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
            i.setPackage(pkg);
            i.putExtra(Intent.EXTRA_KEY_EVENT, ev);
            c.sendOrderedBroadcast(i, null);
        } catch (Throwable ignored) {
        }
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.dispatchMediaKeyEvent(ev);
        } catch (Throwable ignored) {
        }
    }

    public static String extraString(Bundle extras, String key) {
        if (extras == null || key == null) return "";
        try {
            CharSequence cs = extras.getCharSequence(key);
            if (cs != null) return cs.toString().trim();
        } catch (Throwable ignored) {
        }
        try {
            String s = extras.getString(key);
            if (s != null) return s.trim();
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** 通知 extras 里任何名字带 lyric / lrc 的字段都当作歌词。 */
    public static String lyricFromExtras(Bundle extras) {
        if (extras == null) return "";
        try {
            for (String k : extras.keySet()) {
                if (k == null) continue;
                String lk = k.toLowerCase();
                if (lk.indexOf("lyric") >= 0 || lk.indexOf("lrc") >= 0
                        || k.indexOf("歌词") >= 0) {
                    String v = extraString(extras, k);
                    if (v.length() > 0) return v;
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /**
     * 通知正文如果既不是歌名也不是歌手，就当作应用正在展示的当前歌词。
     * 对不上就返回空，绝不拿歌名冒充歌词。
     */
    public static String lyricFromText(String text, String title, String artist) {
        if (text == null) return "";
        String t = text.trim();
        if (t.length() == 0) return "";
        if (title != null && t.equals(title.trim())) return "";
        if (artist != null && t.equals(artist.trim())) return "";
        if (title != null && artist != null) {
            String a = artist.trim();
            String b = title.trim();
            if (t.equals(a + " - " + b) || t.equals(b + " - " + a)
                    || t.equals(a + "-" + b) || t.equals(b + "-" + a)) {
                return "";
            }
        }
        return t;
    }
}
