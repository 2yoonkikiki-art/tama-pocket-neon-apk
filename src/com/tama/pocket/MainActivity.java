package com.tama.pocket;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.EditText;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.DialogInterface;
import android.os.Build;
import android.view.TextureView;
import android.view.Surface;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.Manifest;
import android.content.pm.PackageManager;
import android.view.WindowManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import android.content.SharedPreferences;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    /* libretro joypad ids */
    static final int ID_B = 0;
    static final int ID_Y = 1;
    static final int ID_SELECT = 2;
    static final int ID_START = 3;
    static final int ID_UP = 4;
    static final int ID_DOWN = 5;
    static final int ID_LEFT = 6;
    static final int ID_RIGHT = 7;
    static final int ID_A = 8;
    static final int ID_X = 9;
    static final int ID_L = 10;
    static final int ID_R = 11;

    private ImageView imageView;
    private TextView status;
    private Bitmap bitmap;
    private Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running = true;
    private volatile boolean paused = false;
    private volatile int speed = 2; /* 0=0.25x,1=0.5x,2=1x,3=2x,4=3x,5=MAX */
    private double speedMultiplier() {
        switch (speed) {
            case 0: return 0.25;
            case 1: return 0.5;
            case 2: return 1.0;
            case 3: return 2.0;
            case 4: return 3.0;
            case 5: return 99.0;
            default: return 1.0;
        }
    }
    private String speedLabel() {
        switch (speed) {
            case 0: return "[0.25x]";
            case 1: return "[0.5x]";
            case 2: return "[1x]";
            case 3: return "[2x]";
            case 4: return "[3x]";
            case 5: return "[MAX]";
            default: return "[1x]";
        }
    }
    private volatile String currentRomName = "paradise-neon-planets.bin";
    private volatile float volume = 1.0f;
    private int volStep = 4; /* 0..4 */
    private volatile float brightness = 1.0f;
    private int brtStep = 4; /* 1..4 */
    private int bgMode = 0; // 0=black,1=dark,2=white,3=custom,4=transparent(camera)
    private int bgColor = Color.BLACK;
    private int customColor = Color.parseColor("#203040");
    private float screenAlpha = 1.0f;
    private FrameLayout rootFrame;
    private LinearLayout mainRoot;
    private TextureView cameraView;
    private Camera camera;
    private boolean cameraOn = false;
    private boolean ghostingOn = false;
    private boolean pixelSnapOn = true;
    private int autoSaveMinutes = 1; // 0=off
    private static final String PREFS = "tama_prefs";
    private static final String VERSION = "v1.4.0";
    private boolean keepScreenOn = true;
    private int screenSizeStep = 2; // 0=50,1=75,2=100,3=125,4=150,5=200
    private int lang = 0; // 0=en,1=ko,2=ja,3=es,4=zh,5=pt
    private static final String[] LANGS = new String[]{"English","한국어","日本語","Español","中文","Português"};
    private Thread loopThread;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Color.BLACK);

        cameraView = new TextureView(this);
        cameraView.setVisibility(View.GONE);
        rootFrame.addView(cameraView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        mainRoot = new LinearLayout(this);
        mainRoot.setOrientation(LinearLayout.VERTICAL);
        mainRoot.setBackgroundColor(Color.TRANSPARENT);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(12f);
        status.setText("Tama Pocket - starting...");
        status.setPadding(12, 8, 12, 4);
        mainRoot.addView(status);

        imageView = new ImageView(this);
        imageView.setAdjustViewBounds(true);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        imageView.setImageBitmap(bitmap);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        mainRoot.addView(imageView, imgLp);

        /* row 1: A B C */
        LinearLayout row1 = row();
        row1.addView(holdButton("A", ID_Y));
        row1.addView(holdButton("B", ID_B));
        row1.addView(holdButton("C", ID_A));
        mainRoot.addView(row1);

        /* row 2: dial left, dial press, dial right */
        LinearLayout row2 = row();
        row2.addView(holdButton("< DIAL", ID_L));
        row2.addView(holdButton("PRESS", ID_X));
        row2.addView(holdButton("DIAL >", ID_R));
        mainRoot.addView(row2);

        /* row 3: physical extras + settings */
        LinearLayout row3 = row();
        row3.addView(holdButtonSmall("UP", ID_UP));
        row3.addView(holdButtonSmall("DOWN", ID_DOWN));
        Button setBtn = new Button(this); styleSmall(setBtn, "SET");
        setBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showSettings(); } });
        row3.addView(setBtn, smallLp());
        mainRoot.addView(row3);

        rootFrame.addView(mainRoot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootFrame);
        applyBackground();
        showStartupNotification();
        loadPrefs();
        if (keepScreenOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyScreenSize();
        checkForUpdate(false);

        /* copy bundled rom from assets if needed */
        final String romPath = ensureBundledRom();
        final String corePath = getApplicationInfo().nativeLibraryDir + "/libtamagotchi_libretro_android.so";
        final String sysDir = getFilesDir().getAbsolutePath();
        final String saveDir = getFilesDir().getAbsolutePath();

        new Thread(new Runnable() {
            public void run() {
                final String res = NativeBridge.nativeInit(corePath, romPath, sysDir, saveDir);
                ui.post(new Runnable() { public void run() { status.setText(res); } });
                if ("ok".equals(res)) {
                    loadRamAuto();
                    startLoop();
                }
            }
        }).start();
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        r.setPadding(6, 4, 6, 4);
        return r;
    }

    private LinearLayout.LayoutParams smallLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(4,2,4,2);
        return lp;
    }

    private void styleSmall(Button b, String text) {
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13f);
    }

    private Button actionButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        styleSmall(b, label);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = smallLp();
        ((LinearLayout.LayoutParams)lp).weight = 1f;
        b.setLayoutParams(lp);
        return b;
    }

    private View holdButtonSmall(String label, final int id) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lp.setMargins(4, 2, 4, 2);
        b.setLayoutParams(lp);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                int a = e.getAction();
                if (a == MotionEvent.ACTION_DOWN) { NativeBridge.nativeSetButton(id, true); v.setPressed(true); }
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { NativeBridge.nativeSetButton(id, false); v.setPressed(false); }
                return true;
            }
        });
        return b;
    }

    private View holdButton(String label, final int id) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(18f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(72), 1f);
        lp.setMargins(6, 4, 6, 4);
        b.setLayoutParams(lp);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                int a = e.getAction();
                if (a == MotionEvent.ACTION_DOWN) {
                    NativeBridge.nativeSetButton(id, true);
                    v.setPressed(true);
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    NativeBridge.nativeSetButton(id, false);
                    v.setPressed(false);
                }
                return true;
            }
        });
        return b;
    }

    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density); }

    private String ensureBundledRom() {
        File out = new File(getFilesDir(), "paradise-neon-planets.bin");
        if (!out.exists()) {
            try {
                InputStream in = getAssets().open("paradise-neon-planets.bin");
                FileOutputStream fos = new FileOutputStream(out);
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                in.close(); fos.close();
            } catch (Exception e) {
                ui.post(new Runnable(){ public void run(){ status.setText("ROM copy failed: " + e); } });
            }
        }
        return out.getAbsolutePath();
    }

    private android.media.AudioTrack audioTrack;
    private void startAudio() {
        try {
            int sr = NativeBridge.nativeSampleRate();
            if (sr < 8000 || sr > 192000) sr = 48000;
            int minBuf = android.media.AudioTrack.getMinBufferSize(sr,
                    android.media.AudioFormat.CHANNEL_OUT_STEREO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            if (minBuf <= 0) minBuf = sr / 10 * 4;
            int bufSize = Math.max(minBuf * 2, sr / 2 * 4); // ~0.5s
            audioTrack = new android.media.AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC,
                    sr,
                    android.media.AudioFormat.CHANNEL_OUT_STEREO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                    bufSize,
                    android.media.AudioTrack.MODE_STREAM);
            if (audioTrack.getState() == android.media.AudioTrack.STATE_INITIALIZED) {
                audioTrack.play();
                try { audioTrack.setStereoVolume(volume, volume); } catch (Exception ignored) {}
            } else {
                audioTrack.release();
                audioTrack = null;
            }
        } catch (Exception e) {
            audioTrack = null;
        }
    }

    private void pumpAudio() {
        if (audioTrack == null) return;
        try {
            short[] buf = new short[4096];
            for (int i = 0; i < 8; i++) {
                int n = NativeBridge.nativePullAudio(buf);
                if (n <= 0) break;
                if (Build.VERSION.SDK_INT >= 21)
                    audioTrack.write(buf, 0, n, android.media.AudioTrack.WRITE_NON_BLOCKING);
                else
                    audioTrack.write(buf, 0, n);
            }
        } catch (Exception ignored) {}
    }

    private void startLoop() {
        if (loopThread != null) return;
        startAudio();
        loopThread = new Thread(new Runnable() {
            public void run() {
                long lastFramePush = 0;
                long lastFpsMark = System.currentTimeMillis();
                long lastAutoSave = System.currentTimeMillis();
                int framesRun = 0;
                double measured = 0;
                double targetFps = NativeBridge.nativeFps();
                if (targetFps < 5.0 || targetFps > 240.0) targetFps = 60.0;
                final double baseFps = targetFps;
                long nextFrame = System.nanoTime();
                while (running) {
                    if (paused) { try { Thread.sleep(50); } catch (Exception ignored) {} nextFrame = System.nanoTime(); continue; }
                    double speedMul = speedMultiplier();
                    if (speedMul >= 99.0) {
                        // MAX: run tight batches, no audio
                        for (int i = 0; i < 16; i++) { NativeBridge.nativeRun(); framesRun++; }
                        if ((framesRun & 127) == 0) { short[] tmp = new short[4096]; while (NativeBridge.nativePullAudio(tmp) > 0) {} }
                    } else if (speedMul > 1.0) {
                        // fast (2x/3x): paced but no audio blocking
                        double curTarget = baseFps * speedMul;
                        if (curTarget < 1.0) curTarget = 1.0;
                        long frameNs = (long)(1000000000.0 / curTarget);
                        NativeBridge.nativeRun(); framesRun++;
                        long nowN = System.nanoTime();
                        long sleepNs = (nextFrame + frameNs) - nowN;
                        nextFrame += frameNs;
                        if (sleepNs > 1000000L) {
                            try { Thread.sleep(sleepNs / 1000000L, (int)(sleepNs % 1000000L)); } catch (Exception ignored) {}
                        } else if (sleepNs < -frameNs * 6) {
                            nextFrame = nowN; // fell behind
                        }
                        // drain audio buffer (no blocking write)
                        if ((framesRun & 7) == 0) { short[] tmp = new short[4096]; while (NativeBridge.nativePullAudio(tmp) > 0) {} }
                    } else {
                        double curTarget = baseFps * speedMul;
                        if (curTarget < 1.0) curTarget = 1.0;
                        long frameNs = (long)(1000000000.0 / curTarget);
                        NativeBridge.nativeRun(); framesRun++;
                        long nowN = System.nanoTime();
                        long sleepNs = (nextFrame + frameNs) - nowN;
                        nextFrame += frameNs;
                        if (sleepNs > 2000000L) {
                            try { Thread.sleep(sleepNs / 1000000L, (int)(sleepNs % 1000000L)); } catch (Exception ignored) {}
                        } else if (sleepNs < -frameNs * 6) {
                            nextFrame = nowN; // fell behind
                        }
                        pumpAudio();
                    }

                    long now = System.currentTimeMillis();
                    if (now - lastFramePush >= 16) {
                        lastFramePush = now;
                        final int[] buf = NativeBridge.nativeFrame();
                        if (buf != null && buf.length > 2) {
                            final int w = buf[0]; final int h = buf[1];
                            ui.post(new Runnable() { public void run() { updateFrame(buf, w, h); } });
                        }
                    }
                    if (now - lastFpsMark >= 1000) {
                        measured = framesRun * 1000.0 / (now - lastFpsMark);
                        framesRun = 0; lastFpsMark = now;
                        final String st = String.format("%s | %.0f/%.0f fps %s", currentRomName, measured, baseFps, speedLabel());
                        ui.post(new Runnable(){ public void run(){ status.setText(st); } });
                    }
                    int asm = autoSaveMinutes;
                    if (asm > 0 && (now - lastAutoSave >= asm * 60000L)) {
                        lastAutoSave = now;
                        NativeBridge.nativeSaveState(statePath());
                        NativeBridge.nativeSaveRam(ramPath());
                    }
                }
            }
        });
        loopThread.setPriority(Thread.MAX_PRIORITY);
        loopThread.start();
    }

    private void updateFrame(int[] buf, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (bitmap == null || bitmap.getWidth() != w || bitmap.getHeight() != h) {
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            imageView.setImageBitmap(bitmap);
        }
        bitmap.setPixels(buf, 2, w, 0, 0, w, h);
        imageView.invalidate();
    }

    private String statePath() {
        return new File(getFilesDir(), currentRomName + ".state").getAbsolutePath();
    }
    private String ramPath() {
        return new File(getFilesDir(), currentRomName + ".sav").getAbsolutePath();
    }

    private void doSave() {
        boolean ok1 = NativeBridge.nativeSaveState(statePath());
        boolean ok2 = NativeBridge.nativeSaveRam(ramPath());
        if (ok1 || ok2) toast("Saved (state" + (ok1?" ok":"-") + ", ram" + (ok2?" ok":"-") + ")");
        else toast("Save not supported by this core (auto-save may still work)");
    }
    private void doLoadState() {
        boolean ok = NativeBridge.nativeLoadState(statePath());
        boolean ok2 = false;
        if (!ok) ok2 = NativeBridge.nativeLoadRam(ramPath());
        toast((ok||ok2) ? "Loaded" : "No save found");
    }
    private void loadRamAuto() {
        File s = new File(statePath());
        if (s.exists()) { NativeBridge.nativeLoadState(statePath()); return; }
        File r = new File(ramPath());
        if (r.exists()) NativeBridge.nativeLoadRam(ramPath());
    }

    private void reloadRom() {
        toast("Reloading ROM...");
        final String romPath = ensureBundledRom();
        final String corePath = getApplicationInfo().nativeLibraryDir + "/libtamagotchi_libretro_android.so";
        final String sysDir = getFilesDir().getAbsolutePath();
        final String saveDir = getFilesDir().getAbsolutePath();
        new Thread(new Runnable() {
            public void run() {
                try { NativeBridge.nativeSaveState(statePath()); } catch (Exception ignored) {}
                try { NativeBridge.nativeSaveRam(ramPath()); } catch (Exception ignored) {}
                running = false;
                try { if (loopThread != null) loopThread.join(1500); } catch (Exception ignored) {}
                loopThread = null;
                try { if (audioTrack != null) { audioTrack.pause(); audioTrack.flush(); } } catch (Exception ignored) {}
                try { NativeBridge.nativeClose(); } catch (Exception ignored) {}
                final String res = NativeBridge.nativeInit(corePath, romPath, sysDir, saveDir);
                ui.post(new Runnable() { public void run() { status.setText(res); } });
                if ("ok".equals(res)) {
                    loadRamAuto();
                    running = true;
                    startLoop();
                } else {
                    running = true;
                }
            }
        }).start();
    }

    private void pickRom() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, 1001);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 2002) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (bgMode == 4) startCameraBg();
            } else {
                toast("Camera permission denied");
            }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (req == 1001) {
            loadRomFromUri(uri);
        } else if (req == 2003) {
            new Thread(new Runnable(){ public void run(){ doExportBackupToUri(uri); } }).start();
        } else if (req == 2004) {
            new Thread(new Runnable(){ public void run(){ doImportBackupFromUri(uri); } }).start();
        }
    }

    private void loadRomFromUri(final Uri uri) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String name = "rom.bin";
                    String last = uri.getLastPathSegment();
                    if (last != null) {
                        int slash = last.lastIndexOf('/');
                        name = slash >= 0 ? last.substring(slash + 1) : last;
                        if (!name.contains(".")) name = name + ".bin";
                    }
                    File out = new File(getFilesDir(), name);
                    InputStream in = getContentResolver().openInputStream(uri);
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] b = new byte[65536]; int n; long total = 0;
                    while ((n = in.read(b)) > 0) { fos.write(b,0,n); total+=n; }
                    in.close(); fos.close();
                    final String finalName = name;
                    final String path = out.getAbsolutePath();
                    final long sz = total;
                    ui.post(new Runnable(){ public void run(){ switchRom(path, finalName, sz); } });
                } catch (final Exception e) {
                    ui.post(new Runnable(){ public void run(){ toast("ROM load failed: " + e); } });
                }
            }
        }).start();
    }

    private void switchRom(String romPath, String name, long sz) {
        /* save current */
        NativeBridge.nativeSaveState(statePath());
        NativeBridge.nativeSaveRam(ramPath());
        running = false;
        if (loopThread != null) { try { loopThread.join(1500); } catch (Exception ignored) {} loopThread = null; }
        NativeBridge.nativeClose();
        String corePath = getApplicationInfo().nativeLibraryDir + "/libtamagotchi_libretro_android.so";
        String sysDir = getFilesDir().getAbsolutePath();
        String res = NativeBridge.nativeInit(corePath, romPath, sysDir, sysDir);
        currentRomName = name;
        status.setText(name + " (" + (sz/1024/1024) + "MB) " + res);
        if ("ok".equals(res)) {
            loadRamAuto();
            running = true;
            paused = false;
            startLoop();
        } else {
            toast("Failed: " + res);
        }
    }


    private void showStartupNotification() {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2001);
                }
            }
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            String ch = "tama_run";
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel c = new NotificationChannel(ch, "Tama Pocket", NotificationManager.IMPORTANCE_LOW);
                c.setDescription("Tama Pocket status");
                nm.createNotificationChannel(c);
            }
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = (Build.VERSION.SDK_INT >= 26) ? new Notification.Builder(this, ch) : new Notification.Builder(this);
            b.setContentTitle("Tama Pocket running")
             .setContentText("Tap to open. Sound/controls inside app.")
             .setSmallIcon(android.R.drawable.ic_media_play)
             .setContentIntent(pi)
             .setOngoing(true);
            nm.notify(1, b.build());
        } catch (Exception ignored) {}
    }

    private void applyBackground() {
        try {
            if (bgMode == 4) {
                rootFrame.setBackgroundColor(Color.BLACK);
                mainRoot.setBackgroundColor(Color.TRANSPARENT);
                if (imageView != null) imageView.setAlpha(screenAlpha);
                startCameraBg();
            } else {
                stopCameraBg();
                rootFrame.setBackgroundColor(bgColor);
                mainRoot.setBackgroundColor(Color.TRANSPARENT);
                if (imageView != null) imageView.setAlpha(screenAlpha);
            }
        } catch (Exception e) { toast("Background error: " + e.getMessage()); }
    }

    private void startCameraBg() {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, 2002);
                    toast("Camera permission needed");
                    return;
                }
            }
            if (cameraView == null) return;
            cameraView.setVisibility(View.VISIBLE);
            if (camera != null) return;
            cameraView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) { openCamera(surface); }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {}
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { stopCameraBg(); return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
            });
            if (cameraView.isAvailable() && cameraView.getSurfaceTexture() != null) {
                openCamera(cameraView.getSurfaceTexture());
            }
        } catch (Exception e) {
            toast("Camera bg error: " + e.getMessage());
        }
    }

    private void openCamera(SurfaceTexture surface) {
        try {
            if (camera != null) return;
            camera = Camera.open(0);
            Camera.Parameters p = camera.getParameters();
            Camera.Size best = null;
            for (Camera.Size sz : p.getSupportedPreviewSizes()) {
                if (best == null || (sz.width * sz.height < best.width * best.height && sz.width >= 640)) best = sz;
            }
            if (best != null) p.setPreviewSize(best.width, best.height);
            camera.setParameters(p);
            camera.setDisplayOrientation(90);
            camera.setPreviewTexture(surface);
            camera.startPreview();
            cameraOn = true;
        } catch (Exception e) {
            toast("Camera open failed: " + e.getMessage());
            cameraView.setVisibility(View.GONE);
            cameraOn = false;
        }
    }

    private void stopCameraBg() {
        try { if (camera != null) { camera.stopPreview(); camera.release(); } } catch (Exception ignored) {}
        camera = null; cameraOn = false;
        if (cameraView != null) cameraView.setVisibility(View.GONE);
    }

    private void loadPrefs() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        autoSaveMinutes = p.getInt("autoSaveMinutes", 1);
        bgMode = p.getInt("bgMode", 0);
        customColor = p.getInt("customColor", Color.parseColor("#203040"));
        screenAlpha = p.getFloat("screenAlpha", 1.0f);
        if (screenAlpha < 0.15f) screenAlpha = 0.15f;
        if (screenAlpha > 1.0f) screenAlpha = 1.0f;
        volume = p.getFloat("volume", 1.0f);
        volStep = p.getInt("volStep", 4);
        brightness = p.getFloat("brightness", 1.0f);
        brtStep = p.getInt("brtStep", 4);
        ghostingOn = p.getBoolean("ghostingOn", false);
        pixelSnapOn = p.getBoolean("pixelSnapOn", true);
        lang = p.getInt("lang", 0);
        speed = p.getInt("speed", 2);
        keepScreenOn = p.getBoolean("keepScreenOn", true);
        screenSizeStep = p.getInt("screenSizeStep", 2);
        boolean uart = p.getBoolean("uart", false);
        NativeBridge.nativeSetUart(uart);
        NativeBridge.nativeSetOption("lcd_ghosting", ghostingOn?50:0);
        NativeBridge.nativeSetOption("pixel_snap", pixelSnapOn?1:0);
        if (bgMode == 0) bgColor = Color.BLACK;
        else if (bgMode == 1) bgColor = Color.parseColor("#202020");
        else if (bgMode == 2) bgColor = Color.WHITE;
        else if (bgMode == 3) bgColor = customColor;
        applyBackground();
    }
    private void savePrefs() {
        SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        e.putInt("autoSaveMinutes", autoSaveMinutes);
        e.putInt("bgMode", bgMode);
        e.putInt("customColor", customColor);
        e.putFloat("screenAlpha", screenAlpha);
        e.putFloat("volume", volume);
        e.putInt("volStep", volStep);
        e.putFloat("brightness", brightness);
        e.putInt("brtStep", brtStep);
        e.putBoolean("ghostingOn", ghostingOn);
        e.putBoolean("pixelSnapOn", pixelSnapOn);
        e.putBoolean("uart", NativeBridge.nativeGetUart());
        e.putInt("lang", lang);
        e.putInt("speed", speed);
        e.putBoolean("keepScreenOn", keepScreenOn);
        e.putInt("screenSizeStep", screenSizeStep);
        e.apply();
    }


    private String tr(String key) {
        // 0=en,1=ko,2=ja,3=es,4=zh,5=pt
        if (key.equals("settings")) return new String[]{"Settings","설정","設定","Ajustes","设置","Configurações"}[lang];
        if (key.equals("save")) return new String[]{"Save","저장","保存","Guardar","保存","Salvar"}[lang];
        if (key.equals("load")) return new String[]{"Load","불러오기","読込","Cargar","读取","Carregar"}[lang];
        if (key.equals("fast_forward")) return new String[]{"Fast forward","빨리감기","早送り","Avance rápido","快进","Avanço rápido"}[lang];
        if (key.equals("slow")) return new String[]{"Slow","느리게","スロー","Lento","慢速","Lento"}[lang];
        if (key.equals("speed")) return new String[]{"Speed","속도","速度","Velocidad","速度","Velocidade"}[lang];
        if (key.equals("rom")) return new String[]{"ROM select","ROM 선택","ROM選択","Seleccionar ROM","选择ROM","Selecionar ROM"}[lang];
        if (key.equals("volume")) return new String[]{"Volume","소리 크기","音量","Volumen","音量","Volume"}[lang];
        if (key.equals("brightness")) return new String[]{"Brightness","화면 밝기","明るさ","Brillo","亮度","Brilho"}[lang];
        if (key.equals("autosave")) return new String[]{"Auto-save","자동 저장","自動保存","Guardado auto","自动保存","Salvamento auto"}[lang];
        if (key.equals("backup_export")) return new String[]{"Backup export","백업 내보내기","バックアップ書出","Exportar copia","导出备份","Exportar backup"}[lang];
        if (key.equals("backup_import")) return new String[]{"Backup import","백업 가져오기","バックアップ読込","Importar copia","导入备份","Importar backup"}[lang];
        if (key.equals("update")) return new String[]{"Check update","업데이트 확인","更新確認","Buscar actualización","检查更新","Verificar atualização"}[lang];
        if (key.equals("background")) return new String[]{"Background","배경색","背景","Fondo","背景","Fundo"}[lang];
        if (key.equals("transparency")) return new String[]{"Screen transparency","화면 투명도","画面の透明度","Transparencia","屏幕透明度","Transparência"}[lang];
        if (key.equals("uart")) return new String[]{"UART","UART","UART","UART","UART","UART"}[lang];
        if (key.equals("uart_log")) return new String[]{"UART log","UART 로그","UARTログ","Registro UART","UART日志","Log UART"}[lang];
        if (key.equals("language")) return new String[]{"Language","언어","言語","Idioma","语言","Idioma"}[lang];
        if (key.equals("notification")) return new String[]{"Notification refresh","알림 새로고침","通知更新","Actualizar notificación","刷新通知","Atualizar notificação"}[lang];
        if (key.equals("close")) return new String[]{"Close","닫기","閉じる","Cerrar","关闭","Fechar"}[lang];
        if (key.equals("camera")) return new String[]{"Camera/Transparent","카메라/투명","カメラ/透明","Cámara/Transparente","相机/透明","Câmera/Transparente"}[lang];
        if (key.equals("custom_color")) return new String[]{"Custom color","커스텀 색상","カスタム色","Color personalizado","自定义颜色","Cor personalizada"}[lang];
        if (key.equals("saved")) return new String[]{"Saved","저장됨","保存しました","Guardado","已保存","Salvo"}[lang];
        if (key.equals("loaded")) return new String[]{"Loaded","불러옴","読み込みました","Cargado","已读取","Carregado"}[lang];
        if (key.equals("no_save")) return new String[]{"No save found","저장 없음","保存がありません","No hay guardado","没有存档","Sem salvamento"}[lang];
        if (key.equals("up_to_date")) return new String[]{"Up to date","최신 버전입니다","最新です","Actualizado","已是最新","Atualizado"}[lang];
        if (key.equals("update_avail")) return new String[]{"Update available","업데이트 있음","更新あり","Actualización disponible","有更新","Atualização disponível"}[lang];
        return key;
    }

    private void applyScreenSize() {
        if (imageView == null) return;
        float[] scales = new float[]{0.5f,0.75f,1.0f,1.25f,1.5f,2.0f};
        float sc = scales[Math.max(0, Math.min(screenSizeStep, scales.length-1))];
        imageView.setScaleX(sc);
        imageView.setScaleY(sc);
    }
    private String screenSizeLabel() {
        String[] labels = new String[]{"50%","75%","100%","125%","150%","200%"};
        return labels[Math.max(0, Math.min(screenSizeStep, labels.length-1))];
    }

    private void showColorPicker() {
        final String[] names = new String[]{
                "Black","#101010","#202020","#303030","White",
                "Dark Blue","#203040","#304060",
                "Dark Green","#204020","#305030",
                "Dark Red","#402020","#603030",
                "Purple","#402040","#303060",
                "Brown","#604020","#806040",
                "Teal","#204040","Pink","#604060",
                "Custom HEX..."
        };
        final String[] colors = new String[]{
                "#000000","#101010","#202020","#303030","#FFFFFF",
                "#102040","#203040","#304060",
                "#103010","#204020","#305030",
                "#401010","#402020","#603030",
                "#301030","#402040","#303060",
                "#503010","#604020","#806040",
                "#103030","#204040","#603050",
                null
        };
        new AlertDialog.Builder(this)
                .setTitle(tr("custom_color"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try {
                            if (colors[which] == null) {
                                showHexColorInput();
                                return;
                            }
                            customColor = Color.parseColor(colors[which]);
                            bgMode = 3; bgColor = customColor;
                            applyBackground(); savePrefs();
                            toast(tr("custom_color") + ": " + colors[which]);
                        } catch (Exception e) { toast("Color error"); }
                    }
                })
                .setNegativeButton(tr("close"), null)
                .show();
    }

    private void showHexColorInput() {
        final EditText input = new EditText(this);
        input.setHint("#RRGGBB");
        input.setText(String.format("#%06X", (0xFFFFFF & customColor)));
        new AlertDialog.Builder(this)
                .setTitle("HEX color")
                .setView(input)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            String v = input.getText().toString().trim();
                            if (!v.startsWith("#")) v = "#" + v;
                            customColor = Color.parseColor(v);
                            bgMode = 3; bgColor = customColor;
                            applyBackground(); savePrefs();
                            toast(tr("custom_color") + ": " + v);
                        } catch (Exception e) { toast("Bad color: " + e.getMessage()); }
                    }
                })
                .setNegativeButton(tr("close"), null)
                .show();
    }

    private void showTransparencyPicker() {
        final String[] names = new String[]{"100% (opaque)","90%","75%","60%","50%","40%","25%","15% (min)"};
        final float[] vals = new float[]{1.0f,0.9f,0.75f,0.6f,0.5f,0.4f,0.25f,0.15f};
        new AlertDialog.Builder(this)
                .setTitle(tr("transparency"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        try {
                            screenAlpha = vals[which];
                            if (screenAlpha < 0.15f) screenAlpha = 0.15f;
                            if (imageView != null) imageView.setAlpha(screenAlpha);
                            savePrefs();
                            toast(tr("transparency") + ": " + names[which]);
                        } catch (Exception e) { toast("Transparency error"); }
                    }
                })
                .setNegativeButton(tr("close"), null)
                .show();
    }
    private void showSettings() {
        final String[] items = new String[]{
                tr("save"),
                tr("load"),
                tr("speed") + ": " + speedLabel(),
                (paused ? "▶ Resume" : "⏸ Pause"),
                tr("rom"),
                tr("volume") + ": " + (volStep*25) + "%",
                tr("brightness") + ": " + (brtStep*25) + "%",
                tr("autosave") + ": " + (autoSaveMinutes==0?"OFF":(autoSaveMinutes+" min")),
                tr("backup_export"),
                tr("backup_import"),
                tr("update"),
                tr("language") + ": " + LANGS[lang],
                tr("background") + ": " + bgName(),
                tr("custom_color"),
                tr("transparency") + ": " + (int)(screenAlpha*100) + "%",
                "UART: " + (NativeBridge.nativeGetUart() ? "ON" : "OFF"),
                tr("uart_log"),
                "LCD ghosting: " + (ghostingOn?"ON":"OFF"),
                "Pixel snap: " + (pixelSnapOn?"ON":"OFF"),
                "Keep screen on: " + (keepScreenOn?"ON":"OFF"),
                "Screen size: " + screenSizeLabel(),
                tr("notification"),
                tr("close")
        };
        new AlertDialog.Builder(this)
                .setTitle(tr("settings") + " (v1.3.0)")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) { doSave(); }
                        else if (which == 1) { doLoadState(); }
                        else if (which == 2) { speed = (speed + 1) % 6; savePrefs(); toast(tr("speed") + ": " + speedLabel()); }
                        else if (which == 3) { paused = !paused; toast(paused?"Paused":"Resumed"); }
                        else if (which == 4) { pickRom(); }
                        else if (which == 5) {
                            volStep = (volStep + 1) % 5; volume = volStep / 4.0f;
                            if (audioTrack != null) { try { audioTrack.setStereoVolume(volume, volume); } catch (Exception ignored) {} }
                            savePrefs(); toast(tr("volume") + ": " + (volStep*25) + "%");
                        }
                        else if (which == 6) {
                            brtStep++; if (brtStep > 4) brtStep = 1; brightness = brtStep / 4.0f;
                            imageView.setAlpha(brightness); savePrefs(); toast(tr("brightness") + ": " + (brtStep*25) + "%");
                        }
                        else if (which == 7) {
                            int[] opts = new int[]{0,1,2,5,10,15,30};
                            int idx = 0; for(int i=0;i<opts.length;i++) if(opts[i]==autoSaveMinutes){idx=i;break;}
                            autoSaveMinutes = opts[(idx+1)%opts.length]; savePrefs();
                            toast(tr("autosave") + ": " + (autoSaveMinutes==0?"OFF":(autoSaveMinutes+" min")));
                        }
                        else if (which == 8) { exportBackup(); }
                        else if (which == 9) { importBackup(); }
                        else if (which == 10) { checkForUpdate(true); }
                        else if (which == 11) {
                            lang = (lang + 1) % LANGS.length; savePrefs();
                            toast(tr("language") + ": " + LANGS[lang]);
                        }
                        else if (which == 12) {
                            bgMode = (bgMode + 1) % 5;
                            if (bgMode == 0) bgColor = Color.BLACK;
                            else if (bgMode == 1) bgColor = Color.parseColor("#202020");
                            else if (bgMode == 2) bgColor = Color.WHITE;
                            else if (bgMode == 3) bgColor = customColor;
                            applyBackground(); savePrefs(); toast(tr("background") + ": " + bgName());
                        }
                        else if (which == 13) {
                            showColorPicker();
                        }
                        else if (which == 14) {
                            showTransparencyPicker();
                        }
                        else if (which == 15) { boolean on = !NativeBridge.nativeGetUart(); NativeBridge.nativeSetUart(on); savePrefs(); toast("UART " + (on?"ON":"OFF")); }
                        else if (which == 16) {
                            String log = NativeBridge.nativeGetUartLog();
                            if (log == null || log.length() == 0) log = "(no uart log yet)";
                            final String flog = log;
                            new AlertDialog.Builder(MainActivity.this).setTitle("UART log").setMessage(flog.length()>4000?flog.substring(flog.length()-4000):flog)
                                .setPositiveButton(tr("close"), null)
                                .setNegativeButton("Clear", new DialogInterface.OnClickListener(){ public void onClick(DialogInterface d,int w){ NativeBridge.nativeClearUartLog(); } }).show();
                        }
                        else if (which == 17) { ghostingOn = !ghostingOn; NativeBridge.nativeSetOption("lcd_ghosting", ghostingOn?50:0); savePrefs(); toast("LCD ghosting " + (ghostingOn?"ON":"OFF")); }
                        else if (which == 18) { pixelSnapOn = !pixelSnapOn; NativeBridge.nativeSetOption("pixel_snap", pixelSnapOn?1:0); savePrefs(); toast("Pixel snap " + (pixelSnapOn?"ON":"OFF")); }
                        else if (which == 19) { keepScreenOn=!keepScreenOn; if(keepScreenOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); savePrefs(); toast("Keep screen on: " + (keepScreenOn?"ON":"OFF")); }
                        else if (which == 20) { screenSizeStep = (screenSizeStep + 1) % 6; applyScreenSize(); savePrefs(); toast("Screen size: " + screenSizeLabel()); }
                        else if (which == 21) { showStartupNotification(); toast(tr("notification")); }
                    }
                })
                .setNegativeButton(tr("close"), null)
                .show();
    }
    private void exportBackup() {
        try {
            // make sure latest saved
            NativeBridge.nativeSaveState(statePath());
            NativeBridge.nativeSaveRam(ramPath());
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, "tama-backup.zip");
            startActivityForResult(i, 2003);
        } catch (Exception e) { toast("Backup export failed: " + e.getMessage()); }
    }

    private void importBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            startActivityForResult(i, 2004);
        } catch (Exception e) { toast("Backup import failed: " + e.getMessage()); }
    }

    private void doExportBackupToUri(Uri uri) {
        try {
            File state = new File(statePath());
            File ram = new File(ramPath());
            java.io.OutputStream os = getContentResolver().openOutputStream(uri);
            ZipOutputStream zos = new ZipOutputStream(os);
            writeZipFile(zos, state, "save.state");
            writeZipFile(zos, ram, "save.ram");
            // also include any .pdzsav files in files dir
            File[] kids = getFilesDir().listFiles();
            if (kids != null) {
                for (File f : kids) {
                    String n = f.getName();
                    if (n.endsWith(".pdzsav") || n.endsWith(".sav") || n.endsWith(".state")) {
                        writeZipFile(zos, f, "files/" + n);
                    }
                }
            }
            zos.close(); os.close();
            toast("Backup exported");
        } catch (Exception e) { toast("Export failed: " + e.getMessage()); }
    }

    private void writeZipFile(ZipOutputStream zos, File f, String name) throws Exception {
        if (f == null || !f.exists()) return;
        zos.putNextEntry(new ZipEntry(name));
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[8192]; int n;
        while ((n=fis.read(buf))>0) zos.write(buf,0,n);
        fis.close(); zos.closeEntry();
    }

    private void doImportBackupFromUri(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            ZipInputStream zis = new ZipInputStream(in);
            ZipEntry e; int count=0;
            byte[] buf = new byte[8192];
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                File out = null;
                if (name.equals("save.state")) out = new File(statePath());
                else if (name.equals("save.ram")) out = new File(ramPath());
                else if (name.startsWith("files/")) {
                    String fn = name.substring("files/".length());
                    if (fn.length()>0 && !fn.contains("/") && !fn.contains("\\")) out = new File(getFilesDir(), fn);
                }
                if (out != null) {
                    FileOutputStream fos = new FileOutputStream(out);
                    int n; while ((n=zis.read(buf))>0) fos.write(buf,0,n);
                    fos.close(); count++;
                }
                zis.closeEntry();
            }
            zis.close(); in.close();
            // try load
            boolean ok = NativeBridge.nativeLoadState(statePath());
            boolean ok2 = NativeBridge.nativeLoadRam(ramPath());
            toast("Backup imported (" + count + " files) " + ((ok||ok2)?"& loaded":""));
        } catch (Exception ex) { toast("Import failed: " + ex.getMessage()); }
    }

    private void checkForUpdate(final boolean manual) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    URL url = new URL("https://api.github.com/repos/2yoonkikiki-art/tama-pocket-neon-apk/releases/latest");
                    HttpURLConnection c = (HttpURLConnection) url.openConnection();
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    c.setRequestProperty("User-Agent", "TamaPocket");
                    c.setConnectTimeout(5000); c.setReadTimeout(5000);
                    int code = c.getResponseCode();
                    if (code != 200) { if (manual) toast("Update check failed: HTTP " + code); return; }
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream()));
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close(); c.disconnect();
                    String body = sb.toString();
                    String tag = extractJsonValue(body, "tag_name");
                    String html = extractJsonValue(body, "html_url");
                    if (tag == null) { if (manual) toast("No release info"); return; }
                    final String ftag = tag;
                    final String furl = (html != null ? html : "https://github.com/2yoonkikiki-art/tama-pocket-neon-apk/releases/latest");
                    if (!tag.equals("v" + VERSION) && !tag.equals(VERSION)) {
                        ui.post(new Runnable(){ public void run(){
                            new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Update available")
                                .setMessage("Current: v" + VERSION + "\nLatest: " + ftag + "\n\nOpen download page?")
                                .setPositiveButton("Open", new DialogInterface.OnClickListener(){ public void onClick(DialogInterface d,int w){
                                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(furl))); } catch(Exception ignored) {}
                                }})
                                .setNegativeButton("Later", null).show();
                        }});
                    } else if (manual) {
                        toast("Up to date (" + tag + ")");
                    }
                } catch (Exception e) {
                    if (manual) toast("Update check failed: " + e.getMessage());
                }
            }
        }).start();
    }

    private String extractJsonValue(String json, String key) {
        String needle = "\"" + key + "\"";
        int i = json.indexOf(needle);
        if (i < 0) return null;
        int colon = json.indexOf(':', i + needle.length());
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) return null;
        return json.substring(q1 + 1, q2);
    }
    private String bgName() {
        if (bgMode == 0) return "Black";
        if (bgMode == 1) return "Dark gray";
        if (bgMode == 2) return "White";
        if (bgMode == 3) return "Custom color";
        return "Camera/Transparent";
    }
    private void toast(final String msg) {
        ui.post(new Runnable(){ public void run(){ Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); status.setText(msg); } });
    }

    @Override protected void onResume() {
        super.onResume();
        if (bgMode == 4) startCameraBg();
        try { if (audioTrack != null) audioTrack.play(); } catch (Exception ignored) {}
        if (running && (loopThread == null || !loopThread.isAlive())) startLoop();
    }

    @Override protected void onPause() {
        super.onPause();
        NativeBridge.nativeSaveState(statePath());
        NativeBridge.nativeSaveRam(ramPath());
        savePrefs();
        try { if (audioTrack != null) audioTrack.pause(); } catch (Exception ignored) {}
        stopCameraBg();
    }
    @Override protected void onDestroy() {
        running = false;
        try { if (loopThread != null) { loopThread.join(1000); } } catch (Exception ignored) {}
        loopThread = null;
        NativeBridge.nativeSaveState(statePath());
        NativeBridge.nativeSaveRam(ramPath());
        try { if (audioTrack != null) { audioTrack.pause(); audioTrack.flush(); audioTrack.release(); } } catch (Exception ignored) {}
        audioTrack = null;
        stopCameraBg();
        try { NotificationManager nm = (NotificationManager)getSystemService(NOTIFICATION_SERVICE); if (nm!=null) nm.cancel(1); } catch(Exception ignored) {}
        NativeBridge.nativeClose();
        super.onDestroy();
    }
}
