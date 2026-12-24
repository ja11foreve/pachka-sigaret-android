package app.breath;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    public static final String NAME = "breath";

    public static final String BREATH_ON = "breath_on";
    public static final String BREATH_VOL = "breath_vol";
    public static final String BREATH_MODE = "breath_mode";
    public static final String BREATH_STARTED = "breath_started";
    public static final String MUSIC_ON = "music_on";
    public static final String MUSIC_VOL = "music_vol";
    public static final String MUSIC_PAUSED = "music_paused";
    public static final String REPEAT_ONE = "repeat_one";

    public static final String MODE = "mode"; // 0 = free, 1 = smoker
    public static final String SMOKE_STATE = "smoke_state";
    public static final String SMOKE_COUNTDOWN_UNTIL = "smoke_countdown_until";
    public static final String SMOKE_COOLDOWN_UNTIL = "smoke_cooldown_until";
    public static final String SMOKE_CYCLES_DONE = "smoke_cycles_done";
    public static final String SMOKE_CYCLES_TODAY = "smoke_cycles_today";
    public static final String SMOKE_CYCLES_DATE = "smoke_cycles_date";
    public static final String SMOKE_SEC_TODAY = "smoke_sec_today";
    public static final String SMOKE_SEC_DATE = "smoke_sec_date";
    public static final String SMOKE_COUNT_TODAY = "smoke_count_today";
    public static final String SMOKE_COUNT_DATE = "smoke_count_date";
    public static final String LAST_SMOKE_WALL = "last_smoke_wall";
    public static final String REMINDER_DUE_WALL = "reminder_due_wall";
    public static final String SMOKE_EXTRA_USED = "smoke_extra_used";
    public static final String SMOKE_EXTRA_ACTIVE = "smoke_extra_active";
    public static final String FREE_CYCLES_TODAY = "free_cycles_today";
    public static final String FREE_CYCLES_DATE = "free_cycles_date";
    public static final String FREE_SEC_TODAY = "free_sec_today";
    public static final String FREE_SEC_DATE = "free_sec_date";
    public static final String FREE_SESSION_STARTED = "free_session_started";
    public static final String FREE_SESSION_CYCLES = "free_session_cycles";
    public static final String LOCKED = "locked";
    public static final String SOUND_STYLE = "sound_style"; // 0 = surf, 1 = synth, 2 = forest
    public static final String REMINDERS_ON = "reminders_on"; // global reminders switch, default true
    public static final String GAP_SEC = "gap_sec"; // pause between cycles, seconds, 0..40
    public static final int DEFAULT_GAP_SEC = 5;
    public static final int MIN_GAP_SEC = 0;
    public static final int MAX_GAP_SEC = 40;

    public static final String SMOKE_MIN = "smoke_min"; // min cycles to count a session
    public static final String SMOKE_MAX = "smoke_max"; // max cycles, auto-finish
    public static final int DEFAULT_SMOKE_MIN = 10;
    public static final int DEFAULT_SMOKE_MAX = 16;
    public static final int MIN_SMOKE = 1;
    public static final int MAX_SMOKE = 60;

    public static int smokeMax(SharedPreferences p) {
        int v = p.getInt(SMOKE_MAX, DEFAULT_SMOKE_MAX);
        if (v < MIN_SMOKE + 1) v = MIN_SMOKE + 1;
        if (v > MAX_SMOKE) v = MAX_SMOKE;
        return v;
    }

    public static int smokeMin(SharedPreferences p) {
        int mx = smokeMax(p);
        int v = p.getInt(SMOKE_MIN, DEFAULT_SMOKE_MIN);
        if (v < MIN_SMOKE) v = MIN_SMOKE;
        if (v >= mx) v = mx - 1;
        return v;
    }

    public static int gapSec(SharedPreferences p) {
        int v = p.getInt(GAP_SEC, DEFAULT_GAP_SEC);
        if (v < MIN_GAP_SEC) v = MIN_GAP_SEC;
        if (v > MAX_GAP_SEC) v = MAX_GAP_SEC;
        return v;
    }
    public static final String FREE_RHYTHM = "free_rhythm"; // preset id in Rhythms (8 = custom)
    public static final String FREE_IN = "free_in";
    public static final String FREE_HOLD = "free_hold";
    public static final String FREE_OUT = "free_out";
    public static final String FREE_PAUSE = "free_pause";

    public static final String TRACKS = "tracks";
    public static final String MUSIC_RECENT = "music_recent"; // newline-separated URIs of recently played tracks
    public static final String ASKED_NOTIF = "asked_notif";
    public static final String PHASE_TICKS = "phase_ticks"; // quiet tick on phase changes, default off
    public static final String PHASE_TICK_STYLE = "phase_tick_style"; // 0 = soft C4/G3 (default), 1 = brighter C5/G4
    public static final String MANTRA_ON = "mantra_on"; // living mantra Я / МОГУ on the main screen, default on
    public static final String MANTRA_TEXT = "mantra_text"; // custom mantra, empty = default Я МОГУ
    public static final String HAPTIC_PHASES = "haptic_phases"; // soft vibration on inhale/exhale, default off
    public static final String KEEP_SCREEN_ON = "keep_screen_on"; // keep screen awake in the app, default on

    public static final float DEFAULT_BREATH_VOL = 0.8f;
    public static final float DEFAULT_MUSIC_VOL = 0.7f;
    public static final int DEFAULT_MODE = 6;

    private Prefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
