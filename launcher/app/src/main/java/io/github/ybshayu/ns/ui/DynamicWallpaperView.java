package io.github.ybshayu.ns.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import java.io.FileInputStream;

public final class DynamicWallpaperView extends FrameLayout implements TextureView.SurfaceTextureListener {
    public interface Listener {
        void onPlaybackError();
    }

    private final TextureView texture;
    private final View shade;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Surface surface;
    private Listener listener;
    private String path = "";
    private boolean allowed, attached, failed, screenOn = true, accOff;
    private boolean prepared, frameShown;
    private int videoWidth, videoHeight;
    private final Runnable prepareTimeout = new Runnable() {
        public void run() {
            if (player != null) fail();
        }
    };
    private final BroadcastReceiver powerWatcher = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) screenOn = false;
            if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) screenOn = true;
            if ("com.hsae.auto.ACTION_ACC_STATE".equals(action) && intent.getExtras() != null) {
                Object state = intent.getExtras().get("acc_state");
                if (state instanceof Boolean) accOff = !((Boolean) state);
                else if (state instanceof Number) accOff = ((Number) state).intValue() == 0;
            }
            if (screenOn && !accOff) failed = false;
            updatePlayback();
        }
    };

    public DynamicWallpaperView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        texture = new TextureView(context);
        texture.setOpaque(false);
        texture.setAlpha(0f);
        texture.setSurfaceTextureListener(this);
        addView(texture, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        shade = new View(context) {
            private final Paint paint = new Paint();

            @Override
            protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
                super.onSizeChanged(width, height, oldWidth, oldHeight);
                paint.setShader(new LinearGradient(0, 0, 0, Math.max(1, getHeight() * 96f / 720f),
                        new int[]{0xAA000000, 0xAA000000, 0x38000000},
                        new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            }

            @Override
            protected void onDraw(Canvas canvas) {
                canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            }
        };
        shade.setAlpha(0f);
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setVisibility(GONE);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setVideo(String path) {
        String next = path == null ? "" : path;
        if (this.path.equals(next)) return;
        releasePlayer();
        this.path = next;
        failed = false;
        setVisibility(next.length() == 0 ? GONE : VISIBLE);
        updatePlayback();
    }

    public void setPlaybackAllowed(boolean allowed) {
        if (this.allowed == allowed) return;
        this.allowed = allowed;
        if (allowed) failed = false;
        updatePlayback();
    }

    private void updatePlayback() {
        if (!allowed || !attached || !screenOn || accOff || !isShown() || !hasWindowFocus()) {
            releasePlayer();
            return;
        }
        if (player != null || path.length() == 0 || failed || !texture.isAvailable()) return;
        if (!isHardwareAccelerated()) {
            fail();
            return;
        }
        try {
            final MediaPlayer session = new MediaPlayer();
            player = session;
            surface = new Surface(texture.getSurfaceTexture());
            session.setSurface(surface);
            session.setLooping(true);
            session.setVolume(0f, 0f);
            session.setScreenOnWhilePlaying(false);
            session.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer prepared) {
                    if (player != session) return;
                    videoWidth = prepared.getVideoWidth();
                    videoHeight = prepared.getVideoHeight();
                    updateTransform();
                    try {
                        prepared.start();
                        DynamicWallpaperView.this.prepared = true;
                    } catch (RuntimeException error) {
                        fail();
                    }
                }
            });
            session.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                public boolean onInfo(MediaPlayer current, int what, int extra) {
                    if (player == session && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        showFirstFrame();
                    }
                    return false;
                }
            });
            session.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                public void onVideoSizeChanged(MediaPlayer current, int width, int height) {
                    if (player != session) return;
                    videoWidth = width;
                    videoHeight = height;
                    updateTransform();
                }
            });
            session.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer current, int what, int extra) {
                    if (player == session) {
                        Log.w("NISA_VIDEO", "playback error " + what + "/" + extra);
                        fail();
                    }
                    return true;
                }
            });
            FileInputStream input = new FileInputStream(path);
            try {
                session.setDataSource(input.getFD());
            } finally {
                input.close();
            }
            session.prepareAsync();
            main.postDelayed(prepareTimeout, 12000);
        } catch (Exception error) {
            Log.w("NISA_VIDEO", "prepare failed", error);
            fail();
        }
    }

    private void updateTransform() {
        if (videoWidth <= 0 || videoHeight <= 0 || texture.getWidth() <= 0 || texture.getHeight() <= 0) return;
        float width = texture.getWidth(), height = texture.getHeight();
        float scale = Math.max(width / videoWidth, height / videoHeight);
        Matrix transform = new Matrix();
        transform.setScale(videoWidth * scale / width, videoHeight * scale / height, width / 2f, height / 2f);
        texture.setTransform(transform);
    }

    private void fail() {
        failed = true;
        releasePlayer();
        if (listener != null) listener.onPlaybackError();
    }

    private void showFirstFrame() {
        if (frameShown) return;
        frameShown = true;
        main.removeCallbacks(prepareTimeout);
        texture.setAlpha(1f);
        shade.setAlpha(1f);
        Log.i("NISA_VIDEO", "first frame; silent looping active");
    }

    private void releasePlayer() {
        main.removeCallbacks(prepareTimeout);
        prepared = false;
        frameShown = false;
        texture.setAlpha(0f);
        shade.setAlpha(0f);
        MediaPlayer previous = player;
        player = null;
        if (previous != null) {
            previous.setOnPreparedListener(null);
            previous.setOnInfoListener(null);
            previous.setOnErrorListener(null);
            previous.setOnVideoSizeChangedListener(null);
            previous.release();
            Log.i("NISA_VIDEO", "player released");
        }
        if (surface != null) surface.release();
        surface = null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        PowerManager power = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        screenOn = power == null || power.isScreenOn();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction("com.hsae.auto.ACTION_ACC_STATE");
        getContext().registerReceiver(powerWatcher, filter);
        updatePlayback();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        releasePlayer();
        getContext().unregisterReceiver(powerWatcher);
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) failed = false;
        updatePlayback();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (texture != null) updatePlayback();
    }

    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        updateTransform();
        updatePlayback();
    }

    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        updateTransform();
    }

    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        releasePlayer();
        return true;
    }

    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if (prepared && player != null) showFirstFrame();
    }
}
