package io.github.ybshayu.ns.data;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 可选无障碍服务：当选中的音乐应用把歌词画在自己的界面上时，读取当前歌词行。
 *
 * <p>桌面在前台时看不到对方窗口，所以这条路只在音乐应用自己处于前台时有效。
 * 应用界面里找不到歌词节点就什么都不写。
 */
public class MusicAccessService extends AccessibilityService {

    @Override
    protected void onServiceConnected() {
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        info.notificationTimeout = 250;
        setServiceInfo(info);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        DataHub hub = DataHub.get(this);
        String pkg = hub.musicAppPkg();
        if (pkg.length() == 0 || event == null) return;
        CharSequence ep = event.getPackageName();
        if (ep == null || !pkg.equals(ep.toString())) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            String lyric = findLyric(root, 0);
            if (lyric != null && lyric.length() > 0) {
                hub.applyAppMusicMeta(null, null, lyric, -1, null);
            }
        } finally {
            root.recycle();
        }
    }

    @Override
    public void onInterrupt() {
    }

    private static String findLyric(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 18) return null;
        String id = null;
        try {
            id = node.getViewIdResourceName();
        } catch (Throwable ignored) {
        }
        CharSequence tx = node.getText();
        if (tx != null && tx.length() > 0 && looksLikeLyricId(id)) {
            return tx.toString().trim();
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 0 && looksLikeLyricId(id)) {
            return desc.toString().trim();
        }
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch == null) continue;
            try {
                String hit = findLyric(ch, depth + 1);
                if (hit != null && hit.length() > 0) return hit;
            } finally {
                ch.recycle();
            }
        }
        return null;
    }

    private static boolean looksLikeLyricId(String id) {
        if (id == null) return false;
        String s = id.toLowerCase();
        return s.indexOf("lyric") >= 0 || s.indexOf("lrc") >= 0
                || id.indexOf("歌词") >= 0;
    }
}
