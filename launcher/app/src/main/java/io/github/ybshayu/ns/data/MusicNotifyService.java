package io.github.ybshayu.ns.data;

import android.app.Notification;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.RemoteControlClient;
import android.media.RemoteController;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 通知使用权服务：API 19 上读取其它应用播放信息的正规入口。
 *
 * <p>同时挂 {@link RemoteController}（远程控制元数据）和通知栏扫描。
 * 只处理用户当前选中的那个音乐应用。
 *
 * <p>本车是 API 19：{@code onListenerConnected} / {@code getActiveNotifications}
 * 要到 API 21 才有，所以在 {@link #onCreate()} 里注册 RemoteController，
 * 通知只跟随后续 posted 事件。
 */
public class MusicNotifyService extends NotificationListenerService
        implements RemoteController.OnClientUpdateListener {

    private RemoteController remote;
    private String lastTitle = "";
    private String lastArtist = "";

    @Override
    public void onCreate() {
        super.onCreate();
        hookRemote();
    }

    @Override
    public void onDestroy() {
        unhookRemote();
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (remote == null) hookRemote();
        ingest(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        DataHub hub = DataHub.get(this);
        String pkg = hub.musicAppPkg();
        if (pkg.length() == 0 || !pkg.equals(sbn.getPackageName())) return;
        /* API 19 无法枚举仍在的通知；移除后等下一帧 posted / RemoteController 再填。 */
    }

    private void hookRemote() {
        if (remote != null) return;
        try {
            remote = new RemoteController(this, this);
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null || !am.registerRemoteController(remote)) {
                remote = null;
            }
        } catch (Throwable t) {
            remote = null;
        }
    }

    private void unhookRemote() {
        if (remote == null) return;
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.unregisterRemoteController(remote);
        } catch (Throwable ignored) {
        }
        remote = null;
    }

    private void ingest(StatusBarNotification sbn) {
        if (sbn == null) return;
        DataHub hub = DataHub.get(this);
        String pkg = hub.musicAppPkg();
        if (pkg.length() == 0 || !pkg.equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        Bundle extras = n.extras;
        String title = AppMusic.extraString(extras, Notification.EXTRA_TITLE);
        String text = AppMusic.extraString(extras, Notification.EXTRA_TEXT);
        String sub = AppMusic.extraString(extras, Notification.EXTRA_SUB_TEXT);
        if (title.length() == 0 && n.tickerText != null) {
            title = n.tickerText.toString().trim();
        }
        String lyric = AppMusic.lyricFromExtras(extras);
        if (lyric.length() == 0) {
            lyric = AppMusic.lyricFromText(text, title, lastArtist);
        }
        if (lyric.length() == 0 && n.tickerText != null) {
            lyric = AppMusic.lyricFromText(n.tickerText.toString(), title, lastArtist);
        }
        String artist = lastArtist;
        if (text.length() > 0 && (lyric.length() == 0 || text.equals(lastArtist))) {
            if (!text.equals(title) && !text.equals(lyric)) artist = text;
        } else if (sub.length() > 0 && !sub.equals(title)) {
            artist = sub;
        }
        if (title.length() > 0) lastTitle = title;
        if (artist.length() > 0) lastArtist = artist;
        hub.applyAppMusicMeta(lastTitle, lastArtist, lyric, -1, null);
    }

    private boolean selected() {
        return DataHub.get(this).musicAppPkg().length() > 0;
    }

    @Override
    public void onClientChange(boolean clearing) {
        if (!selected()) return;
        if (clearing) {
            lastTitle = "";
            lastArtist = "";
        }
    }

    @Override
    public void onClientPlaybackStateUpdate(int state) {
        onClientPlaybackStateUpdate(state, 0L, 0L, 1f);
    }

    @Override
    public void onClientPlaybackStateUpdate(int state, long stateChangeTimeMs,
                                            long currentPosMs, float speed) {
        if (!selected()) return;
        boolean playing = state == RemoteControlClient.PLAYSTATE_PLAYING;
        DataHub.get(this).applyAppMusicMeta(null, null, null, -1, Boolean.valueOf(playing));
        if (currentPosMs > 0) DataHub.get(this).applyAppMusicProgress(currentPosMs, -1);
    }

    @Override
    public void onClientTransportControlUpdate(int transportControlFlags) {
    }

    @Override
    public void onClientMetadataUpdate(RemoteController.MetadataEditor editor) {
        if (!selected() || editor == null) return;
        String title = editor.getString(MediaMetadataRetriever.METADATA_KEY_TITLE, "");
        String artist = editor.getString(MediaMetadataRetriever.METADATA_KEY_ARTIST, "");
        long dur = editor.getLong(MediaMetadataRetriever.METADATA_KEY_DURATION, -1);
        if (title != null && title.length() > 0) lastTitle = title;
        if (artist != null && artist.length() > 0) lastArtist = artist;
        DataHub.get(this).applyAppMusicMeta(title, artist, null, dur, null);
    }
}
