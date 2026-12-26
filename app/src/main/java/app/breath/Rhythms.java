package app.breath;

import android.content.SharedPreferences;

/**
 * Free-mode breathing rhythms: presets (in / hold / out / pause, seconds) and custom 4-phase rhythm.
 * Smoker mode keeps its own smoking-like rhythm (2-1-4 / 3-2-5 + pause from settings).
 */
public final class Rhythms {
    public static final int ID_CUSTOM = 8;
    public static final int COUNT = 9;
    public static final int DEFAULT_ID = 0;

    public static final int MIN_IN = 1, MAX_IN = 12;
    public static final int MIN_HOLD = 0, MAX_HOLD = 12;
    public static final int MIN_OUT = 1, MAX_OUT = 12;
    public static final int MIN_PAUSE = 0, MAX_PAUSE = 40;

    /** Presets in / hold / out / pause, seconds. */
    public static final int[][] TIMES = {
            {4, 4, 6, 5}, // 0 Успокоение 4-4-6
            {4, 4, 8, 5}, // 1 Расслабление 4-4-8
            {4, 4, 4, 4}, // 2 Коробка 4-4-4-4
            {4, 7, 8, 0}, // 3 Сон 4-7-8
            {5, 0, 5, 0}, // 4 Когерентное 5-5
            {4, 0, 6, 0}, // 5 Выдох длиннее 4-0-6
            {4, 0, 8, 0}, // 6 Выдох длиннее 4-0-8
            {2, 0, 2, 0}, // 7 Бодрое утро 2-0-2
    };

    public static int titleRes(int id) {
        switch (id) {
            case 0: return R.string.rhythm_0_title;
            case 1: return R.string.rhythm_1_title;
            case 2: return R.string.rhythm_2_title;
            case 3: return R.string.rhythm_3_title;
            case 4: return R.string.rhythm_4_title;
            case 5: return R.string.rhythm_5_title;
            case 6: return R.string.rhythm_6_title;
            case 7: return R.string.rhythm_7_title;
            default: return R.string.rhythm_custom_title;
        }
    }

    public static int formulaRes(int id) {
        switch (id) {
            case 0: return R.string.rhythm_0_formula;
            case 1: return R.string.rhythm_1_formula;
            case 2: return R.string.rhythm_2_formula;
            case 3: return R.string.rhythm_3_formula;
            case 4: return R.string.rhythm_4_formula;
            case 5: return R.string.rhythm_5_formula;
            case 6: return R.string.rhythm_6_formula;
            case 7: return R.string.rhythm_7_formula;
            default: return R.string.rhythm_custom_formula;
        }
    }

    public static int aboutRes(int id) {
        switch (id) {
            case 0: return R.string.rhythm_0_about;
            case 1: return R.string.rhythm_1_about;
            case 2: return R.string.rhythm_2_about;
            case 3: return R.string.rhythm_3_about;
            case 4: return R.string.rhythm_4_about;
            case 5: return R.string.rhythm_5_about;
            case 6: return R.string.rhythm_6_about;
            case 7: return R.string.rhythm_7_about;
            default: return R.string.rhythm_custom_about;
        }
    }

    /** Cycle length in milliseconds for rhythm {in, hold, out, pause}. */
    public static long cycleMs(int[] r) {
        return (r[0] + r[1] + r[2] + r[3]) * 1000L;
    }

    /** 0 = inhale, 1 = hold, 2 = exhale, 3 = pause. */
    public static int phaseAt(long elapsedMs, int[] r) {
        long cycle = cycleMs(r);
        if (cycle <= 0) return 0;
        long pos = elapsedMs % cycle;
        if (pos < 0) pos += cycle;
        long in = r[0] * 1000L;
        long hold = r[1] * 1000L;
        long out = r[2] * 1000L;
        if (pos < in) return 0;
        if (pos < in + hold) return 1;
        if (pos < in + hold + out) return 2;
        return 3;
    }

    public static String formulaOf(int[] r) {
        return r[0] + "-" + r[1] + "-" + r[2];
    }

    public static int freeRhythmId(SharedPreferences p) {
        int id = p.getInt(Prefs.FREE_RHYTHM, DEFAULT_ID);
        if (id < 0 || id >= COUNT) id = DEFAULT_ID;
        return id;
    }

    public static int[] freeRhythmTimes(SharedPreferences p) {
        int id = freeRhythmId(p);
        if (id != ID_CUSTOM) return TIMES[id];
        int in = clamp(p.getInt(Prefs.FREE_IN, 4), MIN_IN, MAX_IN);
        int hold = clamp(p.getInt(Prefs.FREE_HOLD, 4), MIN_HOLD, MAX_HOLD);
        int out = clamp(p.getInt(Prefs.FREE_OUT, 6), MIN_OUT, MAX_OUT);
        int pause = clamp(p.getInt(Prefs.FREE_PAUSE, 5), MIN_PAUSE, MAX_PAUSE);
        return new int[]{in, hold, out, pause};
    }

    /** Smoker-mode styles (in / hold / out, seconds); pause between puffs comes from settings. */
    public static final int[][] SMOKE_STYLES = {
            {2, 1, 4}, // 0 обычная затяжка 2-1-4
            {3, 2, 5}, // 1 глубокая затяжка 3-2-5
    };

    /** Active rhythm: smoker uses 2-1-4 / 3-2-5 + pause from settings; free uses selected preset/custom. */
    public static int[] activeRhythm(SharedPreferences p) {
        if (p.getInt(Prefs.MODE, BreathService.MODE_FREE) == BreathService.MODE_SMOKE) {
            int[] s = SMOKE_STYLES[Prefs.smokeStyle(p)];
            return new int[]{s[0], s[1], s[2], Prefs.gapSec(p)};
        }
        return freeRhythmTimes(p);
    }

    private static int clamp(int v, int lo, int hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }

    private Rhythms() {
    }
}
