package app.breath;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.graphics.drawable.Icon;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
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
import java.util.Random;

public class BreathService extends Service {
    private static final String TAG = "BreathService";
    public static final String ACTION_SYNC = "app.breath.action.SYNC";
    public static final String ACTION_STOP_ALL = "app.breath.action.STOP_ALL";
    public static final String ACTION_MUSIC_NEXT = "app.breath.action.MUSIC_NEXT";
    public static final String ACTION_MUSIC_PREV = "app.breath.action.MUSIC_PREV";
    public static final String ACTION_MUSIC_TOGGLE = "app.breath.action.MUSIC_TOGGLE";
    public static final String ACTION_MUSIC_SEEK = "app.breath.action.MUSIC_SEEK";
    public static final String ACTION_MUSIC_EXCLUDE = "app.breath.action.MUSIC_EXCLUDE";
    public static final String ACTION_SMOKE_READY = "app.breath.action.SMOKE_READY";
    public static final String ACTION_SMOKE_FINISH = "app.breath.action.SMOKE_FINISH";
    public static final String ACTION_SMOKE_EXTRA = "app.breath.action.SMOKE_EXTRA";
    public static final String ACTION_CRAVING_ABORT = "app.breath.action.CRAVING_ABORT";
    private static final long SMOKE_EXTRA_ADD_MS = 25L * 60L * 1000L;
    private static final String EXTRA_MS = "ms";
    private static final String CHANNEL_ID = "breath_playback";
    private static final int NOTIF_ID = 41;
    private static final String MEDIA_CHANNEL_ID = "breath_media";
    private static final int NOTIF_MEDIA_ID = 42;
    private static final String MEDIA_CUSTOM_EXCLUDE = "app.breath.action.MEDIA_EXCLUDE";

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
    // Shuffle bag: order of currentTracks indices for the current pass, plus the
    // first k indices of the previous pass (to make the next pass look less similar).
    private static final int BAG_CANDIDATES = 32;
    private final ArrayList<Integer> bag = new ArrayList<>();
    private int bagPos = -1;
    private int[] prevBagHead = new int[0];
    private int bagCount = 0;
    private final Random shuffleRnd = new Random();
    private PowerManager.WakeLock wakeLock;
    private boolean foregroundStarted = false;
    private String lastNotifSig = "";
    private MediaSession mediaSession;
    private boolean mediaNotified = false;
    private boolean mediaDirty = true;
    private String lastMediaSig = "";
    private PhaseTicks phaseTicks;
    private Vibrator vibrator;
    private int lastHapticPhase = -1;
    private long lastTickBoundaryAbs = -1L;
    private long armedBoundaryAbs = -1L;
    private boolean armedNoteOut = false;

    private final Runnable phaseTickRunnable = new Runnable() {
        @Override
        public void run() {
            lastTickBoundaryAbs = armedBoundaryAbs;
            playPhaseTick(armedNoteOut);
        }
    };

    private final Runnable startNoteRunnable = () -> playPhaseTick(false);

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
                || Prefs.SMOKE_CYCLES_TODAY.equals(key)
                || Prefs.SMOKE_CYCLES_DATE.equals(key)
                || Prefs.SMOKE_SEC_TODAY.equals(key)
                || Prefs.SMOKE_SEC_DATE.equals(key)
                || Prefs.FREE_SEC_TODAY.equals(key)
                || Prefs.FREE_SEC_DATE.equals(key)
                || Prefs.SMOKE_COUNT_TODAY.equals(key)
                || Prefs.SMOKE_COUNT_DATE.equals(key)
                || Prefs.FREE_CYCLES_TODAY.equals(key)
                || Prefs.FREE_CYCLES_DATE.equals(key)
                || Prefs.FREE_SESSION_STARTED.equals(key)
                || Prefs.FREE_SESSION_CYCLES.equals(key)
                || Prefs.PHASE_TICKS.equals(key)
                || Prefs.PHASE_TICK_STYLE.equals(key)
                || Prefs.MANTRA_ON.equals(key)
                || Prefs.MANTRA_TEXT.equals(key)
                || Prefs.HAPTIC_PHASES.equals(key)
                || Prefs.REMINDERS_DEFAULT_MIGRATED.equals(key)
                || Prefs.CRAVING_WORD.equals(key)
                || Prefs.CRAVING_PLAN.equals(key)
                || Prefs.CRAVING_PLAN_SCOPE.equals(key)
                || Prefs.CRAVING_PLAN_CUSTOM.equals(key)
                || Prefs.CRAVING_ACTIVE.equals(key)
                || Prefs.CRAVING_START_EL.equals(key)
                || Prefs.CRAVING_PREV_BREATH_ON.equals(key)
                || Prefs.CRAVING_PLAN_ONCE.equals(key)
                || Prefs.CRAVING_PLAN_SHOWN_KEY.equals(key)
                || Prefs.MUSIC_RECENT.equals(key);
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
        Prefs.migrateSmokeRhythm(prefs);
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

