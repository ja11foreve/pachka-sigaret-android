package app.breath;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BreathService extends Service {
    private static final String TAG = "BreathService";
    public static final String ACTION_SYNC = "app.breath.action.SYNC";
    public static final String ACTION_STOP_ALL = "app.breath.action.STOP_ALL";
    public static final String ACTION_MUSIC_NEXT = "app.breath.action.MUSIC_NEXT";
    public static final String ACTION_MUSIC_PREV = "app.breath.action.MUSIC_PREV";
    public static final String ACTION_MUSIC_TOGGLE = "app.breath.action.MUSIC_TOGGLE";
    public static final String ACTION_MUSIC_SEEK = "app.breath.action.MUSIC_SEEK";
    public static final String ACTION_SMOKE_READY = "app.breath.action.SMOKE_READY";
    public static final String ACTION_SMOKE_FINISH = "app.breath.action.SMOKE_FINISH";
    public static final String ACTION_SMOKE_EXTRA = "app.breath.action.SMOKE_EXTRA";
    private static final long SMOKE_EXTRA_ADD_MS = 25L * 60L * 1000L;
    private static final String EXTRA_MS = "ms";
    private static final String CHANNEL_ID = "breath_playback";
    private static final int NOTIF_ID = 41;

    public static final int MODE_FREE = 0;
    public static final int MODE_SMOKE = 1;
    public static final int SMOKE_IDLE = 0;
    public static final int SMOKE_COUNTDOWN = 1;
    public static final int SMOKE_RUNNING = 2;
    public static final int SMOKE_COOLDOWN = 3;
    private static final long SMOKE_COUNTDOWN_MS = 5000L;
    private static final long SMOKE_COOLDOWN_MS = 60L * 60L * 1000L;

    public static final class TrackState {
        public volatile boolean active;
        public volatile boolean playing;
        public volatile boolean paused;
        public volatile int index = -1;
        public volatile int positionMs;
        public volatile int durationMs;
        public volatile String title = "";
    }

    private static final TrackState STATE = new TrackState();

    public static TrackState getState() {
        return STATE;
    }

    private SharedPreferences prefs;
    private BreathEngine synth;
    private int currentStyle = -1;
    private int currentIn = -1;
    private int currentHold = -1;
    private int currentOut = -1;
    private int currentPause = -1;
    private long gapRestartOffsetMs = 0L;
    private int synthGen = 0;
    private MediaPlayer player;
    private boolean playerReady = false;
    private int playerIndex = -1;
    private List<String> currentTracks = Collections.emptyList();
    private PowerManager.WakeLock wakeLock;
    private boolean foregroundStarted = false;
    private String lastNotifSig = "";

    private final Handler main = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            tick();
            main.postDelayed(this, 250);
        }
    };

    private static boolean isIgnoredKey(String key) {
        return Prefs.BREATH_STARTED.equals(key)
                || Prefs.ASKED_NOTIF.equals(key)
                || Prefs.MUSIC_PAUSED.equals(key)
                || Prefs.REPEAT_ONE.equals(key)
                || Prefs.SMOKE_STATE.equals(key)
                || Prefs.SMOKE_COUNTDOWN_UNTIL.equals(key)
                || Prefs.SMOKE_COOLDOWN_UNTIL.equals(key)
                || Prefs.SMOKE_CYCLES_DONE.equals(key)
                || Prefs.SMOKE_COUNT_TODAY.equals(key)
                || Prefs.SMOKE_COUNT_DATE.equals(key)
                || Prefs.FREE_CYCLES_TODAY.equals(key)
                || Prefs.FREE_CYCLES_DATE.equals(key)
                || Prefs.FREE_SESSION_STARTED.equals(key)
                || Prefs.FREE_SESSION_CYCLES.equals(key);
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            (sp, key) -> {
                if (isIgnoredKey(key)) return;
                if (foregroundStarted) {
                    applyState();
                    updateNotification();
                }
            };

    private boolean isSmokeActive() {
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) return false;
        int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
        return st == SMOKE_COUNTDOWN || st == SMOKE_RUNNING;
    }

    public static void sync(Context context) {
        SharedPreferences p = Prefs.get(context);
        int smokeState = p.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
        boolean smokeActive = smokeState == SMOKE_COUNTDOWN || smokeState == SMOKE_RUNNING;
        boolean active = p.getBoolean(Prefs.BREATH_ON, false)
                || p.getBoolean(Prefs.MUSIC_ON, false) || smokeActive;
        Intent i = new Intent(context, BreathService.class).setAction(ACTION_SYNC);
        if (active) {
            ContextCompat.startForegroundService(context, i);
        } else {
            context.stopService(i);
        }
    }

    public static void control(Context context, String action, long extraMs) {
        if (!Prefs.get(context).getBoolean(Prefs.MUSIC_ON, false)) return;
        Intent i = new Intent(context, BreathService.class).setAction(action);
        if (extraMs >= 0) i.putExtra(EXTRA_MS, extraMs);
        try {
            context.startService(i);
        } catch (Exception e) {
            Log.w(TAG, "control failed: " + e);
        }
    }

    public static void smoke(Context context, String action) {
        Intent i = new Intent(context, BreathService.class).setAction(action);
        try {
            ContextCompat.startForegroundService(context, i);
        } catch (Exception e) {
            Log.w(TAG, "smoke control failed: " + e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = Prefs.get(this);
        createChannel();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "breath:playback");
            wakeLock.setReferenceCounted(false);
        }
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        main.postDelayed(ticker, 250);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_SYNC;

        if (ACTION_STOP_ALL.equals(action)) {
            if (prefs.getInt(Prefs.MODE, MODE_FREE) == MODE_SMOKE) {
                int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
                if (st == SMOKE_COUNTDOWN || st == SMOKE_RUNNING) {
                    int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                    resolveSmoke(done >= Prefs.smokeMin(prefs));
                }
            }
            prefs.edit()
                    .putBoolean(Prefs.BREATH_ON, false)
                    .putBoolean(Prefs.MUSIC_ON, false)
                    .putBoolean(Prefs.MUSIC_PAUSED, false)
                    .apply();
            Log.i(TAG, "stop all");
            stopAll();
            return START_NOT_STICKY;
        }

        if (ACTION_SMOKE_READY.equals(action) || ACTION_SMOKE_FINISH.equals(action)
                || ACTION_SMOKE_EXTRA.equals(action)) {
            startForegroundCompat(buildNotification(notifTitleText()));
            if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
            if (ACTION_SMOKE_READY.equals(action)) {
                smokeReady();
            } else if (ACTION_SMOKE_EXTRA.equals(action)) {
                smokeExtra();
            } else {
                smokeFinish();
            }
            updateNotification();
            if (!isSmokeActive()
                    && !prefs.getBoolean(Prefs.BREATH_ON, false)
                    && !prefs.getBoolean(Prefs.MUSIC_ON, false)) {
                stopAll();
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }

        if (ACTION_MUSIC_TOGGLE.equals(action) || ACTION_MUSIC_NEXT.equals(action)
                || ACTION_MUSIC_PREV.equals(action) || ACTION_MUSIC_SEEK.equals(action)) {
            if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) {
                return START_STICKY;
            }
            if (!foregroundStarted) {
                startForegroundCompat(buildNotification(notifTitleText()));
            }
            if (ACTION_MUSIC_TOGGLE.equals(action)) {
                musicToggle();
            } else if (ACTION_MUSIC_NEXT.equals(action)) {
                musicNext();
            } else if (ACTION_MUSIC_PREV.equals(action)) {
                musicPrev();
            } else {
                musicSeek(intent != null ? intent.getLongExtra(EXTRA_MS, -1) : -1);
            }
            updateNotification();
            return START_STICKY;
        }

        // SYNC
        startForegroundCompat(buildNotification(notifTitleText()));

        // service/process was re-created in the middle of a smoker session:
        // settle it by the stored progress (>= 15 cycles counts as smoked)
        if (prefs.getInt(Prefs.MODE, MODE_FREE) == MODE_SMOKE
                && prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE) == SMOKE_RUNNING
                && prefs.getBoolean(Prefs.BREATH_ON, false)
                && synth == null) {
            int stored = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
            resolveSmoke(stored >= Prefs.smokeMin(prefs));
        }

        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) {
            int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
            if (st == SMOKE_COUNTDOWN || st == SMOKE_RUNNING) {
                int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                resolveSmoke(done >= Prefs.smokeMin(prefs));
            }
        }

        if (!isSmokeActive()
                && !prefs.getBoolean(Prefs.BREATH_ON, false)
                && !prefs.getBoolean(Prefs.MUSIC_ON, false)) {
            stopAll();
            return START_NOT_STICKY;
        }

        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire();
        }
        applyState();
        updateNotification();
        return START_STICKY;
    }

    private int audioLatencyMs() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                String v = am.getProperty("android.media.property.OUTPUT_LATENCY");
                if (v != null) {
                    int ms = Integer.parseInt(v.trim());
                    if (ms > 0) return ms;
                }
            }
        } catch (Exception ignored) {
        }
        return 50;
    }

    private BreathSynth.Samples surfSamples;
    private BreathSynth.Samples forestSamples;

    private BreathSynth.Samples samples(int soundStyle) {
        if (soundStyle == 2) {
            if (forestSamples == null) forestSamples = BreathSynth.Samples.forest(getAssets());
            return forestSamples;
        }
        if (surfSamples == null) surfSamples = BreathSynth.Samples.surf(getAssets());
        return surfSamples;
    }

    private void applyState() {
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) {
            int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
            if (st == SMOKE_COUNTDOWN || st == SMOKE_RUNNING) {
                int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                resolveSmoke(done >= Prefs.smokeMin(prefs));
                return;
            }
        }

        boolean breathOn = prefs.getBoolean(Prefs.BREATH_ON, false);
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        float breathVol = prefs.getFloat(Prefs.BREATH_VOL, Prefs.DEFAULT_BREATH_VOL);
        float musicVol = prefs.getFloat(Prefs.MUSIC_VOL, Prefs.DEFAULT_MUSIC_VOL);
        int smokeMode = prefs.getInt(Prefs.MODE, MODE_FREE);

        int[] rhythm = Rhythms.activeRhythm(prefs);
        final int inSec = rhythm[0];
        final int holdSec = rhythm[1];
        final int outSec = rhythm[2];
        final int pauseSec = rhythm[3];

        int soundStyle = prefs.getInt(Prefs.SOUND_STYLE, 0);
        boolean styleChanged = soundStyle != currentStyle && smokeMode != MODE_SMOKE;
        boolean rhythmChanged = inSec != currentIn || holdSec != currentHold
                || outSec != currentOut || pauseSec != currentPause;
        if (synth != null && (styleChanged || rhythmChanged)) {
            if (rhythmChanged && smokeMode == MODE_SMOKE
                    && prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE) == SMOKE_RUNNING) {
                int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                gapRestartOffsetMs = (long) done * (inSec + holdSec + outSec + pauseSec) * 1000L;
            } else {
                gapRestartOffsetMs = 0L;
            }
            if (rhythmChanged) {
                Log.i(TAG, "rhythm=" + inSec + "-" + holdSec + "-" + outSec + "-" + pauseSec
                        + " restart offsetMs=" + gapRestartOffsetMs);
            }
            stopBreath();
        }

        if (breathOn) {
            if (synth == null) {
                prefs.edit().putLong(Prefs.BREATH_STARTED, 0L).apply();
                final int gen = ++synthGen;
                final long offset = gapRestartOffsetMs;
                gapRestartOffsetMs = 0L;
                BreathEngine.TimelineListener cb = start -> main.post(() -> {
                    if (gen == synthGen) {
                        prefs.edit().putLong(Prefs.BREATH_STARTED, start - offset).apply();
                        updateNotification();
                    }
                });
                BreathEngine s;
                String engineName;
                if (soundStyle == 1) {
                    s = new BreathSynthSynth(inSec, holdSec, outSec, pauseSec, breathVol, audioLatencyMs(), cb);
                    engineName = "synth";
                } else {
                    s = new BreathSynth(inSec, holdSec, outSec, pauseSec, breathVol, audioLatencyMs(),
                            samples(soundStyle), cb);
                    engineName = soundStyle == 2 ? "forest" : "surf";
                }
                currentStyle = soundStyle;
                currentIn = inSec;
                currentHold = holdSec;
                currentOut = outSec;
                currentPause = pauseSec;
                synth = s;
                s.start();
                Log.i(TAG, "breath start rhythm=" + inSec + "-" + holdSec + "-" + outSec + "-" + pauseSec
                        + " engine=" + engineName);
            } else {
                synth.setVolume(breathVol);
            }
        } else if (synth != null) {
            stopBreath();
            Log.i(TAG, "breath stop");
        }

        List<String> tracks = readTracks();
        if (!tracks.equals(currentTracks)) {
            currentTracks = tracks;
            releasePlayer();
            playerIndex = -1;
            clearState();
            prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
            if (musicOn && !currentTracks.isEmpty()) {
                startMusicFrom(0, 0);
            }
        } else if (musicOn) {
            if (currentTracks.isEmpty()) {
                STATE.active = false;
            } else if (player == null) {
                startMusicFrom(playerIndex >= 0 ? playerIndex : 0, 0);
            } else if (playerReady) {
                try {
                    player.setVolume(musicVol, musicVol);
                } catch (Exception ignored) {
                }
            }
        } else if (player != null || STATE.active) {
            releasePlayer();
            prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
            clearState();
            Log.i(TAG, "music stop");
        }
    }

    // ---- smoker mode ----

    private int effectiveSmokeState() {
        int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
        if (st == SMOKE_COOLDOWN) {
            long until = prefs.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
            if (System.currentTimeMillis() >= until) {
                prefs.edit().putInt(Prefs.SMOKE_STATE, SMOKE_IDLE).apply();
                return SMOKE_IDLE;
            }
        }
        return st;
    }

    private void smokeReady() {
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) return;
        if (effectiveSmokeState() != SMOKE_IDLE) return;
        long nowEl = SystemClock.elapsedRealtime();
        prefs.edit()
                .putInt(Prefs.SMOKE_STATE, SMOKE_COUNTDOWN)
                .putLong(Prefs.SMOKE_COUNTDOWN_UNTIL, nowEl + SMOKE_COUNTDOWN_MS)
                .putInt(Prefs.SMOKE_CYCLES_DONE, 0)
                .putBoolean(Prefs.BREATH_ON, false)
                .putBoolean(Prefs.SMOKE_EXTRA_ACTIVE, false)
                .apply();
        Log.i(TAG, "smoke ready, countdown");
    }

    private void smokeExtra() {
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) return;
        if (effectiveSmokeState() != SMOKE_COOLDOWN) return;
        if (prefs.getBoolean(Prefs.SMOKE_EXTRA_USED, false)) return;
        long nowEl = SystemClock.elapsedRealtime();
        prefs.edit()
                .putBoolean(Prefs.SMOKE_EXTRA_ACTIVE, true)
                .putInt(Prefs.SMOKE_STATE, SMOKE_COUNTDOWN)
                .putLong(Prefs.SMOKE_COUNTDOWN_UNTIL, nowEl + SMOKE_COUNTDOWN_MS)
                .putInt(Prefs.SMOKE_CYCLES_DONE, 0)
                .putBoolean(Prefs.BREATH_ON, false)
                .apply();
        Log.i(TAG, "smoke extra, countdown");
    }

    private void smokeFinish() {
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) return;
        if (effectiveSmokeState() != SMOKE_RUNNING) return;
        int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
        resolveSmoke(done >= Prefs.smokeMin(prefs));
    }

    private void resolveSmoke(boolean success) {
        int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
        boolean extra = prefs.getBoolean(Prefs.SMOKE_EXTRA_ACTIVE, false);
        SharedPreferences.Editor ed = prefs.edit().putBoolean(Prefs.BREATH_ON, false);
        if (success) {
            long nowWall = System.currentTimeMillis();
            long newCooldown;
            if (extra) {
                long old = prefs.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
                newCooldown = (old > 0L ? old : nowWall) + SMOKE_EXTRA_ADD_MS;
                ed.putBoolean(Prefs.SMOKE_EXTRA_USED, true);
            } else {
                newCooldown = nowWall + SMOKE_COOLDOWN_MS;
                ed.putBoolean(Prefs.SMOKE_EXTRA_USED, false);
            }
            ed.putInt(Prefs.SMOKE_STATE, SMOKE_COOLDOWN)
                    .putLong(Prefs.SMOKE_COOLDOWN_UNTIL, newCooldown)
                    .putBoolean(Prefs.SMOKE_EXTRA_ACTIVE, false);
            ed.apply();
            addSmokeToday();
            if (extra) {
                SmokeReminders.onExtraDone(this, newCooldown);
            } else {
                SmokeReminders.onSmokeDone(this);
            }
            Log.i(TAG, "smoke done cycles=" + done + (extra ? " extra" : ""));
        } else if (extra) {
            // extra attempt failed: keep the old cooldown and allow another try
            ed.putInt(Prefs.SMOKE_STATE, SMOKE_COOLDOWN)
                    .putInt(Prefs.SMOKE_CYCLES_DONE, 0)
                    .putBoolean(Prefs.SMOKE_EXTRA_ACTIVE, false);
            ed.apply();
            Log.i(TAG, "smoke extra abort cycles=" + done);
        } else {
            ed.putInt(Prefs.SMOKE_STATE, SMOKE_IDLE)
                    .putInt(Prefs.SMOKE_CYCLES_DONE, 0)
                    .putBoolean(Prefs.SMOKE_EXTRA_ACTIVE, false);
            ed.apply();
            Log.i(TAG, "smoke abort cycles=" + done);
        }
        if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) {
            stopAll();
        }
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private void addSmokeToday() {
        String t = todayKey();
        SharedPreferences.Editor ed = prefs.edit();
        int n;
        if (!t.equals(prefs.getString(Prefs.SMOKE_COUNT_DATE, ""))) {
            ed.putString(Prefs.SMOKE_COUNT_DATE, t);
            n = 0;
        } else {
            n = prefs.getInt(Prefs.SMOKE_COUNT_TODAY, 0);
        }
        ed.putInt(Prefs.SMOKE_COUNT_TODAY, n + 1).apply();
    }

    private void addFreeToday(int delta) {
        String t = todayKey();
        SharedPreferences.Editor ed = prefs.edit();
        int n;
        if (!t.equals(prefs.getString(Prefs.FREE_CYCLES_DATE, ""))) {
            ed.putString(Prefs.FREE_CYCLES_DATE, t);
            n = 0;
        } else {
            n = prefs.getInt(Prefs.FREE_CYCLES_TODAY, 0);
        }
        ed.putInt(Prefs.FREE_CYCLES_TODAY, n + delta).apply();
    }

    private void tick() {
        if (prefs.getBoolean(Prefs.MUSIC_ON, false) && player != null && playerReady) {
            try {
                STATE.positionMs = player.getCurrentPosition();
                STATE.durationMs = Math.max(player.getDuration(), 0);
                STATE.playing = player.isPlaying();
                STATE.paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
            } catch (Exception ignored) {
            }
        }

        int mode = prefs.getInt(Prefs.MODE, MODE_FREE);
        long cycleMs = Rhythms.cycleMs(Rhythms.activeRhythm(prefs));
        long nowEl = SystemClock.elapsedRealtime();

        if (mode == MODE_SMOKE) {
            int st = effectiveSmokeState();
            if (st == SMOKE_COUNTDOWN) {
                long until = prefs.getLong(Prefs.SMOKE_COUNTDOWN_UNTIL, 0L);
                if (nowEl >= until) {
                    prefs.edit()
                            .putInt(Prefs.SMOKE_STATE, SMOKE_RUNNING)
                            .putInt(Prefs.SMOKE_CYCLES_DONE, 0)
                            .putLong(Prefs.BREATH_STARTED, 0L)
                            .putBoolean(Prefs.BREATH_ON, true)
                            .apply();
                    Log.i(TAG, "smoke session start");
                    if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
                }
            } else if (st == SMOKE_RUNNING) {
                if (!prefs.getBoolean(Prefs.BREATH_ON, false) || synth == null) {
                    int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                    resolveSmoke(done >= Prefs.smokeMin(prefs));
                    return;
                }
                long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
                if (started > 0) {
                    int maxCyc = Prefs.smokeMax(prefs);
                    int cyc = (int) Math.max(0L, (nowEl - started) / cycleMs);
                    if (cyc > maxCyc) cyc = maxCyc;
                    int stored = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                    if (cyc != stored) {
                        prefs.edit().putInt(Prefs.SMOKE_CYCLES_DONE, cyc).apply();
                    }
                    if (cyc >= maxCyc) {
                        Toast.makeText(getApplicationContext(),
                                getString(R.string.smoke_smoked, maxCyc, maxCyc),
                                Toast.LENGTH_LONG).show();
                        resolveSmoke(true);
                        return;
                    }
                }
            }
        } else {
            int st = prefs.getInt(Prefs.SMOKE_STATE, SMOKE_IDLE);
            if (st == SMOKE_COUNTDOWN || st == SMOKE_RUNNING) {
                int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                resolveSmoke(done >= Prefs.smokeMin(prefs));
                return;
            }
            if (prefs.getBoolean(Prefs.BREATH_ON, false)) {
                long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
                if (started > 0) {
                    int cyc = (int) Math.max(0L, (nowEl - started) / cycleMs);
                    long anchorStarted = prefs.getLong(Prefs.FREE_SESSION_STARTED, 0L);
                    int anchorCycles = prefs.getInt(Prefs.FREE_SESSION_CYCLES, 0);
                    if (anchorStarted != started) {
                        prefs.edit()
                                .putLong(Prefs.FREE_SESSION_STARTED, started)
                                .putInt(Prefs.FREE_SESSION_CYCLES, 0)
                                .apply();
                        anchorCycles = 0;
                    }
                    if (cyc > anchorCycles) {
                        addFreeToday(cyc - anchorCycles);
                        prefs.edit().putInt(Prefs.FREE_SESSION_CYCLES, cyc).apply();
                    }
                }
            }
        }

        if (!foregroundStarted) return;
        String[] tt = notifTitleText();
        String sig = tt[0] + "\n" + tt[1];
        if (!sig.equals(lastNotifSig)) {
            updateNotification();
        }
    }

    private List<String> readTracks() {
        String raw = prefs.getString(Prefs.TRACKS, "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    private void startMusicFrom(int index, int attempts) {
        if (currentTracks.isEmpty()) return;
        releasePlayer();
        if (attempts >= currentTracks.size()) {
            Log.w(TAG, "no playable tracks");
            prefs.edit().putBoolean(Prefs.MUSIC_ON, false).apply();
            clearState();
            return;
        }
        int n = currentTracks.size();
        final int i = ((index % n) + n) % n;
        playerIndex = i;
        final String uriStr = currentTracks.get(i);
        final Uri uri = Uri.parse(uriStr);
        final MediaPlayer mp = new MediaPlayer();
        player = mp;
        playerReady = false;
        STATE.index = i;
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(this, uri);
            mp.setOnPreparedListener(p -> {
                if (player != p) return;
                playerReady = true;
                float v = prefs.getFloat(Prefs.MUSIC_VOL, Prefs.DEFAULT_MUSIC_VOL);
                p.setVolume(v, v);
                boolean on = prefs.getBoolean(Prefs.MUSIC_ON, false);
                boolean paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
                STATE.active = on;
                STATE.index = i;
                STATE.title = resolveTitle(uri);
                STATE.durationMs = Math.max(p.getDuration(), 0);
                STATE.positionMs = 0;
                STATE.paused = paused;
                STATE.playing = on && !paused;
                if (on && !paused) {
                    p.start();
                    Log.i(TAG, "music play idx=" + playerIndex);
                }
            });
            mp.setOnCompletionListener(p -> {
                if (player != p) return;
                boolean repeatOne = prefs.getBoolean(Prefs.REPEAT_ONE, false);
                int next;
                if (repeatOne) {
                    next = playerIndex;
                } else {
                    prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
                    next = playerIndex + 1;
                    if (next >= currentTracks.size()) next = 0;
                }
                startMusicFrom(next, 0);
            });
            mp.setOnErrorListener((p, what, extra) -> {
                Log.w(TAG, "music error " + what + " " + extra);
                if (player == p) {
                    player = null;
                    playerReady = false;
                    try {
                        p.release();
                    } catch (Exception ignored) {
                    }
                    if (prefs.getBoolean(Prefs.MUSIC_ON, false)) {
                        startMusicFrom(i + 1, attempts + 1);
                    }
                }
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "music prepare failed: " + e);
            if (player == mp) {
                player = null;
                playerReady = false;
                try {
                    mp.release();
                } catch (Exception ignored) {
                }
            }
            if (prefs.getBoolean(Prefs.MUSIC_ON, false)) {
                startMusicFrom(index + 1, attempts + 1);
            }
        }
    }

    private void musicToggle() {
        if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) return;
        if (player == null) {
            prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
            startMusicFrom(playerIndex >= 0 ? playerIndex : 0, 0);
            return;
        }
        if (!playerReady) return;
        boolean paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
        try {
            if (paused) {
                player.start();
                prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
                STATE.paused = false;
                STATE.playing = true;
                STATE.active = true;
            } else {
                player.pause();
                prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, true).apply();
                STATE.paused = true;
                STATE.playing = false;
            }
        } catch (Exception e) {
            Log.w(TAG, "toggle failed: " + e);
        }
    }

    private void musicNext() {
        if (currentTracks.isEmpty()) return;
        prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
        startMusicFrom(playerIndex + 1, 0);
    }

    private void musicPrev() {
        if (currentTracks.isEmpty()) return;
        if (player != null && playerReady && !prefs.getBoolean(Prefs.MUSIC_PAUSED, false)) {
            try {
                if (player.getCurrentPosition() > 3000) {
                    player.seekTo(0);
                    STATE.positionMs = 0;
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
        startMusicFrom(playerIndex - 1, 0);
    }

    private void musicSeek(long ms) {
        if (ms < 0 || player == null || !playerReady) return;
        try {
            int dur = Math.max(player.getDuration(), 0);
            int target = (int) Math.min(ms, dur > 0 ? dur : ms);
            player.seekTo(target);
            STATE.positionMs = target;
        } catch (Exception e) {
            Log.w(TAG, "seek failed: " + e);
        }
    }

    private String resolveTitle(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) {
                    int dot = n.lastIndexOf('.');
                    if (dot > 0) n = n.substring(0, dot);
                    return n;
                }
            }
        } catch (Exception ignored) {
        }
        return "Трек " + (playerIndex + 1);
    }

    private void releasePlayer() {
        MediaPlayer mp = player;
        player = null;
        playerReady = false;
        if (mp != null) {
            try {
                mp.reset();
            } catch (Exception ignored) {
            }
            try {
                mp.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void stopBreath() {
        ++synthGen;
        if (synth != null) {
            synth.stop();
            synth = null;
        }
    }

    private void clearState() {
        STATE.active = false;
        STATE.playing = false;
        STATE.paused = false;
        STATE.positionMs = 0;
        STATE.durationMs = 0;
        STATE.index = -1;
        STATE.title = "";
    }

    private void stopAll() {
        stopBreath();
        releasePlayer();
        clearState();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        if (foregroundStarted) {
            foregroundStarted = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        stopBreath();
        releasePlayer();
        clearState();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        super.onDestroy();
    }

    private String[] notifTitleText() {
        int mode = prefs.getInt(Prefs.MODE, MODE_FREE);
        int outMode = prefs.getInt(Prefs.BREATH_MODE, Prefs.DEFAULT_MODE);
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        int[] rhythm = Rhythms.activeRhythm(prefs);
        if (mode == MODE_SMOKE) {
            int st = effectiveSmokeState();
            if (st == SMOKE_COUNTDOWN) {
                long until = prefs.getLong(Prefs.SMOKE_COUNTDOWN_UNTIL, 0L);
                int rem = (int) Math.ceil((until - SystemClock.elapsedRealtime()) / 1000.0);
                if (rem < 1) rem = 1;
                return new String[]{"Курильщик 4-4-" + outMode, "Отсчёт · " + rem + " с"};
            } else if (st == SMOKE_RUNNING) {
                int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
                return new String[]{"Курильщик · " + done + " / " + Prefs.smokeMax(prefs),
                        currentPhaseText(rhythm)};
            } else if (st == SMOKE_COOLDOWN) {
                long until = prefs.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
                int mins = (int) Math.ceil((until - System.currentTimeMillis()) / 60000.0);
                if (mins < 1) mins = 1;
                return new String[]{"Курильщик", "Следующая через " + mins + " мин"};
            }
            if (musicOn) {
                boolean paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
                return new String[]{"Музыка", paused ? "Пауза" : "Играет по кругу"};
            }
            return new String[]{"Курильщик", "Готов"};
        }
        boolean breathOn = prefs.getBoolean(Prefs.BREATH_ON, false);
        if (breathOn) {
            String title = "Дыхание " + Rhythms.formulaOf(rhythm) + (musicOn ? " · музыка" : "");
            return new String[]{title, currentPhaseText(rhythm)};
        } else if (musicOn) {
            boolean paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
            return new String[]{"Музыка", paused ? "Пауза" : "Играет по кругу"};
        }
        return new String[]{"Дыхание", "Остановлено"};
    }

    private String currentPhaseText(int[] r) {
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        int in = r[0], hold = r[1], out = r[2], pause = r[3];
        if (started <= 0) return "Вдох · " + in + " с";
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0) elapsed = 0;
        long inMs = in * 1000L;
        long holdMs = hold * 1000L;
        long outMs = out * 1000L;
        long cycleMs = Math.max(1000L, inMs + holdMs + outMs + pause * 1000L);
        long posMs = elapsed % cycleMs;
        String name;
        long remMs;
        if (posMs < inMs) {
            name = "Вдох";
            remMs = inMs - posMs;
        } else if (posMs < inMs + holdMs) {
            name = "Задержка";
            remMs = inMs + holdMs - posMs;
        } else if (posMs < inMs + holdMs + outMs) {
            name = "Выдох";
            remMs = inMs + holdMs + outMs - posMs;
        } else {
            name = "Пауза";
            remMs = cycleMs - posMs;
        }
        int rem = Math.max(1, (int) Math.ceil(remMs / 1000.0));
        return name + " · " + rem + " с";
    }

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                "Дыхание и музыка", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Ритм дыхания и локальная музыка");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private void startForegroundCompat(Notification n) {
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            foregroundStarted = true;
        } catch (Exception e) {
            Log.w(TAG, "startForeground failed: " + e);
        }
    }

    private void notifyNow(String[] tt) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        try {
            nm.notify(NOTIF_ID, buildNotification(tt));
        } catch (SecurityException e) {
            Log.w(TAG, "notify denied: " + e);
        }
    }

    private void updateNotification() {
        if (!foregroundStarted) return;
        String[] tt = notifTitleText();
        lastNotifSig = tt[0] + "\n" + tt[1];
        notifyNow(tt);
    }

    private Notification buildNotification(String[] tt) {
        Intent open = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, BreathService.class).setAction(ACTION_STOP_ALL);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(tt[0])
                .setContentText(tt[1])
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(0, "Стоп", stopPi)
                .build();
    }
}
