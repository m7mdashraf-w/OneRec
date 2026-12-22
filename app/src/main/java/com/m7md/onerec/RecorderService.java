package com.m7md.onerec;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

import java.io.File;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * Records the screen with MediaCodec (H.264 video + AAC audio) into a single MP4
 * that is published to the Gallery under Movies/OneRec.
 *
 * Pause and the microphone switch are done here rather than with MediaRecorder,
 * because MediaRecorder cannot change its audio source while recording.
 */
public class RecorderService extends Service {

    public static final String ACTION_START = "com.m7md.onerec.action.START";
    public static final String ACTION_STOP = "com.m7md.onerec.action.STOP";
    public static final String ACTION_TOGGLE_PAUSE = "com.m7md.onerec.action.TOGGLE_PAUSE";
    public static final String ACTION_TOGGLE_MIC = "com.m7md.onerec.action.TOGGLE_MIC";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";

    private static final String TAG = "OneRec";
    private static final String CHANNEL = "recording";
    private static final int NOTIF_ID = 41;

    private static volatile boolean running;
    private static volatile boolean paused;
    private static volatile boolean muted;

    public static boolean isRecording() { return running; }
    public static boolean isPaused() { return paused; }
    public static boolean isMuted() { return muted; }

    private MediaProjection projection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay display;
    private MediaCodec venc;
    private MediaCodec aenc;
    private Surface inputSurface;
    private MediaMuxer muxer;
    private AudioRecord audioRecord;
    private ParcelFileDescriptor outPfd;
    private Uri outUri;

    private MediaFormat vFormat;
    private MediaFormat aFormat;
    private int vTrack = -1;
    private int aTrack = -1;
    private boolean muxStarted;
    private boolean audioEnabled;
    private final Object muxLock = new Object();
    private final ArrayDeque<Sample> pending = new ArrayDeque<>();

    private volatile boolean stopping;
    private volatile long pausedSinceNs;
    private volatile long pausedTotalUs;
    private long firstVideoPts = -1;
    private long audioFrames;
    private long startedAtMs;

    private Thread videoThread;
    private Thread audioThread;
    private OverlayPanel panel;
    private PenOverlay pen;
    private final Handler main = new Handler(Looper.getMainLooper());