        if (ACTION_CRAVING_ABORT.equals(action)) {
            cravingAbortFromNotification();
            return START_STICKY;
        }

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
                || ACTION_MUSIC_PREV.equals(action) || ACTION_MUSIC_SEEK.equals(action)
                || ACTION_MUSIC_EXCLUDE.equals(action)) {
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
            } else if (ACTION_MUSIC_EXCLUDE.equals(action)) {
                musicExclude();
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
    private BreathSynth.Samples rainSamples;
    private BreathSynth.Samples stormSamples;
    private BreathSynth.Samples morningSamples;
    private BreathSynth.Samples waterfallSamples;
    private BreathSynth.Samples windSamples;
    private BreathSynth.Samples chimesSamples;

    private BreathSynth.Samples samples(int soundStyle) {
        if (soundStyle == 2) {
            if (forestSamples == null) forestSamples = BreathSynth.Samples.forest(getAssets());
            return forestSamples;
        }
        if (soundStyle == 3) {
            if (rainSamples == null) rainSamples = BreathSynth.Samples.nature(getAssets(), "rain");
            return rainSamples;
        }
        if (soundStyle == 7) {
            if (stormSamples == null) stormSamples = BreathSynth.Samples.nature(getAssets(), "storm");
            return stormSamples;
        }
        if (soundStyle == 8) {
            if (morningSamples == null) morningSamples = BreathSynth.Samples.nature(getAssets(), "morning");
            return morningSamples;
        }
        if (soundStyle == 9) {
            if (waterfallSamples == null) waterfallSamples = BreathSynth.Samples.nature(getAssets(), "waterfall");
            return waterfallSamples;
        }
        if (soundStyle == 10) {
            if (windSamples == null) windSamples = BreathSynth.Samples.nature(getAssets(), "wind");
            return windSamples;
        }
        if (soundStyle == 13) {
            if (chimesSamples == null) chimesSamples = BreathSynth.Samples.chimes(getAssets());
            return chimesSamples;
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
        boolean styleChanged = soundStyle != currentStyle;
        boolean rhythmChanged = inSec != currentIn || holdSec != currentHold
                || outSec != currentOut || pauseSec != currentPause;
        if (synth != null && (styleChanged || rhythmChanged)) {
            if ((rhythmChanged || styleChanged) && smokeMode == MODE_SMOKE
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
            if (styleChanged) {
                Log.i(TAG, "sound style=" + soundStyle + " restart offsetMs=" + gapRestartOffsetMs);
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
                        long startedAt = start - offset;
                        prefs.edit().putLong(Prefs.BREATH_STARTED, startedAt).apply();
                        updateNotification();
                        if (offset == 0L) {
                            main.removeCallbacks(startNoteRunnable);
                            long delay = Math.max(0L,
                                    startedAt - SystemClock.elapsedRealtime() - audioLatencyMs());
                            main.postDelayed(startNoteRunnable, delay);
                        }
                    }
                });
                BreathEngine s;
                String engineName;
                if (soundStyle == 1 || soundStyle == 11 || soundStyle == 12) {
                    int kind = soundStyle == 11 ? BreathSynthSynth.KIND_WHITE
                            : soundStyle == 12 ? BreathSynthSynth.KIND_PINK
                            : BreathSynthSynth.KIND_LEGACY;
                    s = new BreathSynthSynth(inSec, holdSec, outSec, pauseSec, breathVol,
                            audioLatencyMs(), kind, cb);
                    engineName = soundStyle == 11 ? "white"
                            : soundStyle == 12 ? "pink"
                            : "synth";
                } else {
                    s = new BreathSynth(inSec, holdSec, outSec, pauseSec, breathVol, audioLatencyMs(),
                            samples(soundStyle), cb);
                    engineName = soundStyle == 2 ? "forest"
                            : soundStyle == 3 ? "rain"
                            : soundStyle == 7 ? "storm"
                            : soundStyle == 8 ? "morning"
                            : soundStyle == 9 ? "waterfall"
                            : soundStyle == 10 ? "wind"
                            : soundStyle == 13 ? "chimes"
                            : "surf";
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
            String playingUri = (playerIndex >= 0 && playerIndex < currentTracks.size())
                    ? currentTracks.get(playerIndex) : null;
            currentTracks = tracks;
            playerIndex = -1;
            bag.clear();
            bagPos = -1;
            prevBagHead = new int[0];
            if (currentTracks.isEmpty()) {
                releasePlayer();
                clearState();
                prefs.edit()
                        .putBoolean(Prefs.MUSIC_ON, false)
                        .putBoolean(Prefs.MUSIC_PAUSED, false)
                        .apply();
                Log.i(TAG, "music off: no playable tracks");
                if (!prefs.getBoolean(Prefs.BREATH_ON, false) && !isSmokeActive()) {
                    stopAll();
                }
                return;
            }
            if (!musicOn) {
                releasePlayer();
                clearState();
            } else if (player != null && playingUri != null && currentTracks.contains(playingUri)) {
                // The playing track is still allowed (another track was excluded or returned):
                // keep it playing; the shuffle bag is rebuilt on the next track.
                playerIndex = currentTracks.indexOf(playingUri);
                STATE.index = playerIndex;
            } else {
                // The playing track was excluded or the folder changed: move on.
                releasePlayer();
                clearState();
                startBag();
            }
        } else if (musicOn) {
            if (currentTracks.isEmpty()) {
                STATE.active = false;
            } else if (player == null) {
                if (bag.isEmpty()) {
                    startBag();
                } else {
                    startMusicFrom(bag.get(Math.min(Math.max(bagPos, 0), bag.size() - 1)), 0);
                }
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

    private void schedulePhaseTick() {
        main.removeCallbacks(phaseTickRunnable);
        if (!prefs.getBoolean(Prefs.PHASE_TICKS, false) || !breathRunning()) {
            lastTickBoundaryAbs = -1L;
            return;
        }
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0L) return;
        int[] r = Rhythms.activeRhythm(prefs);
        long cycle = Rhythms.cycleMs(r);
        if (cycle <= 0L) return;
        long now = SystemClock.elapsedRealtime();
        if (now < started) return;
        long pos = (now - started) % cycle;
        long cycleStartAbs = now - pos;
        boolean[] outFlag = new boolean[1];
        long next = nextNoteEventMs(r, pos, outFlag);
        // Skip an event that has already been played (the note is armed early
        // for output latency, and the 250 ms service ticker may run before the
        // nominal boundary passes).
        while (next >= 0L && cycleStartAbs + next <= lastTickBoundaryAbs) {
            pos = next;
            next = nextNoteEventMs(r, pos, outFlag);
        }
        if (next < 0L) return;
        long boundaryAbs = cycleStartAbs + next;
        long delay = Math.max(0L, boundaryAbs - now - audioLatencyMs());
        armedBoundaryAbs = boundaryAbs;
        armedNoteOut = outFlag[0];
        main.postDelayed(phaseTickRunnable, delay);
    }

    private boolean breathRunning() {
        if (synth == null || !prefs.getBoolean(Prefs.BREATH_ON, false)) return false;
        if (prefs.getInt(Prefs.MODE, MODE_FREE) != MODE_SMOKE) return true;
        return effectiveSmokeState() == SMOKE_RUNNING;
    }

    /**
     * Next piano hint in the current cycle: exhale start (in+hold) plays G4,
     * cycle end (next inhale start) plays C5. Strictly after {@code pos}.
     */
    private static long nextNoteEventMs(int[] r, long pos, boolean[] outFlag) {
        long in = r[0] * 1000L;
        long hold = r[1] * 1000L;
        long out = r[2] * 1000L;
        long pause = r[3] * 1000L;
        long outStart = in + hold;
        long cycle = in + hold + out + pause;
        if (outStart > pos) {
            outFlag[0] = true;
            return outStart;
        }
        if (cycle > pos) {
            outFlag[0] = false;
            return cycle;
        }
        return -1L;
    }

    private void playPhaseTick(boolean outNote) {
        if (!prefs.getBoolean(Prefs.PHASE_TICKS, false) || !breathRunning()) return;
        float vol = prefs.getFloat(Prefs.BREATH_VOL, Prefs.DEFAULT_BREATH_VOL);
        int style = prefs.getInt(Prefs.PHASE_TICK_STYLE, PhaseTicks.STYLE_SOFT);
        if (phaseTicks == null) phaseTicks = new PhaseTicks(getAssets());
        phaseTicks.play(vol, outNote, style);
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

    private void addSmokeCyclesToday(int delta) {
        String t = todayKey();
        SharedPreferences.Editor ed = prefs.edit();
        int n;
        if (!t.equals(prefs.getString(Prefs.SMOKE_CYCLES_DATE, ""))) {
            n = 0;
            if (t.equals(prefs.getString(Prefs.SMOKE_COUNT_DATE, ""))) {
                n = prefs.getInt(Prefs.SMOKE_COUNT_TODAY, 0) * Prefs.smokeMin(prefs);
            }
            ed.putString(Prefs.SMOKE_CYCLES_DATE, t);
        } else {
            n = prefs.getInt(Prefs.SMOKE_CYCLES_TODAY, 0);
        }
        ed.putInt(Prefs.SMOKE_CYCLES_TODAY, n + delta);
        long cycleMs = Rhythms.cycleMs(Rhythms.activeRhythm(prefs));
        long sec;
        if (!t.equals(prefs.getString(Prefs.SMOKE_SEC_DATE, ""))) {
            sec = (long) n * cycleMs;
            ed.putString(Prefs.SMOKE_SEC_DATE, t);
        } else {
            sec = prefs.getLong(Prefs.SMOKE_SEC_TODAY, 0L);
        }
        ed.putLong(Prefs.SMOKE_SEC_TODAY, sec + (long) delta * cycleMs).apply();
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
        ed.putInt(Prefs.FREE_CYCLES_TODAY, n + delta);
        long cycleMs = Rhythms.cycleMs(Rhythms.activeRhythm(prefs));
        long sec;
        if (!t.equals(prefs.getString(Prefs.FREE_SEC_DATE, ""))) {
            sec = (long) n * cycleMs;
            ed.putString(Prefs.FREE_SEC_DATE, t);
        } else {
            sec = prefs.getLong(Prefs.FREE_SEC_TODAY, 0L);
        }
        ed.putLong(Prefs.FREE_SEC_TODAY, sec + (long) delta * cycleMs).apply();
    }

    private void tick() {
        if (prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) {
            long cs = prefs.getLong(Prefs.CRAVING_START_EL, 0L);
            if (cs <= 0L || SystemClock.elapsedRealtime() < cs) {
                // stale wave state after a reboot or a broken clock
                Prefs.clearCraving(prefs);
            }
        }
        schedulePhaseTick();
        updateHaptics();
        if (prefs.getBoolean(Prefs.MUSIC_ON, false) && player != null && playerReady) {
            try {
                STATE.positionMs = player.getCurrentPosition();
                STATE.durationMs = Math.max(player.getDuration(), 0);
                STATE.playing = player.isPlaying();
                STATE.paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
            } catch (Exception ignored) {
            }
        }
        ensureBreathMusicLoop();
        updateMediaIfNeeded();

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
                        if (cyc > stored) addSmokeCyclesToday(cyc - stored);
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

    private List<String> readExcluded() {
        String raw = prefs.getString(Prefs.MUSIC_EXCLUDED, "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        }
        return out;
    }

    /** Tracks allowed to play: folder scan minus the exclusion list. */
    private List<String> readTracks() {
        String raw = prefs.getString(Prefs.TRACKS, "");
        List<String> excluded = readExcluded();
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty() && !excluded.contains(s)) out.add(s);
            }
        }
        return out;
    }

    private List<String> readRecent() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(Prefs.MUSIC_RECENT, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        }
        while (out.size() > 5) out.remove(0);
        return out;
    }

    private void rememberPlayed(int index) {
        if (index < 0 || index >= currentTracks.size()) return;
        List<String> recent = readRecent();
        String uri = currentTracks.get(index);
        recent.remove(uri);
        recent.add(uri);
        while (recent.size() > 5) recent.remove(0);
        StringBuilder sb = new StringBuilder();
        for (int j = 0; j < recent.size(); j++) {
            if (j > 0) sb.append('\n');
            sb.append(recent.get(j));
        }
        prefs.edit().putString(Prefs.MUSIC_RECENT, sb.toString()).apply();
    }

    private static int bagK(int n) {
        int k = Math.min(5, Math.max(2, n / 4));
        return Math.min(k, n - 1);
    }

    private long scoreBag(int[] order, int k, List<Integer> recentIdx, int[] prevHead) {
        long score = 0;
        for (int pos = 0; pos < k && pos < order.length; pos++) {
            int idx = order[pos];
            int ri = recentIdx.indexOf(idx);
            if (ri >= 0) {
                score += 100L * (k - pos) * (ri + 1);
            }
            for (int p = 0; p < prevHead.length; p++) {
                if (prevHead[p] == idx) {
                    score += 40L * (k - pos) * (prevHead.length - p);
                }
            }
        }
        return score;
    }

    /** Build the next shuffle pass: 32 random orders, keep the freshest one. */
    private void newBag() {
        int n = currentTracks.size();
        bag.clear();
        bagPos = -1;
        if (n == 0) return;
        int k = bagK(n);
        List<Integer> recentIdx = new ArrayList<>();
        for (String uri : readRecent()) {
            int idx = currentTracks.indexOf(uri);
            if (idx >= 0 && !recentIdx.contains(idx)) recentIdx.add(idx);
        }
        while (recentIdx.size() > k) recentIdx.remove(0);
        int lastIdx = recentIdx.isEmpty() ? -1 : recentIdx.get(recentIdx.size() - 1);
        int[] cand = new int[n];
        int[] best = null;
        long bestScore = Long.MAX_VALUE;
        for (int t = 0; t < BAG_CANDIDATES; t++) {
            for (int i = 0; i < n; i++) cand[i] = i;
            for (int i = n - 1; i > 0; i--) {
                int j = shuffleRnd.nextInt(i + 1);
                int tmp = cand[i];
                cand[i] = cand[j];
                cand[j] = tmp;
            }
            if (n > 1 && cand[0] == lastIdx) continue;
            long sc = scoreBag(cand, k, recentIdx, prevBagHead);
            if (best == null || sc < bestScore) {
                bestScore = sc;
                best = cand.clone();
            }
        }
        if (best == null) {
            best = new int[n];
            for (int i = 0; i < n; i++) best[i] = i;
            for (int i = n - 1; i > 0; i--) {
                int j = shuffleRnd.nextInt(i + 1);
                int tmp = best[i];
                best[i] = best[j];
                best[j] = tmp;
            }
        }
        for (int i = 0; i < n; i++) bag.add(best[i]);
        int headLen = Math.min(k, n);
        prevBagHead = new int[headLen];
        System.arraycopy(best, 0, prevBagHead, 0, headLen);
        bagCount++;
        Log.i(TAG, "shuffle bag #" + bagCount + " k=" + k + " recent=" + recentIdx + " " + bag);
    }

    private void startBag() {
        if (currentTracks.isEmpty()) return;
        newBag();
        if (bag.isEmpty()) return;
        bagPos = 0;
        startMusicFrom(bag.get(0), 0);
    }

    private void nextInBag(int attempts) {
        if (currentTracks.isEmpty()) return;
        if (bag.isEmpty() || bagPos + 1 >= bag.size()) {
            newBag();
            bagPos = 0;
        } else {
            bagPos++;
        }
        if (bag.isEmpty()) return;
        startMusicFrom(bag.get(bagPos), attempts);
    }

    private void startMusicFrom(int index, int attempts) {
        if (currentTracks.isEmpty()) return;
        mediaDirty = true;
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
                    Log.i(TAG, "music play idx=" + playerIndex + " bagPos=" + bagPos);
                    rememberPlayed(i);
                }
                mediaDirty = true;
                updateMediaIfNeeded();
            });
            mp.setOnCompletionListener(p -> {
                if (player != p) return;
                boolean repeatOne = prefs.getBoolean(Prefs.REPEAT_ONE, false);
                if (repeatOne) {
                    startMusicFrom(playerIndex, 0);
                } else {
                    prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
                    nextInBag(0);
                }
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
                        nextInBag(attempts + 1);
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
                nextInBag(attempts + 1);
            }
        }
    }

    private void musicToggle() {
        if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) return;
        mediaDirty = true;
        if (player == null) {
            prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
            if (bag.isEmpty()) {
                startBag();
            } else {
                startMusicFrom(bag.get(Math.min(Math.max(bagPos, 0), bag.size() - 1)), 0);
            }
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
        mediaDirty = true;
        prefs.edit().putBoolean(Prefs.MUSIC_PAUSED, false).apply();
        nextInBag(0);
    }

    private void musicExclude() {
        if (playerIndex < 0 || playerIndex >= currentTracks.size()) return;
        mediaDirty = true;
        String uri = currentTracks.get(playerIndex);
        List<String> excluded = readExcluded();
        if (excluded.contains(uri)) return;
        excluded.add(uri);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < excluded.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(excluded.get(i));
        }
        Log.i(TAG, "music exclude idx=" + playerIndex + " title=" + STATE.title);
        prefs.edit().putString(Prefs.MUSIC_EXCLUDED, sb.toString()).apply();
        applyState();
    }

    private void musicPrev() {
        if (currentTracks.isEmpty()) return;
        mediaDirty = true;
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
        if (!bag.isEmpty() && bagPos > 0) {
            bagPos--;
            startMusicFrom(bag.get(bagPos), 0);
        } else {
            startMusicFrom(playerIndex >= 0 ? playerIndex : 0, 0);
        }
    }

    private void musicSeek(long ms) {
        if (ms < 0 || player == null || !playerReady) return;
        try {
            int dur = Math.max(player.getDuration(), 0);
            int target = (int) Math.min(ms, dur > 0 ? dur : ms);
            player.seekTo(target);
            STATE.positionMs = target;
            mediaDirty = true;
        } catch (Exception e) {
            Log.w(TAG, "seek failed: " + e);
        }
    }

    // «Дышащая музыка»: track volume softly follows the breathing phases (off by default).
    private boolean breathMusicLoop = false;
    private final Runnable breathMusicRunnable = new Runnable() {
        @Override
        public void run() {
            if (!breathMusicLoop) return;
            if (!applyBreathMusicVolume()) {
                breathMusicLoop = false;
                restoreMusicVolume();
                Log.i(TAG, "breath music off");
                return;
            }
            main.postDelayed(this, 70);
        }
    };

    private float musicBaseVolume() {
        return prefs.getFloat(Prefs.MUSIC_VOL, Prefs.DEFAULT_MUSIC_VOL);
    }

    private void restoreMusicVolume() {
        if (player == null || !playerReady) return;
        try {
            float v = musicBaseVolume();
            player.setVolume(v, v);
        } catch (Exception ignored) {
        }
    }

    private boolean breathMusicNeeded() {
        return prefs.getBoolean(Prefs.BREATH_MUSIC, false)
                && synth != null && prefs.getBoolean(Prefs.BREATH_ON, false)
                && prefs.getBoolean(Prefs.MUSIC_ON, false)
                && !prefs.getBoolean(Prefs.MUSIC_PAUSED, false)
                && player != null && playerReady;
    }

    private void ensureBreathMusicLoop() {
        if (breathMusicNeeded()) {
            if (!breathMusicLoop) {
                breathMusicLoop = true;
                main.removeCallbacks(breathMusicRunnable);
                main.post(breathMusicRunnable);
                Log.i(TAG, "breath music on");
            }
        } else if (breathMusicLoop) {
            breathMusicLoop = false;
            main.removeCallbacks(breathMusicRunnable);
            restoreMusicVolume();
            Log.i(TAG, "breath music off");
        }
    }

    private static double smoothStep(double u) {
        if (u < 0) u = 0;
        if (u > 1) u = 1;
        return u * u * (3.0 - 2.0 * u);
    }

    /** 0.59..1.00 factor (+41% rise): inhale rises, exhale fades, pause stays low. */
    private boolean applyBreathMusicVolume() {
        if (!breathMusicNeeded()) return false;
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0L) return true;
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0L) elapsed = 0L;
        int[] r = Rhythms.activeRhythm(prefs);
        long cycleMs = Rhythms.cycleMs(r);
        if (cycleMs <= 0L) return false;
        long pos = elapsed % cycleMs;
        double inMs = Math.max(1, r[0]) * 1000.0;
        double holdMs = Math.max(0, r[1]) * 1000.0;
        double outMs = Math.max(1, r[2]) * 1000.0;
        double f;
        if (pos < inMs) {
            f = 0.59 + 0.41 * smoothStep(pos / inMs);
        } else if (pos < inMs + holdMs) {
            f = 1.00 - 0.03 * smoothStep((pos - inMs) / holdMs);
        } else if (pos < inMs + holdMs + outMs) {
            f = 0.97 - 0.38 * smoothStep((pos - inMs - holdMs) / outMs);
        } else {
            f = 0.59;
        }
        try {
            float v = (float) (musicBaseVolume() * f);
            player.setVolume(v, v);
        } catch (Exception ignored) {
        }
        return true;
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
        main.removeCallbacks(phaseTickRunnable);
        main.removeCallbacks(startNoteRunnable);
        lastHapticPhase = -1;
        ++synthGen;
        if (synth != null) {
            synth.stop();
            synth = null;
        }
    }

    /** Soft short haptic on inhale (kind 0) and exhale (kind 1); no sound. */
    private void updateHaptics() {
        if (!prefs.getBoolean(Prefs.HAPTIC_PHASES, false) || !breathRunning()) {
            lastHapticPhase = -1;
            return;
        }
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0L) return;
        int[] r = Rhythms.activeRhythm(prefs);
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0L) elapsed = 0L;
        int phase = Rhythms.phaseAt(elapsed, r);
        if (lastHapticPhase == -1) {
            lastHapticPhase = phase;
            if (elapsed < 450L && phase == 0) playHaptic(0);
            return;
        }
        if (phase == lastHapticPhase) return;
        lastHapticPhase = phase;
        if (phase == 0) playHaptic(0);
        else if (phase == 2) playHaptic(1);
    }

    private void playHaptic(int kind) {
        try {
            if (vibrator == null) vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) return;
            long ms = kind == 0 ? 28L : 46L;
            int amp = kind == 0 ? 70 : 95;
            VibrationEffect effect = vibrator.hasAmplitudeControl()
                    ? VibrationEffect.createOneShot(ms, amp)
                    : VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE);
            vibrator.vibrate(effect);
            Log.i(TAG, "haptic " + (kind == 0 ? "inhale" : "exhale") + " ms=" + ms + " amp=" + amp);
        } catch (Exception e) {
            Log.w(TAG, "haptic failed: " + e);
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
        stopMediaNotification();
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
        if (phaseTicks != null) {
            phaseTicks.release();
            phaseTicks = null;
        }
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        stopBreath();
        releasePlayer();
        clearState();
        releaseMediaSession();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        super.onDestroy();
    }

    private String[] notifTitleText() {
        if (prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) {
            long start = prefs.getLong(Prefs.CRAVING_START_EL, 0L);
            long elapsed = start > 0L ? SystemClock.elapsedRealtime() - start : -1L;
            if (elapsed >= 0L) {
                if (elapsed >= MainActivity.CRAVING_DURATION_MS) {
                    return new String[]{getString(R.string.craving_wave_done_title),
                            getString(R.string.craving_wave_done_text)};
                }
                long rem = MainActivity.CRAVING_DURATION_MS - elapsed;
                return new String[]{getString(R.string.craving_wave_notif_title) + " · " + fmtWaveTime(rem),
                        currentPhaseText(Rhythms.activeRhythm(prefs))};
            }
        }
        int mode = prefs.getInt(Prefs.MODE, MODE_FREE);
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        int[] rhythm = Rhythms.activeRhythm(prefs);
        if (mode == MODE_SMOKE) {
            int st = effectiveSmokeState();
            if (st == SMOKE_COUNTDOWN) {
                long until = prefs.getLong(Prefs.SMOKE_COUNTDOWN_UNTIL, 0L);
                int rem = (int) Math.ceil((until - SystemClock.elapsedRealtime()) / 1000.0);
                if (rem < 1) rem = 1;
                return new String[]{"Курильщик " + Rhythms.formulaOf(rhythm), "Отсчёт · " + rem + " с"};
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
        NotificationChannel mediaCh = new NotificationChannel(MEDIA_CHANNEL_ID,
                getString(R.string.media_channel_name), NotificationManager.IMPORTANCE_LOW);
        mediaCh.setDescription(getString(R.string.media_channel_desc));
        mediaCh.setSound(null, null);
        mediaCh.enableVibration(false);
        mediaCh.setShowBadge(false);
        nm.createNotificationChannel(mediaCh);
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
        updateMediaIfNeeded();
    }

    private String currentMediaSig() {
        if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) return "";
        return STATE.index + "|" + STATE.title + "|" + STATE.playing + "|" + STATE.paused
                + "|" + prefs.getBoolean(Prefs.MUSIC_PAUSED, false) + "|" + STATE.durationMs
                + "|" + playerReady;
    }

    private void updateMediaIfNeeded() {
        if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) {
            if (mediaNotified || lastMediaSig.length() > 0) updateMediaNotification();
            return;
        }
        String sig = currentMediaSig();
        if (!sig.equals(lastMediaSig) || mediaDirty || !mediaNotified) {
            updateMediaNotification();
        }
    }

    private void ensureMediaSession() {
        if (mediaSession != null) return;
        mediaSession = new MediaSession(this, "BreathMusic");
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) return;
                if (player == null || prefs.getBoolean(Prefs.MUSIC_PAUSED, false)) {
                    Log.i(TAG, "media action play");
                    musicToggle();
                    updateNotification();
                }
            }

            @Override
            public void onPause() {
                if (!prefs.getBoolean(Prefs.MUSIC_ON, false)) return;
                if (player != null && !prefs.getBoolean(Prefs.MUSIC_PAUSED, false)) {
                    Log.i(TAG, "media action pause");
                    musicToggle();
                    updateNotification();
                }
            }

            @Override
            public void onSkipToNext() {
                Log.i(TAG, "media action next");
                musicNext();
                updateNotification();
            }

            @Override
            public void onSkipToPrevious() {
                Log.i(TAG, "media action prev");
                musicPrev();
                updateNotification();
            }

            @Override
            public void onSeekTo(long pos) {
                Log.i(TAG, "media action seek pos=" + pos);
                musicSeek(pos);
                updateNotification();
            }

            @Override
            public void onCustomAction(String action, Bundle extras) {
                if (MEDIA_CUSTOM_EXCLUDE.equals(action)) {
                    Log.i(TAG, "media action exclude");
                    musicExclude();
                    updateNotification();
                }
            }
        });
    }

    private void updateMediaNotification() {
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        if (!musicOn) {
            stopMediaNotification();
            return;
        }
        try {
            ensureMediaSession();
            boolean paused = prefs.getBoolean(Prefs.MUSIC_PAUSED, false);
            boolean preparing = player != null && !playerReady;
            int pbState;
            float speed;
            if (preparing) {
                pbState = PlaybackState.STATE_BUFFERING;
                speed = 0f;
            } else if (STATE.playing) {
                pbState = PlaybackState.STATE_PLAYING;
                speed = 1f;
            } else {
                pbState = PlaybackState.STATE_PAUSED;
                speed = 0f;
            }
            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SEEK_TO;
            PlaybackState.CustomAction exclude = new PlaybackState.CustomAction.Builder(
                    MEDIA_CUSTOM_EXCLUDE, getString(R.string.exclude_track_short),
                    R.drawable.ic_block).build();
            PlaybackState state = new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(pbState, Math.max(STATE.positionMs, 0), speed,
                            SystemClock.elapsedRealtime())
                    .addCustomAction(exclude)
                    .build();
            mediaSession.setPlaybackState(state);
            String track = STATE.title == null || STATE.title.isEmpty()
                    ? getString(R.string.music) : STATE.title;
            MediaMetadata md = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, track)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.app_name))
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, Math.max(STATE.durationMs, 0))
                    .build();
            mediaSession.setMetadata(md);
            mediaSession.setActive(true);

            Intent open = new Intent(this, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent content = PendingIntent.getActivity(this, 10, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent prevPi = PendingIntent.getService(this, 11,
                    new Intent(this, BreathService.class).setAction(ACTION_MUSIC_PREV),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent togglePi = PendingIntent.getService(this, 12,
                    new Intent(this, BreathService.class).setAction(ACTION_MUSIC_TOGGLE),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent nextPi = PendingIntent.getService(this, 13,
                    new Intent(this, BreathService.class).setAction(ACTION_MUSIC_NEXT),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent excludePi = PendingIntent.getService(this, 14,
                    new Intent(this, BreathService.class).setAction(ACTION_MUSIC_EXCLUDE),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Icon prevIcon = Icon.createWithResource(this, R.drawable.ic_prev);
            Icon toggleIcon = Icon.createWithResource(this,
                    paused ? R.drawable.ic_play : R.drawable.ic_pause);
            Icon nextIcon = Icon.createWithResource(this, R.drawable.ic_next);
            Icon excludeIcon = Icon.createWithResource(this, R.drawable.ic_block);
            Notification.Action prevAct = new Notification.Action.Builder(
                    prevIcon, getString(R.string.previous_track), prevPi).build();
            Notification.Action toggleAct = new Notification.Action.Builder(
                    toggleIcon, getString(paused ? R.string.play_track : R.string.pause_track),
                    togglePi).build();
            Notification.Action nextAct = new Notification.Action.Builder(
                    nextIcon, getString(R.string.next_track), nextPi).build();
            Notification.Action excludeAct = new Notification.Action.Builder(
                    excludeIcon, getString(R.string.exclude_track_short), excludePi).build();
            Notification.MediaStyle style = new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2);
            Notification n = new Notification.Builder(this, MEDIA_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(track)
                    .setContentText(getString(paused ? R.string.music_paused_short
                            : R.string.music_playing_short))
                    .setContentIntent(content)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setShowWhen(false)
                    .setOnlyAlertOnce(true)
                    .setOngoing(true)
                    .setCategory(Notification.CATEGORY_TRANSPORT)
                    .setStyle(style)
                    .addAction(prevAct)
                    .addAction(toggleAct)
                    .addAction(nextAct)
                    .addAction(excludeAct)
                    .build();
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.notify(NOTIF_MEDIA_ID, n);
                mediaNotified = true;
            }
            mediaDirty = false;
            lastMediaSig = currentMediaSig();
        } catch (Exception e) {
            Log.w(TAG, "media notification failed: " + e);
        }
    }

    private void stopMediaNotification() {
        if (mediaNotified) {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.cancel(NOTIF_MEDIA_ID);
            } catch (Exception ignored) {
            }
        }
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
            } catch (Exception ignored) {
            }
        }
        mediaNotified = false;
        lastMediaSig = "";
    }

    private void releaseMediaSession() {
        stopMediaNotification();
        if (mediaSession != null) {
            try {
                mediaSession.release();
            } catch (Exception ignored) {
            }
            mediaSession = null;
        }
    }

    private static String fmtWaveTime(long ms) {
        long sec = Math.max(0L, Math.round(ms / 1000.0));
        return String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private void cravingAbortFromNotification() {
        if (!prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) return;
        boolean prevBreath = prefs.getBoolean(Prefs.CRAVING_PREV_BREATH_ON, false);
        String shownKey = prefs.getString(Prefs.CRAVING_PLAN_SHOWN_KEY, "");
        String plan = Prefs.normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, ""));
        boolean hadOnce = prefs.getBoolean(Prefs.CRAVING_PLAN_ONCE, false);
        SharedPreferences.Editor ed = prefs.edit();
        if (hadOnce && !shownKey.isEmpty() && shownKey.equals(plan)) {
            ed.remove(Prefs.CRAVING_PLAN).remove(Prefs.CRAVING_PLAN_SCOPE);
        }
        ed.remove(Prefs.CRAVING_ACTIVE)
                .remove(Prefs.CRAVING_START_EL)
                .remove(Prefs.CRAVING_PREV_BREATH_ON)
                .remove(Prefs.CRAVING_PLAN_ONCE)
                .remove(Prefs.CRAVING_PLAN_SHOWN_KEY);
        if (!prevBreath) ed.putBoolean(Prefs.BREATH_ON, false);
        ed.apply();
        Log.i(TAG, "craving abort notification prevBreath=" + prevBreath);
        updateNotification();
        if (!prefs.getBoolean(Prefs.BREATH_ON, false)
                && !prefs.getBoolean(Prefs.MUSIC_ON, false)
                && !isSmokeActive()) {
            stopAll();
        }
    }

    private Notification buildNotification(String[] tt) {
        Intent open = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, BreathService.class).setAction(ACTION_STOP_ALL);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent craving = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_CRAVING, true);
        PendingIntent cravingPi = PendingIntent.getActivity(this, 2, craving,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent abort = new Intent(this, BreathService.class).setAction(ACTION_CRAVING_ABORT);
        PendingIntent abortPi = PendingIntent.getService(this, 3, abort,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long crStart = prefs.getLong(Prefs.CRAVING_START_EL, 0L);
        long crElapsed = crStart > 0L ? SystemClock.elapsedRealtime() - crStart : -1L;
        boolean cravingRunning = prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)
                && crElapsed >= 0L && crElapsed < MainActivity.CRAVING_DURATION_MS;

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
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
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        if (cravingRunning) {
            b.addAction(0, getString(R.string.craving_abort), abortPi);
        } else {
            b.addAction(0, getString(R.string.craving_button), cravingPi);
        }
        b.addAction(0, "Стоп", stopPi);
        return b.build();
    }
}