    private static class Sample {
        int channel; // 0 = video, 1 = audio
        byte[] data;
        long ptsUs;
        int flags;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            startRecording(intent);
        } else if (ACTION_STOP.equals(action)) {
            stopRecording();
        } else if (ACTION_TOGGLE_PAUSE.equals(action)) {
            togglePause();
        } else if (ACTION_TOGGLE_MIC.equals(action)) {
            toggleMic();
        }
        return START_NOT_STICKY;
    }

    private void startRecording(Intent intent) {
        if (running) {
            return;
        }
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultData == null) {
            stopSelf();
            return;
        }
        try {
            startForegroundInternal();
            MediaProjectionManager mgr = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mgr.getMediaProjection(resultCode, resultData);
            if (projection == null) {
                throw new IllegalStateException("projection is null");
            }
            projectionCallback = new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    main.post(new Runnable() {
                        @Override public void run() { stopRecording(); }
                    });
                }
            };
            projection.registerCallback(projectionCallback, main);

            DisplayMetrics m = metrics();
            int w = even(m.widthPixels);
            int h = even(m.heightPixels);
            if (w > 1080) {
                h = even((int) ((long) h * 1080 / w));
                w = 1080;
            }
            int dpi = m.densityDpi;

            muted = false;
            paused = false;
            stopping = false;
            pausedTotalUs = 0;
            pausedSinceNs = 0;
            firstVideoPts = -1;
            audioFrames = 0;
            muxStarted = false;
            vFormat = null;
            aFormat = null;
            vTrack = -1;
            aTrack = -1;
            pending.clear();

            openOutput();

            audioEnabled = hasMic();
            prepareVideo(w, h, dpi);
            if (audioEnabled) {
                prepareAudio();
            }
            muxer = new MediaMuxer(outPfd.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            display = projection.createVirtualDisplay("OneRec", w, h, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, inputSurface, null, null);

            startedAtMs = SystemClock.elapsedRealtime();
            running = true;
            startThreads();
            showPanel();
            updateNotification();
            broadcastState();
            Log.i(TAG, "recording started " + w + "x" + h + " audio=" + audioEnabled);
        } catch (Throwable t) {
            Log.e(TAG, "start failed", t);
            Toast.text(this, "Could not start: " + t.getMessage());
            cleanup();
            stopSelf();
        }
    }

    private void startForegroundInternal() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(paused ? "Recording paused" : "Recording screen")
                .setContentText(muted ? "Microphone off" : "Microphone on")
                .setOngoing(true)
                .setContentIntent(pi);
        Intent stop = new Intent(this, RecorderService.class).setAction(ACTION_STOP);
        b.addAction(new Notification.Action.Builder(null, "Stop and save",
                PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)).build());
        return b.build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            nm.notify(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) {
        }
    }

    private void prepareVideo(int w, int h, int dpi) {
        int[][] tries = new int[][]{{w, h}, {720, even((int) ((long) h * 720 / w))}, {480, even((int) ((long) h * 480 / w))}};
        Throwable last = null;
        for (int[] size : tries) {
            try {
                MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size[0], size[1]);
                f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                f.setInteger(MediaFormat.KEY_BIT_RATE, 8000000);
                f.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
                f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
                venc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
                venc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                inputSurface = venc.createInputSurface();
                venc.start();
                return;
            } catch (Throwable t) {
                last = t;
                Log.w(TAG, "video size " + size[0] + "x" + size[1] + " failed", t);
                try { if (venc != null) { venc.release(); } } catch (Throwable ignored) { }
                venc = null;
                inputSurface = null;
            }
        }
        throw new IllegalStateException("no usable video encoder: " + (last == null ? "" : last.getMessage()));
    }

    private void prepareAudio() throws Exception {
        int rate = 44100;
        int minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        audioRecord = new AudioRecord(MediaRecorder.AudioSource.MIC, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf * 2, rate));
        if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
            audioRecord = null;
            return;
        }
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        aenc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        aenc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        aenc.start();
        audioRecord.startRecording();
    }

    private void openOutput() throws Exception {
        String name = "OneRec_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4";
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        cv.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/OneRec");
        cv.put(MediaStore.Video.Media.IS_PENDING, 1);
        outUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
        if (outUri == null) {
            throw new IllegalStateException("MediaStore refused the file");
        }
        outPfd = getContentResolver().openFileDescriptor(outUri, "rw");
        if (outPfd == null) {
            throw new IllegalStateException("could not open the output file");
        }
    }

    private void startThreads() {
        videoThread = new Thread(new Runnable() { @Override public void run() { videoLoop(); } }, "onerec-video");
        videoThread.start();
        if (audioEnabled) {
            audioThread = new Thread(new Runnable() { @Override public void run() { audioLoop(); } }, "onerec-audio");
            audioThread.start();
        }
    }

    private void videoLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean eos = false;
        while (true) {
            int idx;
            try {
                idx = venc.dequeueOutputBuffer(info, 10000);
            } catch (Throwable t) {
                Log.w(TAG, "video dequeue failed", t);
                break;
            }
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                vFormat = venc.getOutputFormat();
                tryStartMuxer();
            } else if (idx >= 0) {
                ByteBuffer buf = venc.getOutputBuffer(idx);
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (info.size > 0 && buf != null) {
                    long pts = info.presentationTimeUs;
                    if (firstVideoPts < 0) {
                        firstVideoPts = pts;
                    }
                    long norm = pts - firstVideoPts - pausedTotalUs;
                    if (norm < 0) {
                        norm = 0;
                    }
                    submit(0, buf, info, norm);
                }
                venc.releaseOutputBuffer(idx, false);
                if (end) {
                    eos = true;
                    break;
                }
            }
            if (stopping && !eos && idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                // encoder has drained; nudge it once more and give up if nothing comes
                break;
            }
        }
        Log.i(TAG, "video loop end");
    }

    private void audioLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] pcm = new byte[4096];
        boolean eosQueued = false;
        boolean done = false;
        while (!done) {
            if (!stopping) {
                int n;
                try {
                    n = audioRecord.read(pcm, 0, pcm.length);
                } catch (Throwable t) {
                    n = -1;
                }
                if (n > 0) {
                    if (muted) {
                        for (int i = 0; i < n; i++) {
                            pcm[i] = 0;
                        }
                    }
                    int idx = aenc.dequeueInputBuffer(10000);
                    if (idx >= 0) {
                        ByteBuffer ib = aenc.getInputBuffer(idx);
                        ib.clear();
                        ib.put(pcm, 0, n);
                        aenc.queueInputBuffer(idx, 0, n, audioFrames * 1000000L / 44100, 0);
                        audioFrames += n / 2;
                    }
                }
            } else if (!eosQueued) {
                int idx = aenc.dequeueInputBuffer(10000);
                if (idx >= 0) {
                    aenc.queueInputBuffer(idx, 0, 0, audioFrames * 1000000L / 44100,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    eosQueued = true;
                }
            }
            while (true) {
                int oi;
                try {
                    oi = aenc.dequeueOutputBuffer(info, 0);
                } catch (Throwable t) {
                    done = true;
                    break;
                }
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    aFormat = aenc.getOutputFormat();
                    tryStartMuxer();
                } else if (oi >= 0) {
                    ByteBuffer ob = aenc.getOutputBuffer(oi);
                    boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 && ob != null) {
                        long pts = info.presentationTimeUs - pausedTotalUs;
                        if (pts < 0) {
                            pts = 0;
                        }
                        submit(1, ob, info, pts);
                    }
                    aenc.releaseOutputBuffer(oi, false);
                    if (end) {
                        done = true;
                        break;
                    }
                } else {
                    break;
                }
            }
            if (stopping && eosQueued && !done) {
                // nothing more will come
                try {
                    Thread.sleep(5);
                } catch (InterruptedException ignored) {
                }
            }
        }
        Log.i(TAG, "audio loop end");
    }

    private void submit(int channel, ByteBuffer buf, MediaCodec.BufferInfo info, long ptsUs) {
        if (paused && !stopping) {
            return;
        }
        byte[] data = new byte[info.size];
        buf.position(info.offset);
        buf.limit(info.offset + info.size);
        buf.get(data);
        synchronized (muxLock) {
            if (muxStarted) {
                writeSample(channel, data, ptsUs, info.flags);
            } else if (pending.size() < 400) {
                Sample s = new Sample();
                s.channel = channel;
                s.data = data;
                s.ptsUs = ptsUs;
                s.flags = info.flags;
                pending.add(s);
            }
        }
    }

    private void writeSample(int channel, byte[] data, long ptsUs, int flags) {
        int track = channel == 0 ? vTrack : aTrack;
        if (track < 0) {
            return;
        }
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        bi.set(0, data.length, ptsUs, flags);
        try {
            muxer.writeSampleData(track, ByteBuffer.wrap(data), bi);
        } catch (Throwable t) {
            Log.w(TAG, "write failed", t);
        }
    }

    private void tryStartMuxer() {
        synchronized (muxLock) {
            if (muxStarted || muxer == null) {
                return;
            }
            if (vFormat == null) {
                return;
            }
            if (audioEnabled && aFormat == null) {
                return;
            }
            try {
                vTrack = muxer.addTrack(vFormat);
                if (audioEnabled && aFormat != null) {
                    aTrack = muxer.addTrack(aFormat);
                }
                muxer.start();
                muxStarted = true;
                while (!pending.isEmpty()) {
                    Sample s = pending.poll();
                    writeSample(s.channel, s.data, s.ptsUs, s.flags);
                }
                Log.i(TAG, "muxer started tracks v=" + vTrack + " a=" + aTrack);
            } catch (Throwable t) {
                Log.e(TAG, "muxer start failed", t);
            }
        }
    }

    public void togglePause() {
        if (!running || stopping) {
            return;
        }
        if (paused) {
            paused = false;
            pausedTotalUs += (SystemClock.elapsedRealtimeNanos() - pausedSinceNs) / 1000;
            if (panel != null) {
                panel.setPaused(false);
            }
            updateNotification();
        } else {
            paused = true;
            pausedSinceNs = SystemClock.elapsedRealtimeNanos();
            if (panel != null) {
                panel.setPaused(true);
            }
            updateNotification();
        }
        broadcastState();
    }

    public void toggleMic() {
        if (!running || stopping || !audioEnabled) {
            return;
        }
        muted = !muted;
        if (panel != null) {
            panel.setMuted(muted);
        }
        updateNotification();
        broadcastState();
    }

    public void stopRecording() {
        if (!running || stopping) {
            return;
        }
        stopping = true;
        paused = false;
        try {
            if (display != null) {
                display.release();
                display = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (venc != null) {
                venc.signalEndOfInputStream();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (audioRecord != null) {
                audioRecord.stop();
            }
        } catch (Throwable ignored) {
        }
        new Thread(new Runnable() {
            @Override public void run() {
                joinQuietly(videoThread, 4000);
                joinQuietly(audioThread, 4000);
                cleanup();
                main.post(new Runnable() {
                    @Override public void run() {
                        Toast.text(RecorderService.this, "Saved to Gallery, Movies/OneRec");
                        broadcastState();
                        stopSelf();
                    }
                });
            }
        }, "onerec-finish").start();
        if (panel != null) {
            panel.hide();
            panel = null;
        }
        if (pen != null) {
            pen.remove();
            pen = null;
        }
        running = false;
    }

    private static void joinQuietly(Thread t, long ms) {
        if (t == null) {
            return;
        }
        try {
            t.join(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private void cleanup() {
        running = false;
        try {
            if (venc != null) {
                venc.stop();
                venc.release();
            }
        } catch (Throwable ignored) {
        }
        venc = null;
        try {
            if (aenc != null) {
                aenc.stop();
                aenc.release();
            }
        } catch (Throwable ignored) {
        }
        aenc = null;
        try {
            if (audioRecord != null) {
                audioRecord.release();
            }
        } catch (Throwable ignored) {
        }
        audioRecord = null;
        try {
            if (inputSurface != null) {
                inputSurface.release();
            }
        } catch (Throwable ignored) {
        }
        inputSurface = null;
        synchronized (muxLock) {
            try {
                if (muxer != null && muxStarted) {
                    muxer.stop();
                }
            } catch (Throwable t) {
                Log.w(TAG, "muxer stop failed", t);
            }
            try {
                if (muxer != null) {
                    muxer.release();
                }
            } catch (Throwable ignored) {
            }
            muxer = null;
            muxStarted = false;
        }
        try {
            if (outPfd != null) {
                outPfd.close();
            }
        } catch (Throwable ignored) {
        }
        outPfd = null;
        if (outUri != null) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(outUri, cv, null, null);
                Log.i(TAG, "saved " + outUri);
            } catch (Throwable t) {
                Log.w(TAG, "finalise failed", t);
            }
            outUri = null;
        }
        try {
            if (projection != null) {
                if (projectionCallback != null) {
                    projection.unregisterCallback(projectionCallback);
                }
                projection.stop();
            }
        } catch (Throwable ignored) {
        }
        projection = null;
        projectionCallback = null;
        stopForeground(true);
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(NOTIF_ID);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        if (running) {
            stopping = true;
            cleanup();
        }
        super.onDestroy();
    }

    private void showPanel() {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) {
            Toast.text(this, "Allow \"Display over other apps\" to get the on-screen buttons");
            return;
        }
        try {
            pen = new PenOverlay(this);
            pen.add();
            panel = new OverlayPanel(this, new OverlayPanel.Listener() {
                @Override public void onStop() { stopRecording(); }
                @Override public void onTogglePause() { togglePause(); }
                @Override public void onToggleMic() { toggleMic(); }
                @Override public void onTogglePen() {
                    if (pen != null) {
                        pen.toggle();
                        if (panel != null) {
                            panel.setDrawing(pen.isDrawing());
                        }
                    }
                }
                @Override public void onPenOptions() {
                    if (pen != null) {
                        pen.showOptions();
                    }
                }
            }, audioEnabled);
            panel.show();
        } catch (Throwable t) {
            Log.w(TAG, "panel failed", t);
        }
    }

    private void broadcastState() {
        sendBroadcast(new Intent(MainActivity.ACTION_STATE).setPackage(getPackageName()));
    }

    private DisplayMetrics metrics() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics m = new DisplayMetrics();
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect b = wm.getMaximumWindowMetrics().getBounds();
            m.widthPixels = b.width();
            m.heightPixels = b.height();
            m.densityDpi = getResources().getDisplayMetrics().densityDpi;
        } else {
            wm.getDefaultDisplay().getRealMetrics(m);
        }
        return m;
    }

    private static int even(int v) {
        return (v / 2) * 2;
    }

    private boolean hasMic() {
        return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Tiny toast helper so the service code stays readable. */
    static class Toast {
        static void text(Context c, String msg) {
            try {
                android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        }
    }
}
