package app.breath;

import android.Manifest;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.documentfile.provider.DocumentFile;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends AppCompatActivity
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String STATE_QUIET_SHOWN = "quiet_shown";
    public static final String EXTRA_CRAVING = "open_craving";
    public static final long CRAVING_DURATION_MS = 180_000L;
    // 12 tips × 15 s = 180 s: four equal 45 s stages, three tips per stage.
    private static final long CRAVING_TIP_MS = 15_000L;
    private static final float[] CRAVING_STAGE_BOUNDS = {0f, 0.25f, 0.5f, 0.75f, 1f};

    private SharedPreferences prefs;
    private BreathView breathView;
    private BreathAuraView auraView;
    private BreathAuraView quietAuraView;
    private CigaretteView cigaretteView;
    private TextView tvStatus;
    private TextView tvToday;
    private TextView tvCountdown;
    private TextView tvTracks;
    private TextView tvNoSmoke;
    private boolean mantraTicking = false;
    private ImageButton btnQuiet;
    private FrameLayout quietOverlay;
    private BreathView quietBreathView;
    private TextView quietMantra;
    private TextView quietPhase;
    private CigaretteView quietCigaretteView;
    private ImageButton btnQuietLock;
    private boolean quietShown = false;
    private boolean restoreQuietOnResume = false;
    private String mantraStatic = "Я МОГУ";
    private String mantraInhale = "Я";
    private String mantraExhale = "МОГУ";
    private TextView settingsMantraValue;
    private MaterialButton btnBreath;
    private MaterialButton btnExtra;
    private MaterialButton btnMusic;
    private MaterialButton btnCraving;
    private FrameLayout cravingOverlay;
    private LinearLayout cravingRunBox;
    private LinearLayout cravingDoneBox;
    private CravingWaveView cravingWave;
    private TextView cravingStageView;
    private TextView cravingTimerView;
    private TextView cravingPhaseView;
    private LinearLayout cravingTipCard;
    private TextView cravingEyebrow;
    private TextView tvTip;
    private TextView tvTipCounter;
    private TipTimerView tipTimer;
    private TextView cravingPlanRow;
    private TextView cravingPlanReminder;
    private MaterialButton btnCravingDone;
    private MaterialButton btnCravingAgain;
    private BottomSheetDialog planSheet;
    private TextView planSheetTitle;
    private TextView planMyTitle;
    private ChipGroup planCustomGroup;
    private Chip planChipBreath;
    private Chip planChipCraving;
    private Chip planChipWater;
    private Chip planChipDistract;
    private Chip planChipOnce;
    private Chip planChipKeep;
    private MaterialButton btnPlanSave;
    private MaterialButton btnPlanRemove;
    private final List<Chip> planCustomChips = new ArrayList<>();
    private boolean planSheetLoading = false;
    private String planSelectedKey = null;
    private String planSelectedScope = "once";
    private boolean planOnceShownThisSession = false;
    private String planShownAtStartKey = "";
    private static final String[] CRAVING_PLAN_KEYS = {"breath", "craving", "water", "distract"};
    private static final int[] CRAVING_PLAN_LABEL_RES = {
            R.string.craving_plan_breath, R.string.craving_plan_craving,
            R.string.craving_plan_water, R.string.craving_plan_distract};
    private TextView settingsCravingWordValue;
    private TextView settingsSoundValue;
    private TextView settingsSoundDesc;
    private String[] cravingTips = new String[0];
    private final int[] cravingTipGroupStart = new int[4];
    private final int[] cravingTipGroupCount = new int[4];
    private int cravingStageIdx = -1;
    private int tipIndex = 0;
    private int tipPlanIdx = -1;
    private long tipSlotStartMs = -1L;
    private boolean cravingActive = false;
    private int cravingStage = 0;
    private long cravingStartEl = 0L;
    private boolean cravingPrevBreathOn = false;
    private MaterialButton btnMode6;
    private MaterialButton btnMode8;
    private MaterialButton btnRhythm;
    private ImageButton btnSmokerSettings;
    private MaterialButtonToggleGroup modeGroup;
    private MaterialButtonToggleGroup modeSwitch;
    private Slider sliderBreath;
    private Slider sliderMusic;

    private ImageButton btnPrev;
    private ImageButton btnPlayPause;
    private ImageButton btnNext;
    private ImageButton btnRepeat;
    private SeekBar seekBar;
    private TextView tvTrackTitle;
    private TextView tvTime;
    private ImageButton btnExclude;
    private List<String> knownExcluded;
    private Snackbar excludeSnackbar;

    private Slider sliderMedia;
    private View blockShield;
    private ImageButton btnLock;
    private View cravingShield;
    private ImageButton btnCravingLock;
    private Snackbar lockSnackbar;
    private Vibrator vibrator;
    private boolean lungsVibrating = false;
    private ImageButton btnStop;
    private ImageButton btnSettings;
    private AudioManager audioManager;
    private boolean mediaTouching = false;

    private boolean updating = false;
    private boolean lockRequestPending = false;
    private boolean quietLockAwaitingResult = false;
    private long stopLockGuardUntil = 0L;
    private boolean pendingMusicStart = false;
    private boolean seeking = false;
    private boolean resumed = false;
    private boolean askingExact = false;
    private boolean askedExactThisSession = false;
    private AlertDialog settingsDialog;
    private TextView settingsWarnNotif;
    private TextView settingsWarnExact;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable uiTicker = new Runnable() {
        @Override
        public void run() {
            updateSmokeUi();
            updateStatus();
            updatePlayerUi();
            updateMediaVolumeUi();
            updateCravingUi();
            if (lockRequestPending || prefs.getBoolean(Prefs.QUIET_LOCKED, false)
                    || isLockTaskActive()) {
                reconcileQuietLockState();
            }
            uiHandler.postDelayed(this, 400);
        }
    };

    private final Runnable mantraTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!updateMantra()) {
                mantraTicking = false;
                return;
            }
            uiHandler.postDelayed(this, 50);
        }
    };

    private final Runnable lockSyncRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileQuietLockState();
        }
    };

    private final Runnable lockPendingTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            lockRequestPending = false;
            reconcileQuietLockState();
        }
    };

    private final Runnable quietLockOnHintRunnable = new Runnable() {
        @Override
        public void run() {
            if (prefs.getBoolean(Prefs.QUIET_LOCKED, false)) {
                showLockHint(R.string.quiet_lock_on_hint);
            }
        }
    };

    private final ActivityResultLauncher<Uri> folderPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) {
                    pendingMusicStart = false;
                    return;
                }
                try {
                    getContentResolver().takePersistableUriPermission(
                            uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                scanFolder(uri);
            });

    private final ActivityResultLauncher<String> notifPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        prefs = Prefs.get(this);
        if (prefs.contains(Prefs.LEGACY_CRAVING_LOG)) {
            prefs.edit().remove(Prefs.LEGACY_CRAVING_LOG).apply();
        }
        if (prefs.contains("craving_haptic")) {
            prefs.edit().remove("craving_haptic").apply();
        }
        int removedStyle = prefs.getInt(Prefs.SOUND_STYLE, 0);
        if (removedStyle == 4 || removedStyle == 5 || removedStyle == 6 || removedStyle == 14) {
            prefs.edit().putInt(Prefs.SOUND_STYLE, 0).apply();
        }
        if (!prefs.getBoolean(Prefs.REMINDERS_DEFAULT_MIGRATED, false)) {
            // Reminders are off by default now: turn them off once for existing installs too.
            prefs.edit()
                    .putBoolean(Prefs.REMINDERS_ON, false)
                    .putBoolean(Prefs.REMINDERS_DEFAULT_MIGRATED, true)
                    .apply();
        }
        Prefs.migrateSmokeRhythm(prefs);
        restoreQuietOnResume = savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_QUIET_SHOWN, false);
        loadMantra();
        breathView = findViewById(R.id.breathView);
        auraView = findViewById(R.id.auraView);
        quietAuraView = findViewById(R.id.quietAuraView);
        auraView.setCenterBias(0.30f);
        quietAuraView.setCenterBias(0.42f);
        cigaretteView = findViewById(R.id.cigaretteView);
        tvStatus = findViewById(R.id.tvStatus);
        tvToday = findViewById(R.id.tvToday);
        tvToday.setOnClickListener(v -> showTodayTime());
        tvCountdown = findViewById(R.id.tvCountdown);
        tvTracks = findViewById(R.id.tvTracks);
        tvNoSmoke = findViewById(R.id.tvNoSmoke);
        btnQuiet = findViewById(R.id.btnQuiet);
        quietOverlay = findViewById(R.id.quietOverlay);
        quietBreathView = findViewById(R.id.quietBreathView);
        quietMantra = findViewById(R.id.quietMantra);
        quietPhase = findViewById(R.id.quietPhase);
        tvNoSmoke.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        quietMantra.setAutoSizeTextTypeUniformWithConfiguration(11, 20, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        quietCigaretteView = findViewById(R.id.quietCigaretteView);
        btnQuietLock = findViewById(R.id.btnQuietLock);
        btnQuietLock.setOnClickListener(v -> toggleQuietLock());
        btnQuiet.setOnClickListener(v -> {
            if (isActiveBreath()) {
                enterQuietMode();
            } else {
                Toast.makeText(this, R.string.quiet_screen_need_breath, Toast.LENGTH_SHORT).show();
            }
        });
        quietOverlay.setOnClickListener(v -> {
            if (!prefs.getBoolean(Prefs.QUIET_LOCKED, false)) exitQuietMode();
        });
        btnBreath = findViewById(R.id.btnBreath);
        btnExtra = findViewById(R.id.btnExtra);
        btnMusic = findViewById(R.id.btnMusic);
        btnCraving = findViewById(R.id.btnCraving);
        cravingOverlay = findViewById(R.id.cravingOverlay);
        cravingRunBox = findViewById(R.id.cravingRunBox);
        cravingDoneBox = findViewById(R.id.cravingDoneBox);
        cravingShield = findViewById(R.id.cravingShield);
        btnCravingLock = findViewById(R.id.btnCravingLock);
        btnCravingLock.setOnClickListener(v -> toggleLock());
        cravingWave = findViewById(R.id.cravingWave);
        cravingStageView = findViewById(R.id.cravingStage);
        cravingTimerView = findViewById(R.id.cravingTimer);
        try {
            android.graphics.Typeface loraSemi = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.lora_semibold);
            android.graphics.Typeface loraMed = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.lora_medium);
            if (loraSemi != null) {
                ((TextView) findViewById(R.id.cravingTitle)).setTypeface(loraSemi);
                ((TextView) findViewById(R.id.cravingDoneTitle)).setTypeface(loraSemi);
            }
            if (loraMed != null) {
                cravingTimerView.setTypeface(loraMed);
            }
        } catch (Exception e) {
            Log.w("MainActivity", "lora font: " + e);
        }
        cravingPhaseView = findViewById(R.id.cravingPhase);
        cravingTipCard = findViewById(R.id.cravingTipCard);
        tvTip = findViewById(R.id.tvTip);
        cravingEyebrow = findViewById(R.id.cravingEyebrow);
        tvTipCounter = findViewById(R.id.tvTipCounter);
        tipTimer = findViewById(R.id.tipTimer);
        cravingPlanRow = findViewById(R.id.cravingPlanRow);
        cravingPlanRow.setOnClickListener(v -> showPlanSheet());
        cravingPlanReminder = findViewById(R.id.cravingPlanReminder);
        cravingPlanReminder.setOnClickListener(v -> showPlanSheet());
        btnCravingDone = findViewById(R.id.btnCravingDone);
        btnCravingAgain = findViewById(R.id.btnCravingAgain);
        buildCravingTips();
        btnMode6 = findViewById(R.id.btnMode6);
        btnMode8 = findViewById(R.id.btnMode8);
        btnRhythm = findViewById(R.id.btnRhythm);
        btnSmokerSettings = findViewById(R.id.btnSmokerSettings);
        modeGroup = findViewById(R.id.modeGroup);
        modeSwitch = findViewById(R.id.modeSwitch);
        sliderBreath = findViewById(R.id.sliderBreath);
        sliderMusic = findViewById(R.id.sliderMusic);
        sliderMedia = findViewById(R.id.sliderMedia);
        blockShield = findViewById(R.id.blockShield);
        btnLock = findViewById(R.id.btnLock);
        btnStop = findViewById(R.id.btnStop);
        btnSettings = findViewById(R.id.btnSettings);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        setupMediaSlider();

        btnPrev = findViewById(R.id.btnPrev);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnNext = findViewById(R.id.btnNext);
        btnRepeat = findViewById(R.id.btnRepeat);
        seekBar = findViewById(R.id.seekBar);
        tvTrackTitle = findViewById(R.id.tvTrackTitle);
        tvTime = findViewById(R.id.tvTime);
        btnExclude = findViewById(R.id.btnExclude);

        View root = findViewById(R.id.rootFrame);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), bars.top, v.getPaddingRight(), bars.bottom);
            return insets;
        });

        btnBreath.setOnClickListener(v -> onBreathButtonClick());
        btnExtra.setOnClickListener(v -> {
            BreathService.smoke(this, BreathService.ACTION_SMOKE_EXTRA);
            refreshUi();
        });
        btnMusic.setOnClickListener(v -> toggleMusic());
        btnCraving.setOnClickListener(v -> beginCravingSession());
        findViewById(R.id.btnCravingAbort).setOnClickListener(v -> abortCraving());
        btnCravingDone.setOnClickListener(v -> closeCraving());
        btnCravingAgain.setOnClickListener(v -> {
            closeCraving();
            uiHandler.postDelayed(this::beginCravingSession, 280);
        });
        findViewById(R.id.btnTipPrev).setOnClickListener(v -> manualTip(-1));
        findViewById(R.id.btnTipNext).setOnClickListener(v -> manualTip(1));
        final float[] tipDown = new float[2];
        cravingTipCard.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tipDown[0] = ev.getX();
                    tipDown[1] = ev.getY();
                    return true;
                case MotionEvent.ACTION_UP: {
                    float dx = ev.getX() - tipDown[0];
                    float dy = ev.getY() - tipDown[1];
                    float slop = 48f * getResources().getDisplayMetrics().density;
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        manualTip(dx < 0 ? 1 : -1);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return false;
        });
        findViewById(R.id.btnPick).setOnClickListener(v -> openFolderPicker(false));
        btnExclude.setOnClickListener(v ->
                BreathService.control(this, BreathService.ACTION_MUSIC_EXCLUDE, -1));
        tvTracks.setOnClickListener(v -> showExcludedSheet());

        btnPrev.setOnClickListener(v -> BreathService.control(this, BreathService.ACTION_MUSIC_PREV, -1));
        btnNext.setOnClickListener(v -> BreathService.control(this, BreathService.ACTION_MUSIC_NEXT, -1));
        btnPlayPause.setOnClickListener(v -> BreathService.control(this, BreathService.ACTION_MUSIC_TOGGLE, -1));
        btnRepeat.setOnClickListener(v -> {
            boolean on = !prefs.getBoolean(Prefs.REPEAT_ONE, false);
            prefs.edit().putBoolean(Prefs.REPEAT_ONE, on).apply();
            refreshUi();
        });
        btnLock.setOnClickListener(v -> toggleLock());
        breathView.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (canLungsVibrate() && breathView.hitLungs(ev.getX(), ev.getY())) {
                        startLungsVibration();
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_MOVE:
                    return lungsVibrating;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (lungsVibrating) {
                        stopLungsVibration();
                        return true;
                    }
                    return false;
                default:
                    return lungsVibrating;
            }
        });
        btnStop.setOnClickListener(v -> stopEverything());
        btnSettings.setOnClickListener(v -> showSettingsDialog());
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    tvTime.setText(fmtTime(progress) + " / " + fmtTime(sb.getMax()));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                BreathService.control(MainActivity.this, BreathService.ACTION_MUSIC_SEEK, sb.getProgress());
                updatePlayerUi();
            }
        });

        modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || updating) return;
            int newStyle = checkedId == R.id.btnMode8 ? 1 : 0;
            if (Prefs.smokeStyle(prefs) != newStyle) {
                prefs.edit().putInt(Prefs.SMOKE_STYLE, newStyle).apply();
            }
        });

        btnRhythm.setOnClickListener(v -> showRhythmDialog());
        btnSmokerSettings.setOnClickListener(v -> showSmokerSettingsDialog());

        modeSwitch.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || updating) return;
            int newMode = checkedId == R.id.btnSmoke
                    ? BreathService.MODE_SMOKE : BreathService.MODE_FREE;
            int cur = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
            if (cur == newMode) return;
            SharedPreferences.Editor ed = prefs.edit().putInt(Prefs.MODE, newMode);
            if (newMode == BreathService.MODE_SMOKE) {
                ed.putBoolean(Prefs.BREATH_ON, false);
            }
            ed.apply();
            BreathService.sync(this);
            SmokeReminders.onModeChanged(this);
            refreshUi();
        });

        sliderBreath.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            prefs.edit().putFloat(Prefs.BREATH_VOL, value).apply();
        });
        sliderMusic.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            prefs.edit().putFloat(Prefs.MUSIC_VOL, value).apply();
        });

        maybeAskNotifications();
        refreshUi();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_CRAVING, false)) {
            getIntent().removeExtra(EXTRA_CRAVING);
            uiHandler.post(this::beginCravingSession);
        }
    }

    private void maybeAskNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean(Prefs.ASKED_NOTIF, false)) {
            prefs.edit().putBoolean(Prefs.ASKED_NOTIF, true).apply();
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void toggleBreath() {
        boolean on = !prefs.getBoolean(Prefs.BREATH_ON, false);
        prefs.edit().putBoolean(Prefs.BREATH_ON, on).apply();
        BreathService.sync(this);
        refreshUi();
    }

    private void onBreathButtonClick() {
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        if (mode != BreathService.MODE_SMOKE) {
            toggleBreath();
            return;
        }
        int state = effectiveSmokeState();
        if (state == BreathService.SMOKE_IDLE) {
            BreathService.smoke(this, BreathService.ACTION_SMOKE_READY);
        } else if (state == BreathService.SMOKE_RUNNING
                && prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0) >= Prefs.smokeMin(prefs)) {
            BreathService.smoke(this, BreathService.ACTION_SMOKE_FINISH);
        }
        refreshUi();
    }

    private void toggleMusic() {
        boolean on = prefs.getBoolean(Prefs.MUSIC_ON, false);
        if (!on) {
            if (rawTrackCount() == 0) {
                openFolderPicker(true);
                return;
            }
            if (trackCount() == 0) {
                Toast.makeText(this, R.string.tracks_all_excluded_hint, Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.edit().putBoolean(Prefs.MUSIC_ON, true).apply();
        } else {
            prefs.edit()
                    .putBoolean(Prefs.MUSIC_ON, false)
                    .putBoolean(Prefs.MUSIC_PAUSED, false)
                    .apply();
        }
        BreathService.sync(this);
        refreshUi();
    }

    private void openFolderPicker(boolean startAfter) {
        pendingMusicStart = startAfter;
        folderPicker.launch(null);
    }

    private void scanFolder(Uri treeUri) {
        final boolean startAfter = pendingMusicStart;
        pendingMusicStart = false;
        final Context app = getApplicationContext();
        new Thread(() -> {
            List<String[]> entries = new ArrayList<>();
            try {
                DocumentFile root = DocumentFile.fromTreeUri(app, treeUri);
                if (root != null) collectAudio(root, entries, 0);
            } catch (Exception ignored) {
            }
            entries.sort((a, b) -> a[0].compareToIgnoreCase(b[0]));
            final int count = entries.size();
            if (count > 0) {
                StringBuilder sb = new StringBuilder();
                Set<String> scanned = new HashSet<>();
                for (String[] e : entries) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(e[1]);
                    scanned.add(e[1]);
                }
                // Exclusions belong to the chosen folder: drop ones that are not in it.
                StringBuilder keep = new StringBuilder();
                for (String ex : readExcluded()) {
                    if (scanned.contains(ex)) {
                        if (keep.length() > 0) keep.append('\n');
                        keep.append(ex);
                    }
                }
                SharedPreferences.Editor ed = Prefs.get(app).edit().putString(Prefs.TRACKS, sb.toString());
                if (keep.length() == 0) {
                    ed.remove(Prefs.MUSIC_EXCLUDED);
                } else {
                    ed.putString(Prefs.MUSIC_EXCLUDED, keep.toString());
                }
                if (startAfter) ed.putBoolean(Prefs.MUSIC_ON, true);
                ed.apply();
                BreathService.sync(app);
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (count == 0) {
                    Toast.makeText(MainActivity.this, R.string.no_audio_found, Toast.LENGTH_SHORT).show();
                }
                refreshUi();
            });
        }, "folder-scan").start();
    }

    private void collectAudio(DocumentFile dir, List<String[]> out, int depth) {
        if (depth > 8 || out.size() >= 2000) return;
        DocumentFile[] files;
        try {
            files = dir.listFiles();
        } catch (Exception e) {
            return;
        }
        for (DocumentFile f : files) {
            if (out.size() >= 2000) return;
            try {
                if (f.isDirectory()) {
                    collectAudio(f, out, depth + 1);
                } else if (f.isFile()) {
                    String name = f.getName();
                    if (name != null && isAudio(f, name)) {
                        out.add(new String[]{name, f.getUri().toString()});
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean isAudio(DocumentFile f, String name) {
        try {
            String type = f.getType();
            if (type != null && type.startsWith("audio/")) return true;
        } catch (Exception ignored) {
        }
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".mp3") || lower.endsWith(".flac") || lower.endsWith(".m4a")
                || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".opus")
                || lower.endsWith(".wav") || lower.endsWith(".wma") || lower.endsWith(".amr")
                || lower.endsWith(".mka");
    }

    private int rawTrackCount() {
        String raw = prefs.getString(Prefs.TRACKS, "");
        if (raw == null || raw.isEmpty()) return 0;
        int n = 0;
        for (String s : raw.split("\n")) {
            if (!s.isEmpty()) n++;
        }
        return n;
    }

    private List<String> readExcluded() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(Prefs.MUSIC_EXCLUDED, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        }
        return out;
    }

    /** Tracks allowed to play: folder scan minus the exclusion list. */
    private int trackCount() {
        int raw = rawTrackCount();
        if (raw == 0) return 0;
        List<String> excluded = readExcluded();
        if (excluded.isEmpty()) return raw;
        int n = 0;
        for (String s : prefs.getString(Prefs.TRACKS, "").split("\n")) {
            if (!s.isEmpty() && !excluded.contains(s)) n++;
        }
        return n;
    }

    private void removeExcluded(String uriStr) {
        List<String> excluded = readExcluded();
        if (!excluded.remove(uriStr)) return;
        if (excluded.isEmpty()) {
            prefs.edit().remove(Prefs.MUSIC_EXCLUDED).apply();
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < excluded.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append(excluded.get(i));
            }
            prefs.edit().putString(Prefs.MUSIC_EXCLUDED, sb.toString()).apply();
        }
        Log.i("BreathService", "music unexclude");
        BreathService.sync(this);
        refreshUi();
    }

    private int selectableItemBackground() {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            return tv.resourceId;
        }
        return 0;
    }

    private String trackTitleForUri(String uriStr) {
        try {
            Uri uri = Uri.parse(uriStr);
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
            }
            String seg = uri.getLastPathSegment();
            if (seg != null) {
                seg = Uri.decode(seg);
                int slash = seg.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < seg.length()) seg = seg.substring(slash + 1);
                int dot = seg.lastIndexOf('.');
                if (dot > 0) seg = seg.substring(0, dot);
                if (!seg.isEmpty()) return seg;
            }
        } catch (Exception ignored) {
        }
        return getString(R.string.track_untitled);
    }

    private void showExcludeSnackbar(String uriStr) {
        if (excludeSnackbar != null) excludeSnackbar.dismiss();
        excludeSnackbar = Snackbar.make(findViewById(R.id.rootFrame),
                        getString(R.string.excluded_snackbar, trackTitleForUri(uriStr)),
                        Snackbar.LENGTH_LONG)
                .setAction(R.string.excluded_return, v -> removeExcluded(uriStr));
        excludeSnackbar.setBackgroundTint(ContextCompat.getColor(this, R.color.surface));
        excludeSnackbar.setTextColor(ContextCompat.getColor(this, R.color.text));
        excludeSnackbar.setActionTextColor(ContextCompat.getColor(this, R.color.accent));
        excludeSnackbar.show();
    }

    private void showExcludedSheet() {
        final List<String> excluded = readExcluded();
        if (excluded.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(10 * d), Math.round(24 * d), Math.round(20 * d));
        scroll.addView(box);

        android.graphics.drawable.GradientDrawable handleBg =
                new android.graphics.drawable.GradientDrawable();
        handleBg.setColor(ContextCompat.getColor(this, R.color.stroke));
        handleBg.setCornerRadius(2 * d);
        View handle = new View(this);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                Math.round(32 * d), Math.round(4 * d));
        hlp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = Math.round(14 * d);
        box.addView(handle, hlp);

        TextView title = new TextView(this);
        title.setText(R.string.excluded_tracks_title);
        title.setTextSize(18);
        title.setTextColor(ContextCompat.getColor(this, R.color.text));
        box.addView(title);

        TextView hint = new TextView(this);
        hint.setText(R.string.excluded_tracks_hint);
        hint.setTextSize(12);
        hint.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        hint.setLineSpacing(0f, 1.12f);
        hint.setPadding(0, Math.round(4 * d), 0, Math.round(8 * d));
        box.addView(hint);

        final BottomSheetDialog dlg = new BottomSheetDialog(this);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);

        for (final String uriStr : excluded) {
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Math.round(48 * d));

            TextView name = new TextView(this);
            name.setText(trackTitleForUri(uriStr));
            name.setTextSize(15);
            name.setTextColor(ContextCompat.getColor(this, R.color.text));
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView ret = new TextView(this);
            ret.setText(R.string.excluded_return);
            ret.setTextSize(14);
            ret.setTextColor(ContextCompat.getColor(this, R.color.accent));
            ret.setGravity(android.view.Gravity.CENTER);
            ret.setMinimumHeight(Math.round(48 * d));
            ret.setPadding(Math.round(12 * d), 0, 0, 0);
            int bg = selectableItemBackground();
            if (bg != 0) ret.setBackgroundResource(bg);
            ret.setOnClickListener(v -> {
                removeExcluded(uriStr);
                list.removeView(row);
                if (readExcluded().isEmpty()) {
                    dlg.dismiss();
                    Toast.makeText(this, R.string.excluded_all_returned, Toast.LENGTH_SHORT).show();
                }
            });
            row.addView(ret);
            list.addView(row);
        }
        dlg.setContentView(scroll);
        dlg.show();
    }

    private int effectiveSmokeState() {
        int st = prefs.getInt(Prefs.SMOKE_STATE, BreathService.SMOKE_IDLE);
        if (st == BreathService.SMOKE_COOLDOWN) {
            long until = prefs.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
            if (System.currentTimeMillis() >= until) {
                return BreathService.SMOKE_IDLE;
            }
        }
        return st;
    }

    private void styleToggle(MaterialButton b, boolean on) {
        int accent = ContextCompat.getColor(this, R.color.accent);
        int bg = ContextCompat.getColor(this, R.color.bg);
        int text = ContextCompat.getColor(this, R.color.text);
        int surface = ContextCompat.getColor(this, R.color.surface);
        int stroke = ContextCompat.getColor(this, R.color.stroke);
        if (on) {
            b.setBackgroundTintList(ColorStateList.valueOf(accent));
            b.setTextColor(bg);
            b.setIconTint(ColorStateList.valueOf(bg));
            b.setStrokeColor(ColorStateList.valueOf(accent));
            b.setStrokeWidth(0);
        } else {
            b.setBackgroundTintList(ColorStateList.valueOf(surface));
            b.setTextColor(text);
            b.setIconTint(ColorStateList.valueOf(text));
            b.setStrokeColor(ColorStateList.valueOf(stroke));
            b.setStrokeWidth(Math.round(getResources().getDisplayMetrics().density));
        }
    }

    private void refreshUi() {
        loadMantra();
        updating = true;
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        int smokeStyle = Prefs.smokeStyle(prefs);
        float bv = prefs.getFloat(Prefs.BREATH_VOL, Prefs.DEFAULT_BREATH_VOL);
        float mv = prefs.getFloat(Prefs.MUSIC_VOL, Prefs.DEFAULT_MUSIC_VOL);
        int count = trackCount();
        int rawCount = rawTrackCount();
        int excludedCount = readExcluded().size();

        btnMusic.setIconResource(musicOn ? R.drawable.ic_pause : R.drawable.ic_play);
        styleToggle(btnMusic, musicOn);

        modeSwitch.check(mode == BreathService.MODE_SMOKE ? R.id.btnSmoke : R.id.btnFree);
        modeGroup.check(smokeStyle == 1 ? R.id.btnMode8 : R.id.btnMode6);
        int rhythmId = Rhythms.freeRhythmId(prefs);
        btnRhythm.setText(getString(R.string.rhythm_button,
                getString(Rhythms.titleRes(rhythmId)),
                getString(Rhythms.formulaRes(rhythmId))));

        float bvRounded = Math.round(bv * 20f) / 20f;
        if (Math.abs(sliderBreath.getValue() - bvRounded) > 0.001f) {
            sliderBreath.setValue(bvRounded);
        }
        float mvRounded = Math.round(mv * 20f) / 20f;
        if (Math.abs(sliderMusic.getValue() - mvRounded) > 0.001f) {
            sliderMusic.setValue(mvRounded);
        }

        if (rawCount == 0) {
            tvTracks.setText(R.string.tracks_none);
            tvTracks.setClickable(false);
            tvTracks.setFocusable(false);
        } else if (excludedCount > 0) {
            String shortPart = getResources().getQuantityString(R.plurals.tracks_excluded_short,
                    excludedCount, excludedCount);
            String full = getString(R.string.tracks_count_excluded, count, shortPart);
            SpannableString ss = new SpannableString(full);
            int sep = full.indexOf(" · " + shortPart);
            if (sep >= 0) {
                ss.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, R.color.accent)),
                        sep, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            tvTracks.setText(ss);
            tvTracks.setClickable(true);
            tvTracks.setFocusable(true);
        } else {
            tvTracks.setText(getString(R.string.tracks_count, count));
            tvTracks.setClickable(false);
            tvTracks.setFocusable(false);
        }

        updating = false;
        applyLock();
        updateSmokeUi();
        updateStatus();
        updatePlayerUi();
        updateMediaVolumeUi();
    }

    private void setupMediaSlider() {
        if (audioManager != null) {
            int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int cur = Math.min(max, Math.max(0, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)));
            sliderMedia.setValueFrom(0f);
            sliderMedia.setValueTo(max);
            sliderMedia.setStepSize(1f);
            sliderMedia.setValue(cur);
        }
        sliderMedia.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser || audioManager == null) return;
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(value), 0);
            } catch (Exception ignored) {
            }
        });
        sliderMedia.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
                mediaTouching = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                mediaTouching = false;
            }
        });
    }

    private void updateMediaVolumeUi() {
        if (audioManager == null || mediaTouching) return;
        int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        int cur = Math.min(max, Math.max(0, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)));
        if (Math.round(sliderMedia.getValueTo()) != max) {
            sliderMedia.setValueTo(max);
            sliderMedia.setValue(cur);
            return;
        }
        if (Math.abs(sliderMedia.getValue() - cur) > 0.01f) {
            sliderMedia.setValue(cur);
        }
    }

    private void applyLock() {
        boolean locked = prefs.getBoolean(Prefs.LOCKED, false);
        blockShield.setVisibility(locked ? View.VISIBLE : View.GONE);
        int icon = locked ? R.drawable.ic_lock : R.drawable.ic_lock_open;
        ColorStateList tint = ColorStateList.valueOf(ContextCompat.getColor(this,
                locked ? R.color.accent : R.color.muted));
        btnLock.setImageResource(icon);
        btnLock.setImageTintList(tint);
        if (btnCravingLock != null) {
            btnCravingLock.setImageResource(icon);
            btnCravingLock.setImageTintList(tint);
        }
        if (cravingShield != null) {
            cravingShield.setVisibility(locked ? View.VISIBLE : View.GONE);
        }
        applyQuietLock();
        applyKeepScreenOn();
    }

    /** Light lock (main screen and craving): app controls only, no system pinning. */
    private void toggleLock() {
        boolean locked = !prefs.getBoolean(Prefs.LOCKED, false);
        prefs.edit().putBoolean(Prefs.LOCKED, locked).apply();
        if (locked) stopLungsVibration();
        applyLock();
        showLockHint(locked ? R.string.lock_on_hint : R.string.lock_off_hint);
        Log.i("MainActivity", locked ? "lock on (app only)" : "lock off");
    }

    private void showLockHint(int textRes) {
        try {
            if (lockSnackbar != null) lockSnackbar.dismiss();
            lockSnackbar = Snackbar.make(findViewById(R.id.rootFrame), textRes,
                    Snackbar.LENGTH_LONG);
            lockSnackbar.setDuration(4000);
            lockSnackbar.setBackgroundTint(ContextCompat.getColor(this, R.color.surface));
            lockSnackbar.setTextColor(ContextCompat.getColor(this, R.color.text));
            lockSnackbar.show();
        } catch (Exception e) {
            Log.w("MainActivity", "lock hint failed: " + e);
        }
    }

    private boolean canLungsVibrate() {
        if (!prefs.getBoolean(Prefs.LUNGS_VIBRATE, false)) return false;
        if (quietShown || cravingActive) return false;
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        return mode == BreathService.MODE_FREE || mode == BreathService.MODE_SMOKE;
    }

    private void startLungsVibration() {
        if (lungsVibrating) return;
        if (vibrator == null) {
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE);
                if (vm != null) vibrator = vm.getDefaultVibrator();
            } else {
                vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            }
        }
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            VibrationEffect effect;
            if (vibrator.hasAmplitudeControl()) {
                long[] timings = {1, 80, 80, 80, 5000};
                int[] amps = {0, 35, 70, 105, 140};
                effect = VibrationEffect.createWaveform(timings, amps, 4);
            } else {
                effect = VibrationEffect.createWaveform(new long[]{0, 1000}, 0);
            }
            vibrator.vibrate(effect);
            lungsVibrating = true;
            Log.i("MainActivity", "lungs vibration on");
        } catch (Exception e) {
            Log.w("MainActivity", "lungs vibration failed: " + e);
        }
    }

    private void stopLungsVibration() {
        if (!lungsVibrating) return;
        lungsVibrating = false;
        try {
            if (vibrator != null) vibrator.cancel();
        } catch (Exception ignored) {
        }
        Log.i("MainActivity", "lungs vibration off");
    }

    /** Quiet full-screen lock: own state + own icons; pins the screen like before. */
    private void applyQuietLock() {
        if (btnQuietLock == null) return;
        boolean locked = prefs.getBoolean(Prefs.QUIET_LOCKED, false);
        btnQuietLock.setImageResource(locked
                ? R.drawable.ic_screen_lock : R.drawable.ic_screen_unlocked);
        btnQuietLock.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                locked ? R.color.accent : R.color.muted)));
    }

    private void toggleQuietLock() {
        if (prefs.getBoolean(Prefs.QUIET_LOCKED, false)) {
            requestQuietUnlock();
        } else {
            lockQuietSession();
        }
    }

    private void lockQuietSession() {
        stopLungsVibration();
        uiHandler.removeCallbacks(quietLockOnHintRunnable);
        quietLockAwaitingResult = true;
        prefs.edit().putBoolean(Prefs.QUIET_LOCKED, true).apply();
        if (!requestLockTask()) {
            prefs.edit().putBoolean(Prefs.QUIET_LOCKED, false).apply();
            quietLockAwaitingResult = false;
            showLockHint(R.string.quiet_lock_failed_hint);
        }
        applyQuietLock();
        applyKeepScreenOn();
        Log.i("MainActivity", "quiet lock on (pinning)");
    }

    private void requestQuietUnlock() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (isLockTaskActive() && km != null && km.isDeviceSecure()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.unlock_lock_title)
                    .setMessage(R.string.unlock_lock_message)
                    .setPositiveButton(R.string.unlock_lock_confirm, (d, w) -> unlockQuietSession())
                    .setNegativeButton(R.string.unlock_lock_stay, null)
                    .show();
        } else {
            unlockQuietSession();
        }
    }

    private void unlockQuietSession() {
        prefs.edit().putBoolean(Prefs.QUIET_LOCKED, false).apply();
        lockRequestPending = false;
        quietLockAwaitingResult = false;
        stopLockGuardUntil = SystemClock.elapsedRealtime() + 2500L;
        uiHandler.removeCallbacks(lockPendingTimeoutRunnable);
        uiHandler.removeCallbacks(lockSyncRunnable);
        uiHandler.removeCallbacks(quietLockOnHintRunnable);
        stopLockTaskSafely();
        applyQuietLock();
        applyKeepScreenOn();
        showLockHint(R.string.quiet_lock_off_hint);
    }

    private boolean isLockTaskActive() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        int state = am != null ? am.getLockTaskModeState() : ActivityManager.LOCK_TASK_MODE_NONE;
        return state == ActivityManager.LOCK_TASK_MODE_LOCKED
                || state == ActivityManager.LOCK_TASK_MODE_PINNED;
    }

    private void reconcileQuietLockState() {
        boolean active = isLockTaskActive();
        if (lockRequestPending && active) {
            lockRequestPending = false;
            uiHandler.removeCallbacks(lockPendingTimeoutRunnable);
            if (quietLockAwaitingResult) {
                quietLockAwaitingResult = false;
                scheduleQuietLockOnHint();
            }
        }
        boolean locked = prefs.getBoolean(Prefs.QUIET_LOCKED, false);
        LockStatePolicy.Action action = LockStatePolicy.decide(
                locked, active, lockRequestPending,
                SystemClock.elapsedRealtime(), stopLockGuardUntil);
        if (action == LockStatePolicy.Action.CLEAR_LOCK) {
            prefs.edit().putBoolean(Prefs.QUIET_LOCKED, false).apply();
            applyQuietLock();
            applyKeepScreenOn();
            Log.i("MainActivity", "quiet lock cleared: app is not pinned in system");
        } else if (action == LockStatePolicy.Action.RESTORE_LOCK) {
            prefs.edit().putBoolean(Prefs.QUIET_LOCKED, true).apply();
            applyQuietLock();
            applyKeepScreenOn();
            Log.i("MainActivity", "quiet lock restored: app is pinned in system");
            if (quietLockAwaitingResult) {
                quietLockAwaitingResult = false;
            }
            scheduleQuietLockOnHint();
        }
        if (quietLockAwaitingResult && !lockRequestPending && !active && hasWindowFocus()) {
            quietLockAwaitingResult = false;
            showLockHint(R.string.quiet_lock_failed_hint);
            Log.i("MainActivity", "quiet lock not confirmed: system pinning cancelled");
        }
    }

    private void scheduleQuietLockOnHint() {
        uiHandler.removeCallbacks(quietLockOnHintRunnable);
        uiHandler.postDelayed(quietLockOnHintRunnable, 1800L);
    }

    private boolean requestLockTask() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                int state = am.getLockTaskModeState();
                if (state == ActivityManager.LOCK_TASK_MODE_LOCKED
                        || state == ActivityManager.LOCK_TASK_MODE_PINNED) return true;
            }
            lockRequestPending = true;
            uiHandler.removeCallbacks(lockPendingTimeoutRunnable);
            uiHandler.postDelayed(lockPendingTimeoutRunnable, 3000L);
            startLockTask();
            Log.i("MainActivity", "startLockTask requested (quiet lock)");
            return true;
        } catch (Exception e) {
            lockRequestPending = false;
            uiHandler.removeCallbacks(lockPendingTimeoutRunnable);
            Log.w("MainActivity", "startLockTask failed: " + e);
            return false;
        }
    }

    private void stopLockTaskSafely() {
        try {
            if (isLockTaskActive()) {
                stopLockTask();
                Log.i("MainActivity", "stopLockTask (quiet unlock)");
            }
        } catch (Exception e) {
            Log.w("MainActivity", "stopLockTask failed: " + e);
        }
    }

    private void applyKeepScreenOn() {
        boolean keep = prefs.getBoolean(Prefs.KEEP_SCREEN_ON, true)
                || prefs.getBoolean(Prefs.LOCKED, false)
                || prefs.getBoolean(Prefs.QUIET_LOCKED, false)
                || cravingActive;
        if (keep) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void updateSmokeUi() {
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        boolean smoke = mode == BreathService.MODE_SMOKE;
        int state = smoke ? effectiveSmokeState() : BreathService.SMOKE_IDLE;
        boolean breathOn = prefs.getBoolean(Prefs.BREATH_ON, false);

        boolean lock = smoke && (state == BreathService.SMOKE_COUNTDOWN
                || state == BreathService.SMOKE_RUNNING);
        modeGroup.setVisibility(smoke ? View.VISIBLE : View.GONE);
        btnRhythm.setVisibility(smoke ? View.GONE : View.VISIBLE);
        btnSmokerSettings.setVisibility(smoke ? View.VISIBLE : View.GONE);
        btnMode6.setEnabled(!lock);
        btnMode8.setEnabled(!lock);
        int[] activeRhythm = Rhythms.activeRhythm(prefs);

        if (!smoke) {
            breathView.setBottomReserve(0);
            cigaretteView.setVisibility(View.GONE);
            quietCigaretteView.setVisibility(View.GONE);
            btnExtra.setVisibility(View.GONE);
            int gapRem = breathOn ? pauseRemaining(activeRhythm) : 0;
            if (gapRem > 0) {
                tvCountdown.setText(String.valueOf(gapRem));
                tvCountdown.setVisibility(View.VISIBLE);
            } else {
                tvCountdown.setVisibility(View.GONE);
            }
            btnBreath.setEnabled(true);
            btnBreath.setAlpha(1f);
            btnBreath.setText(R.string.breath);
            btnBreath.setIconResource(breathOn ? R.drawable.ic_pause : R.drawable.ic_play);
            styleToggle(btnBreath, breathOn);
            return;
        }

        int done = prefs.getInt(Prefs.SMOKE_CYCLES_DONE, 0);
        int minCyc = Prefs.smokeMin(prefs);
        int maxCyc = Prefs.smokeMax(prefs);
        if (state != BreathService.SMOKE_RUNNING) {
            done = 0;
        }
        cigaretteView.setVisibility(View.VISIBLE);
        ViewGroup.MarginLayoutParams cigLp =
                (ViewGroup.MarginLayoutParams) cigaretteView.getLayoutParams();
        breathView.setBottomReserve(cigaretteView.getReservedHeight() + cigLp.bottomMargin);
        cigaretteView.setProgress(done / (float) maxCyc);
        quietCigaretteView.setVisibility(View.VISIBLE);
        quietCigaretteView.setProgress(done / (float) maxCyc);

        if (state == BreathService.SMOKE_COUNTDOWN) {
            long until = prefs.getLong(Prefs.SMOKE_COUNTDOWN_UNTIL, 0L);
            int rem = (int) Math.ceil((until - SystemClock.elapsedRealtime()) / 1000.0);
            if (rem < 1) rem = 1;
            tvCountdown.setText(String.valueOf(rem));
            tvCountdown.setVisibility(View.VISIBLE);
        } else if (state == BreathService.SMOKE_RUNNING) {
            int gapRem = pauseRemaining(activeRhythm);
            if (gapRem > 0) {
                tvCountdown.setText(String.valueOf(gapRem));
                tvCountdown.setVisibility(View.VISIBLE);
            } else {
                tvCountdown.setVisibility(View.GONE);
            }
        } else {
            tvCountdown.setVisibility(View.GONE);
        }

        boolean extraUsed = prefs.getBoolean(Prefs.SMOKE_EXTRA_USED, false);
        boolean extraVisible = state == BreathService.SMOKE_COOLDOWN && !extraUsed;
        btnExtra.setVisibility(extraVisible ? View.VISIBLE : View.GONE);
        if (extraVisible) {
            btnExtra.setEnabled(true);
            btnExtra.setAlpha(1f);
            styleToggle(btnExtra, true);
        }

        boolean enabled = false;
        if (state == BreathService.SMOKE_IDLE) {
            enabled = true;
            btnBreath.setText(R.string.smoke_ready);
            btnBreath.setIconResource(R.drawable.ic_play);
            styleToggle(btnBreath, true);
        } else if (state == BreathService.SMOKE_COUNTDOWN) {
            btnBreath.setText(R.string.smoke_countdown);
            btnBreath.setIcon(null);
            styleToggle(btnBreath, false);
        } else if (state == BreathService.SMOKE_RUNNING) {
            if (done >= minCyc) {
                enabled = true;
                btnBreath.setText(getString(R.string.smoke_finish_session, done, maxCyc));
                btnBreath.setIconResource(R.drawable.ic_stop);
                styleToggle(btnBreath, true);
            } else {
                btnBreath.setText(getString(R.string.smoke_session, done, maxCyc));
                btnBreath.setIcon(null);
                styleToggle(btnBreath, false);
            }
        } else {
            long until = prefs.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
            int mins = (int) Math.ceil((until - System.currentTimeMillis()) / 60000.0);
            if (mins < 1) mins = 1;
            btnBreath.setText(getString(R.string.smoke_cooldown, mins));
            btnBreath.setIcon(null);
            styleToggle(btnBreath, false);
        }
        btnBreath.setEnabled(enabled);
        btnBreath.setAlpha(enabled ? 1f : 0.55f);
    }

    private static int soundDescRes(int style) {
        switch (style) {
            case 1: return R.string.sound_desc_synth;
            case 2: return R.string.sound_desc_forest;
            case 3: return R.string.sound_desc_rain;
            case 7: return R.string.sound_desc_storm;
            case 8: return R.string.sound_desc_morning;
            case 9: return R.string.sound_desc_waterfall;
            case 10: return R.string.sound_desc_wind;
            case 11: return R.string.sound_desc_white;
            case 12: return R.string.sound_desc_pink;
            case 13: return R.string.sound_desc_chimes;
            default: return R.string.sound_desc_surf;
        }
    }

    private static int soundShortRes(int style) {
        switch (style) {
            case 2: return R.string.sound_short_forest;
            case 3: return R.string.sound_short_rain;
            case 7: return R.string.sound_short_storm;
            case 8: return R.string.sound_short_morning;
            case 9: return R.string.sound_short_waterfall;
            case 10: return R.string.sound_short_wind;
            case 1: return R.string.sound_short_synth;
            case 11: return R.string.sound_short_white;
            case 12: return R.string.sound_short_pink;
            case 13: return R.string.sound_short_chimes;
            default: return R.string.sound_short_surf;
        }
    }

    private void updateSoundSettingsUi() {
        int cur = prefs.getInt(Prefs.SOUND_STYLE, 0);
        if (settingsSoundValue != null) {
            settingsSoundValue.setText(getString(R.string.settings_sound_value,
                    getString(soundShortRes(cur))));
        }
        if (settingsSoundDesc != null) {
            settingsSoundDesc.setText(soundDescRes(cur));
        }
    }

    private RadioButton addSoundOption(RadioGroup group, float d, int labelRes, int style,
                                       int cur, RadioButton checked) {
        RadioButton rb = new RadioButton(this);
        rb.setId(View.generateViewId());
        rb.setText(labelRes);
        rb.setTextSize(16);
        rb.setTextColor(ContextCompat.getColor(this, R.color.text));
        rb.setPadding(0, Math.round(4 * d), 0, Math.round(4 * d));
        rb.setTag(style);
        group.addView(rb);
        return style == cur ? rb : checked;
    }

    private TextView addSoundGroupTitle(RadioGroup group, float d, int titleRes) {
        TextView head = new TextView(this);
        head.setText(titleRes);
        head.setTextSize(11);
        head.setLetterSpacing(0.14f);
        head.setTextColor(ContextCompat.getColor(this, R.color.muted));
        head.setPadding(0, Math.round(12 * d), 0, Math.round(4 * d));
        group.addView(head);
        return head;
    }

    /** Sound picker: live recordings group + synth group. */
    private void showSoundPickerDialog() {
        final int cur = prefs.getInt(Prefs.SOUND_STYLE, 0);
        float d = getResources().getDisplayMetrics().density;
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(4 * d));
        RadioButton checked = null;
        addSoundGroupTitle(group, d, R.string.sound_group_live);
        int[] liveStyles = {0, 2, 3, 7, 8, 9, 10};
        int[] liveLabels = {R.string.sound_short_surf, R.string.sound_short_forest,
                R.string.sound_short_rain, R.string.sound_short_storm, R.string.sound_short_morning,
                R.string.sound_short_waterfall, R.string.sound_short_wind};
        for (int i = 0; i < liveStyles.length; i++) {
            checked = addSoundOption(group, d, liveLabels[i], liveStyles[i], cur, checked);
        }
        addSoundGroupTitle(group, d, R.string.sound_group_synth);
        int[] synthStyles = {1, 11, 12, 13};
        int[] synthLabels = {R.string.sound_short_synth, R.string.sound_short_white,
                R.string.sound_short_pink, R.string.sound_short_chimes};
        for (int i = 0; i < synthStyles.length; i++) {
            checked = addSoundOption(group, d, synthLabels[i], synthStyles[i], cur, checked);
        }
        if (checked == null) {
            // unknown style: check the first radio button (after the "live" group title)
            checked = (RadioButton) group.getChildAt(1);
        }
        group.check(checked.getId());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(group);
        final AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sound_title)
                .setView(scroll)
                .setNegativeButton(R.string.close, null)
                .create();
        group.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            if (v == null || !(v.getTag() instanceof Integer)) return;
            int style = (Integer) v.getTag();
            prefs.edit().putInt(Prefs.SOUND_STYLE, style).apply();
            updateSoundSettingsUi();
            BreathService.sync(this);
            dlg.dismiss();
        });
        dlg.show();
    }

    private void showSettingsDialog() {
        int cur = prefs.getInt(Prefs.SOUND_STYLE, 0);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(12 * d));

        TextView soundLabel = new TextView(this);
        soundLabel.setText(R.string.sound_title);
        soundLabel.setTextSize(14);
        soundLabel.setTextColor(ContextCompat.getColor(this, R.color.muted));
        soundLabel.setPadding(0, 0, 0, Math.round(4 * d));
        box.addView(soundLabel);

        settingsSoundValue = new TextView(this);
        settingsSoundValue.setText(getString(R.string.settings_sound_value,
                getString(soundShortRes(cur))));
        settingsSoundValue.setTextSize(15);
        settingsSoundValue.setTextColor(ContextCompat.getColor(this, R.color.accent));
        settingsSoundValue.setPadding(0, Math.round(8 * d), 0, 0);
        settingsSoundValue.setOnClickListener(v -> showSoundPickerDialog());
        box.addView(settingsSoundValue);

        settingsSoundDesc = new TextView(this);
        settingsSoundDesc.setText(soundDescRes(cur));
        settingsSoundDesc.setTextSize(13);
        settingsSoundDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        settingsSoundDesc.setLineSpacing(0f, 1.12f);
        settingsSoundDesc.setPadding(0, Math.round(4 * d), 0, 0);
        box.addView(settingsSoundDesc);

        MaterialSwitch swBreathMusic = new MaterialSwitch(this);
        swBreathMusic.setText(R.string.settings_breath_music);
        swBreathMusic.setTextSize(15);
        swBreathMusic.setTextColor(ContextCompat.getColor(this, R.color.text));
        swBreathMusic.setChecked(prefs.getBoolean(Prefs.BREATH_MUSIC, false));
        LinearLayout.LayoutParams lpBreathMusic = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBreathMusic.topMargin = Math.round(14 * d);
        box.addView(swBreathMusic, lpBreathMusic);
        swBreathMusic.setOnCheckedChangeListener((b, on) ->
                prefs.edit().putBoolean(Prefs.BREATH_MUSIC, on).apply());
        TextView breathMusicDesc = new TextView(this);
        breathMusicDesc.setText(R.string.settings_breath_music_desc);
        breathMusicDesc.setTextSize(13);
        breathMusicDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        breathMusicDesc.setLineSpacing(0f, 1.12f);
        breathMusicDesc.setPadding(0, Math.round(3 * d), 0, 0);
        box.addView(breathMusicDesc);

        settingsCravingWordValue = new TextView(this);
        settingsCravingWordValue.setText(getString(R.string.settings_craving_word, cravingWord()));
        settingsCravingWordValue.setTextSize(14);
        settingsCravingWordValue.setTextColor(ContextCompat.getColor(this, R.color.accent));
        settingsCravingWordValue.setPadding(0, Math.round(12 * d), 0, 0);
        settingsCravingWordValue.setOnClickListener(v -> showCravingWordDialog());
        box.addView(settingsCravingWordValue);

        TextView cravingTile = new TextView(this);
        cravingTile.setText(R.string.settings_craving_tile);
        cravingTile.setTextSize(14);
        cravingTile.setTextColor(ContextCompat.getColor(this, R.color.accent));
        cravingTile.setPadding(0, Math.round(12 * d), 0, 0);
        cravingTile.setOnClickListener(v -> addCravingTile());
        box.addView(cravingTile);

        TextView widgetHint = new TextView(this);
        widgetHint.setText(R.string.settings_craving_widget_hint);
        widgetHint.setTextSize(12);
        widgetHint.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        widgetHint.setLineSpacing(0f, 1.1f);
        widgetHint.setPadding(0, Math.round(4 * d), 0, 0);
        box.addView(widgetHint);

        MaterialSwitch swMantra = new MaterialSwitch(this);
        swMantra.setText(R.string.settings_mantra);
        swMantra.setTextSize(15);
        swMantra.setTextColor(ContextCompat.getColor(this, R.color.text));
        swMantra.setChecked(prefs.getBoolean(Prefs.MANTRA_ON, true));
        LinearLayout.LayoutParams lpMantra = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpMantra.topMargin = Math.round(16 * d);
        box.addView(swMantra, lpMantra);
        swMantra.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(Prefs.MANTRA_ON, on).apply();
            refreshUi();
        });
        TextView mantraDesc = new TextView(this);
        mantraDesc.setText(R.string.settings_mantra_desc);
        mantraDesc.setTextSize(13);
        mantraDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        mantraDesc.setLineSpacing(0f, 1.12f);
        mantraDesc.setPadding(0, Math.round(3 * d), 0, 0);
        box.addView(mantraDesc);

        settingsMantraValue = new TextView(this);
        settingsMantraValue.setText(getString(R.string.settings_mantra_custom, mantraDisplayText()));
        settingsMantraValue.setTextSize(14);
        settingsMantraValue.setTextColor(ContextCompat.getColor(this, R.color.accent));
        settingsMantraValue.setPadding(0, Math.round(10 * d), 0, 0);
        settingsMantraValue.setOnClickListener(v -> showMantraDialog());
        box.addView(settingsMantraValue);

        MaterialSwitch swHaptic = new MaterialSwitch(this);
        swHaptic.setText(R.string.settings_haptic_phases);
        swHaptic.setTextSize(15);
        swHaptic.setTextColor(ContextCompat.getColor(this, R.color.text));
        swHaptic.setChecked(prefs.getBoolean(Prefs.HAPTIC_PHASES, false));
        LinearLayout.LayoutParams lpHaptic = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpHaptic.topMargin = Math.round(14 * d);
        box.addView(swHaptic, lpHaptic);
        swHaptic.setOnCheckedChangeListener((b, on) ->
                prefs.edit().putBoolean(Prefs.HAPTIC_PHASES, on).apply());
        TextView hapticDesc = new TextView(this);
        hapticDesc.setText(R.string.settings_haptic_phases_desc);
        hapticDesc.setTextSize(13);
        hapticDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        hapticDesc.setLineSpacing(0f, 1.12f);
        hapticDesc.setPadding(0, Math.round(3 * d), 0, 0);
        box.addView(hapticDesc);

        MaterialSwitch swLungs = new MaterialSwitch(this);
        swLungs.setText(R.string.settings_lungs_vibrate);
        swLungs.setTextSize(15);
        swLungs.setTextColor(ContextCompat.getColor(this, R.color.text));
        swLungs.setChecked(prefs.getBoolean(Prefs.LUNGS_VIBRATE, false));
        LinearLayout.LayoutParams lpLungs = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpLungs.topMargin = Math.round(14 * d);
        box.addView(swLungs, lpLungs);
        swLungs.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(Prefs.LUNGS_VIBRATE, on).apply();
            if (!on) stopLungsVibration();
        });
        TextView lungsDesc = new TextView(this);
        lungsDesc.setText(R.string.settings_lungs_vibrate_desc);
        lungsDesc.setTextSize(13);
        lungsDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        lungsDesc.setLineSpacing(0f, 1.12f);
        lungsDesc.setPadding(0, Math.round(3 * d), 0, 0);
        box.addView(lungsDesc);

        MaterialSwitch swKeep = new MaterialSwitch(this);
        swKeep.setText(R.string.settings_keep_screen_on);
        swKeep.setTextSize(15);
        swKeep.setTextColor(ContextCompat.getColor(this, R.color.text));
        swKeep.setChecked(prefs.getBoolean(Prefs.KEEP_SCREEN_ON, true));
        LinearLayout.LayoutParams lpKeep = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpKeep.topMargin = Math.round(14 * d);
        box.addView(swKeep, lpKeep);
        swKeep.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(Prefs.KEEP_SCREEN_ON, on).apply();
            applyKeepScreenOn();
        });
        TextView keepDesc = new TextView(this);
        keepDesc.setText(R.string.settings_keep_screen_on_desc);
        keepDesc.setTextSize(13);
        keepDesc.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        keepDesc.setLineSpacing(0f, 1.12f);
        keepDesc.setPadding(0, Math.round(3 * d), 0, 0);
        box.addView(keepDesc);

        MaterialSwitch swTicks = new MaterialSwitch(this);
        swTicks.setText(R.string.settings_phase_ticks);
        swTicks.setTextSize(15);
        swTicks.setTextColor(ContextCompat.getColor(this, R.color.text));
        swTicks.setChecked(prefs.getBoolean(Prefs.PHASE_TICKS, false));
        LinearLayout.LayoutParams lpTicks = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpTicks.topMargin = Math.round(14 * d);
        box.addView(swTicks, lpTicks);
        TextView ticksDesc = new TextView(this);
        ticksDesc.setText(R.string.settings_phase_ticks_desc);
        ticksDesc.setTextSize(13);
        ticksDesc.setTextColor(ContextCompat.getColor(this, R.color.muted));
        ticksDesc.setPadding(0, Math.round(2 * d), 0, 0);
        box.addView(ticksDesc);

        LinearLayout tickSoundBlock = new LinearLayout(this);
        tickSoundBlock.setOrientation(LinearLayout.VERTICAL);
        TextView tickSoundLabel = new TextView(this);
        tickSoundLabel.setText(R.string.settings_tick_style_title);
        tickSoundLabel.setTextSize(14);
        tickSoundLabel.setTextColor(ContextCompat.getColor(this, R.color.muted));
        tickSoundLabel.setPadding(0, Math.round(10 * d), 0, 0);
        tickSoundBlock.addView(tickSoundLabel);

        RadioGroup tickGroup = new RadioGroup(this);
        String[] tickItems = {
                getString(R.string.tick_style_soft),
                getString(R.string.tick_style_bright)
        };
        int[] tickIds = new int[tickItems.length];
        for (int i = 0; i < tickItems.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(tickItems[i]);
            rb.setTextSize(15);
            rb.setTextColor(ContextCompat.getColor(this, R.color.text));
            rb.setPadding(0, Math.round(2 * d), 0, Math.round(2 * d));
            tickGroup.addView(rb);
            tickIds[i] = rb.getId();
        }
        int curTickStyle = prefs.getInt(Prefs.PHASE_TICK_STYLE, 0);
        tickGroup.check(tickIds[Math.max(0, Math.min(curTickStyle, tickIds.length - 1))]);
        tickGroup.setOnCheckedChangeListener((g, id) -> {
            int idx = (id == tickIds[0]) ? 0 : 1;
            prefs.edit().putInt(Prefs.PHASE_TICK_STYLE, idx).apply();
        });
        tickSoundBlock.addView(tickGroup);
        boolean ticksOn = prefs.getBoolean(Prefs.PHASE_TICKS, false);
        tickSoundBlock.setVisibility(ticksOn ? View.VISIBLE : View.GONE);
        box.addView(tickSoundBlock);

        swTicks.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(Prefs.PHASE_TICKS, on).apply();
            tickSoundBlock.setVisibility(on ? View.VISIBLE : View.GONE);
        });

        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setText(R.string.reminders_title);
        sw.setTextSize(15);
        sw.setTextColor(ContextCompat.getColor(this, R.color.text));
        sw.setChecked(prefs.getBoolean(Prefs.REMINDERS_ON, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(14 * d);
        box.addView(sw, lp);
        sw.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(Prefs.REMINDERS_ON, on).apply();
            SmokeReminders.scheduleNext(this);
            updateSettingsWarnings();
            Log.i("SmokeReminders", "reminders switch=" + on);
        });

        settingsWarnNotif = makeSettingsWarning(R.string.settings_notif_off,
                v -> openNotificationSettings());
        box.addView(settingsWarnNotif);
        settingsWarnExact = makeSettingsWarning(R.string.settings_exact_off,
                v -> openExactAlarmSettings());
        box.addView(settingsWarnExact);

        TextView privacy = new TextView(this);
        privacy.setText(R.string.privacy_title);
        privacy.setTextSize(14);
        privacy.setTextColor(ContextCompat.getColor(this, R.color.accent));
        privacy.setPadding(0, Math.round(16 * d), 0, 0);
        privacy.setOnClickListener(v -> showPrivacyDialog());
        box.addView(privacy);

        TextView shareApp = new TextView(this);
        shareApp.setText(R.string.settings_share_app);
        shareApp.setTextSize(14);
        shareApp.setTextColor(ContextCompat.getColor(this, R.color.accent));
        shareApp.setPadding(0, Math.round(12 * d), 0, 0);
        shareApp.setOnClickListener(v -> shareApplication());
        box.addView(shareApp);

        TextView releases = new TextView(this);
        releases.setText(R.string.settings_github_releases);
        releases.setTextSize(14);
        releases.setTextColor(ContextCompat.getColor(this, R.color.accent));
        releases.setPadding(0, Math.round(12 * d), 0, 0);
        releases.setOnClickListener(v -> openReleasesPage());
        box.addView(releases);

        TextView about = new TextView(this);
        about.setText(R.string.settings_about);
        about.setTextSize(14);
        about.setTextColor(ContextCompat.getColor(this, R.color.accent));
        about.setPadding(0, Math.round(12 * d), 0, 0);
        about.setOnClickListener(v -> showAboutDialog());
        box.addView(about);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(box);
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_title)
                .setView(scroll)
                .setNegativeButton(R.string.close, null)
                .create();
        dlg.setOnDismissListener(x -> {
            settingsDialog = null;
            settingsWarnNotif = null;
            settingsWarnExact = null;
            settingsMantraValue = null;
            settingsCravingWordValue = null;
            settingsSoundValue = null;
            settingsSoundDesc = null;
        });
        settingsDialog = dlg;
        dlg.show();
        updateSettingsWarnings();
        refreshUi();
    }

    private TextView makeSettingsWarning(int textRes, View.OnClickListener click) {
        float d = getResources().getDisplayMetrics().density;
        TextView tv = new TextView(this);
        tv.setText(textRes);
        tv.setTextSize(14);
        tv.setTextColor(ContextCompat.getColor(this, R.color.accent));
        tv.setPadding(0, Math.round(8 * d), 0, 0);
        tv.setOnClickListener(click);
        tv.setVisibility(View.GONE);
        return tv;
    }

    private boolean notificationsEnabled() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        return nm == null || nm.areNotificationsEnabled();
    }

    private boolean canScheduleExact() {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = getSystemService(AlarmManager.class);
        return am != null && am.canScheduleExactAlarms();
    }

    private void updateSettingsWarnings() {
        if (settingsDialog == null || settingsWarnNotif == null) return;
        boolean reminders = prefs.getBoolean(Prefs.REMINDERS_ON, false);
        settingsWarnNotif.setVisibility(reminders && !notificationsEnabled()
                ? View.VISIBLE : View.GONE);
        settingsWarnExact.setVisibility(reminders && !canScheduleExact()
                ? View.VISIBLE : View.GONE);
    }

    private void openNotificationSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (Exception e) {
            openAppDetails();
        }
    }

    private void openExactAlarmSettings() {
        Uri pkg = Uri.parse("package:" + getPackageName());
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg));
        } catch (Exception e) {
            openAppDetails();
        }
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
        }
    }

    private void shareApplication() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text));
        try {
            startActivity(Intent.createChooser(send, getString(R.string.share_app_chooser)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    private void openReleasesPage() {
        openUrl(getString(R.string.app_releases_url));
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    private String appVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private long appVersionCode() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0L;
        }
    }

    private void showTodayTime() {
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        int[] r = Rhythms.activeRhythm(prefs);
        long cycleMs = Rhythms.cycleMs(r);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        long sec;
        boolean approx = false;
        int heroCount;
        long smokeCycles = 0;
        if (mode == BreathService.MODE_SMOKE) {
            heroCount = todayCount(Prefs.SMOKE_COUNT_DATE, Prefs.SMOKE_COUNT_TODAY);
            if (today.equals(prefs.getString(Prefs.SMOKE_CYCLES_DATE, ""))) {
                smokeCycles = prefs.getInt(Prefs.SMOKE_CYCLES_TODAY, 0);
            }
            if (today.equals(prefs.getString(Prefs.SMOKE_SEC_DATE, ""))) {
                sec = prefs.getLong(Prefs.SMOKE_SEC_TODAY, 0L);
            } else {
                long cycles = smokeCycles > 0 ? smokeCycles
                        : (long) heroCount * Prefs.smokeMin(prefs);
                sec = cycles * cycleMs;
                approx = cycles > 0;
            }
        } else {
            long cycles = todayCount(Prefs.FREE_CYCLES_DATE, Prefs.FREE_CYCLES_TODAY);
            heroCount = (int) cycles;
            if (today.equals(prefs.getString(Prefs.FREE_SEC_DATE, ""))) {
                sec = prefs.getLong(Prefs.FREE_SEC_TODAY, 0L);
            } else {
                sec = cycles * cycleMs;
                approx = cycles > 0;
            }
        }
        long seconds = Math.round(sec / 1000.0);
        long minutes = Math.round(seconds / 60.0);

        BottomSheetDialog dlg = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.sheet_today, null);
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(),
                    view.getPaddingRight(), bars.bottom);
            return insets;
        });
        TextView title = v.findViewById(R.id.todaySheetTitle);
        TextView hero = v.findViewById(R.id.todayHero);
        TextView heroUnit = v.findViewById(R.id.todayHeroUnit);
        TextView timeValue = v.findViewById(R.id.todayTimeValue);
        TextView timeSub = v.findViewById(R.id.todayTimeSub);
        TextView approxNote = v.findViewById(R.id.todayApproxNote);
        TextView smokeExtra = v.findViewById(R.id.todaySmokeCycles);

        android.graphics.Typeface loraSemi = androidx.core.content.res.ResourcesCompat
                .getFont(this, R.font.lora_semibold);
        android.graphics.Typeface loraMed = androidx.core.content.res.ResourcesCompat
                .getFont(this, R.font.lora_medium);
        if (loraSemi != null) title.setTypeface(loraSemi);
        if (loraMed != null) {
            hero.setTypeface(loraMed);
            timeValue.setTypeface(loraMed);
        }

        hero.setText(formatCount(heroCount));
        boolean smoke = mode == BreathService.MODE_SMOKE;
        heroUnit.setText(getResources().getQuantityString(
                smoke ? R.plurals.cigarettes_unit : R.plurals.cycles_unit, heroCount));
        timeValue.setText((approx ? "≈ " : "") + formatMinutes(minutes));
        timeSub.setText(getResources().getQuantityString(R.plurals.minutes_count,
                (int) Math.min(minutes, Integer.MAX_VALUE), formatCount(minutes)));
        approxNote.setVisibility(approx ? View.VISIBLE : View.GONE);
        if (smoke && smokeCycles > 0) {
            smokeExtra.setText(getString(R.string.today_smoke_cycles, formatCount(smokeCycles)));
            smokeExtra.setVisibility(View.VISIBLE);
        } else {
            smokeExtra.setVisibility(View.GONE);
        }
        v.findViewById(R.id.btnTodayClose).setOnClickListener(x -> dlg.dismiss());
        dlg.setContentView(v);
        dlg.show();
    }

    private static String formatCount(long n) {
        return String.format(Locale.US, "%,d", n).replace(',', '\u00A0');
    }

    private static String formatMinutes(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        if (h > 0 && m > 0) return h + " ч " + m + " мин";
        if (h > 0) return h + " ч";
        return m + " мин";
    }

    private void showAboutDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(2 * d), Math.round(24 * d), Math.round(8 * d));

        TextView version = new TextView(this);
        version.setText(getString(R.string.about_version, appVersionName(), appVersionCode()));
        version.setTextSize(13);
        version.setTextColor(ContextCompat.getColor(this, R.color.muted));
        box.addView(version);

        addAboutSection(box, d, R.string.about_why_title, R.string.about_why_text);
        addAboutSection(box, d, R.string.about_music_title, R.string.about_music_text);
        addAboutSection(box, d, R.string.about_more_title, R.string.about_more_text);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(box);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_about)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.about_source_code,
                        (d2, w) -> openUrl(getString(R.string.app_source_url)))
                .show();
    }

    private void addAboutSection(LinearLayout box, float d, int titleRes, int textRes) {
        TextView head = new TextView(this);
        head.setText(titleRes);
        head.setTextSize(13);
        head.setTextColor(ContextCompat.getColor(this, R.color.accent));
        head.setPadding(0, Math.round(10 * d), 0, Math.round(1 * d));
        box.addView(head);
        TextView body = new TextView(this);
        body.setText(textRes);
        body.setTextSize(14);
        body.setTextColor(ContextCompat.getColor(this, R.color.text));
        box.addView(body);
    }

    private void showPrivacyDialog() {
        int height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.58f);
        FrameLayout frame = new FrameLayout(this);
        WebView wv = new WebView(this);
        wv.setBackgroundColor(ContextCompat.getColor(this, R.color.surface));
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(false);
        wv.loadUrl("file:///android_asset/privacy.html");
        frame.addView(wv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height));
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.privacy_title)
                .setView(frame)
                .setNegativeButton(R.string.close, null)
                .create();
        dlg.setOnDismissListener(x -> wv.destroy());
        dlg.show();
    }

    private void showSmokerSettingsDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(12 * d));

        Slider gapSlider = addSettingSlider(box, d, getString(R.string.gap_title),
                Prefs.gapSec(prefs), Prefs.MIN_GAP_SEC, Prefs.MAX_GAP_SEC, true);
        Slider minSlider = addSettingSlider(box, d, getString(R.string.smoke_min_title),
                Prefs.smokeMin(prefs), Prefs.MIN_SMOKE, Prefs.MAX_SMOKE - 1, false);
        Slider maxSlider = addSettingSlider(box, d, getString(R.string.smoke_max_title),
                Prefs.smokeMax(prefs), Prefs.MIN_SMOKE + 1, Prefs.MAX_SMOKE, false);

        gapSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                int sec = Math.round(s.getValue());
                if (Prefs.gapSec(prefs) != sec) {
                    prefs.edit().putInt(Prefs.GAP_SEC, sec).apply();
                    Log.i("BreathService", "gap setting=" + sec);
                }
            }
        });
        minSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                int mn = Math.round(s.getValue());
                int mx = Math.round(maxSlider.getValue());
                if (mn >= mx) {
                    mx = Math.min(Prefs.MAX_SMOKE, mn + 1);
                    if (mx <= mn) mn = mx - 1;
                    maxSlider.setValue(mx);
                }
                if (Prefs.smokeMin(prefs) != mn || Prefs.smokeMax(prefs) != mx) {
                    prefs.edit().putInt(Prefs.SMOKE_MIN, mn).putInt(Prefs.SMOKE_MAX, mx).apply();
                    Log.i("BreathService", "smoke min=" + mn + " max=" + mx);
                }
            }
        });
        maxSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                int mx = Math.round(s.getValue());
                int mn = Math.round(minSlider.getValue());
                if (mn >= mx) {
                    mn = Math.max(Prefs.MIN_SMOKE, mx - 1);
                    minSlider.setValue(mn);
                }
                if (Prefs.smokeMin(prefs) != mn || Prefs.smokeMax(prefs) != mx) {
                    prefs.edit().putInt(Prefs.SMOKE_MIN, mn).putInt(Prefs.SMOKE_MAX, mx).apply();
                    Log.i("BreathService", "smoke min=" + mn + " max=" + mx);
                }
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(box);
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.smoker_settings_title)
                .setView(scroll)
                .setNeutralButton(R.string.reset_defaults, null)
                .setNegativeButton(R.string.close, null)
                .create();
        dlg.setOnShowListener(di -> dlg.getButton(AlertDialog.BUTTON_NEUTRAL)
                .setOnClickListener(v -> {
                    prefs.edit()
                            .putInt(Prefs.GAP_SEC, Prefs.DEFAULT_GAP_SEC)
                            .putInt(Prefs.SMOKE_MIN, Prefs.DEFAULT_SMOKE_MIN)
                            .putInt(Prefs.SMOKE_MAX, Prefs.DEFAULT_SMOKE_MAX)
                            .apply();
                    gapSlider.setValue(Prefs.DEFAULT_GAP_SEC);
                    minSlider.setValue(Prefs.DEFAULT_SMOKE_MIN);
                    maxSlider.setValue(Prefs.DEFAULT_SMOKE_MAX);
                    Log.i("BreathService", "smoker reset defaults gap=" + Prefs.DEFAULT_GAP_SEC
                            + " min=" + Prefs.DEFAULT_SMOKE_MIN + " max=" + Prefs.DEFAULT_SMOKE_MAX);
                }));
        dlg.show();
        refreshUi();
    }

    private void showRhythmDialog() {
        float d = getResources().getDisplayMetrics().density;
        int cur = Rhythms.freeRhythmId(prefs);
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(20 * d), Math.round(8 * d), Math.round(20 * d), Math.round(12 * d));
        scroll.addView(box);

        final RadioButton[] radios = new RadioButton[Rhythms.COUNT];
        final LinearLayout customBox = new LinearLayout(this);
        customBox.setOrientation(LinearLayout.VERTICAL);

        for (int id = 0; id < Rhythms.COUNT; id++) {
            final int rid = id;
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(getString(R.string.rhythm_option,
                    getString(Rhythms.titleRes(id)), getString(Rhythms.formulaRes(id))));
            rb.setTextSize(16);
            rb.setTextColor(ContextCompat.getColor(this, R.color.text));
            rb.setPadding(0, Math.round(4 * d), 0, Math.round(2 * d));
            rb.setChecked(id == cur);
            radios[id] = rb;
            rb.setOnClickListener(v -> selectFreeRhythm(rid, radios, customBox, d));
            box.addView(rb);

            TextView about = new TextView(this);
            about.setText(Rhythms.aboutRes(id));
            about.setTextSize(14f);
            about.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
            about.setLineSpacing(0f, 1.15f);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = Math.round(30 * d);
            alp.bottomMargin = Math.round(8 * d);
            box.addView(about, alp);

            if (id == Rhythms.ID_CUSTOM) {
                addCustomRhythmSliders(customBox, d);
                box.addView(customBox);
            }
        }
        customBox.setVisibility(cur == Rhythms.ID_CUSTOM ? View.VISIBLE : View.GONE);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.rhythm_title)
                .setView(scroll)
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void selectFreeRhythm(int id, RadioButton[] radios, LinearLayout customBox, float d) {
        if (Rhythms.freeRhythmId(prefs) != id) {
            prefs.edit().putInt(Prefs.FREE_RHYTHM, id).apply();
        }
        for (int i = 0; i < radios.length; i++) {
            radios[i].setChecked(i == id);
        }
        customBox.setVisibility(id == Rhythms.ID_CUSTOM ? View.VISIBLE : View.GONE);
        BreathService.sync(this);
        refreshUi();
    }

    private void addCustomRhythmSliders(LinearLayout box, float d) {
        Slider inS = addSettingSlider(box, d, getString(R.string.rhythm_in),
                clampPref(Prefs.FREE_IN, 4, 1, 12), 1, 12, true);
        Slider holdS = addSettingSlider(box, d, getString(R.string.rhythm_hold),
                clampPref(Prefs.FREE_HOLD, 4, 0, 12), 0, 12, true);
        Slider outS = addSettingSlider(box, d, getString(R.string.rhythm_out),
                clampPref(Prefs.FREE_OUT, 6, 1, 12), 1, 12, true);
        Slider pauseS = addSettingSlider(box, d, getString(R.string.rhythm_pause),
                clampPref(Prefs.FREE_PAUSE, 5, 0, 40), 0, 40, true);
        onCommit(inS, Prefs.FREE_IN);
        onCommit(holdS, Prefs.FREE_HOLD);
        onCommit(outS, Prefs.FREE_OUT);
        onCommit(pauseS, Prefs.FREE_PAUSE);
    }

    private int clampPref(String key, int def, int lo, int hi) {
        int v = prefs.getInt(key, def);
        if (v < lo) v = lo;
        if (v > hi) v = hi;
        return v;
    }

    private void onCommit(Slider s, String prefKey) {
        s.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                int v = Math.round(slider.getValue());
                if (prefs.getInt(prefKey, -1) != v) {
                    prefs.edit().putInt(prefKey, v).apply();
                    Log.i("BreathService", prefKey + "=" + v);
                }
            }
        });
    }

    private Slider addSettingSlider(LinearLayout box, float d, String title,
                                    int value, int from, int to, boolean seconds) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(16);
        label.setTextColor(ContextCompat.getColor(this, R.color.text));
        label.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = new TextView(this);
        val.setTextSize(16);
        val.setTextColor(ContextCompat.getColor(this, R.color.muted));
        val.setText(seconds ? getString(R.string.gap_seconds, value) : String.valueOf(value));
        row.addView(label);
        row.addView(val);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Math.round(12 * d);
        box.addView(row, rowLp);

        Slider slider = new Slider(this);
        slider.setValueFrom(from);
        slider.setValueTo(to);
        slider.setStepSize(1f);
        slider.setTickVisible(false);
        slider.setValue(value);
        slider.addOnChangeListener((s, v, fromUser) -> {
            int iv = Math.round(v);
            val.setText(seconds ? getString(R.string.gap_seconds, iv) : String.valueOf(iv));
        });
        box.addView(slider);
        return slider;
    }

    private void stopEverything() {
        prefs.edit()
                .putBoolean(Prefs.BREATH_ON, false)
                .putBoolean(Prefs.MUSIC_ON, false)
                .putBoolean(Prefs.MUSIC_PAUSED, false)
                .apply();
        try {
            startService(new Intent(this, BreathService.class)
                    .setAction(BreathService.ACTION_STOP_ALL));
        } catch (Exception ignored) {
        }
        finishAndRemoveTask();
    }

    private int pauseRemaining(int[] r) {
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0) return 0;
        int pause = r[3];
        if (pause <= 0) return 0;
        long breathMs = (r[0] + r[1] + r[2]) * 1000L;
        long cycleMs = breathMs + pause * 1000L;
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0) elapsed = 0;
        long posMs = elapsed % cycleMs;
        if (posMs < breathMs) return 0;
        int rem = (int) Math.ceil((cycleMs - posMs) / 1000.0);
        return Math.max(1, rem);
    }

    private String currentPhase(int[] r) {
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0) return getString(R.string.phase_inhale);
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0) elapsed = 0;
        int p = Rhythms.phaseAt(elapsed, r);
        if (p == 0) return getString(R.string.phase_inhale);
        if (p == 1) return getString(R.string.phase_hold);
        if (p == 2) return getString(R.string.phase_exhale);
        return getString(R.string.phase_pause);
    }

    private int todayCount(String dateKey, String countKey) {
        String t = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        if (!t.equals(prefs.getString(dateKey, ""))) return 0;
        return prefs.getInt(countKey, 0);
    }

    private void updateStatus() {
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        boolean breathOn = prefs.getBoolean(Prefs.BREATH_ON, false);
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        int state = mode == BreathService.MODE_SMOKE
                ? effectiveSmokeState() : BreathService.SMOKE_IDLE;
        int[] rhythm = Rhythms.activeRhythm(prefs);

        if (mode == BreathService.MODE_SMOKE) {
            if (state == BreathService.SMOKE_IDLE) {
                tvStatus.setText(R.string.smoke_status_idle);
            } else if (state == BreathService.SMOKE_COUNTDOWN) {
                tvStatus.setText(R.string.smoke_status_countdown);
            } else if (state == BreathService.SMOKE_RUNNING) {
                tvStatus.setText(currentPhase(rhythm));
            } else {
                tvStatus.setText(R.string.smoke_status_cooldown);
            }
            int n = todayCount(Prefs.SMOKE_COUNT_DATE, Prefs.SMOKE_COUNT_TODAY);
            tvToday.setText(getResources().getQuantityString(R.plurals.cigarettes_today, n, n));
        } else {
            if (breathOn) {
                tvStatus.setText(currentPhase(rhythm));
            } else if (musicOn) {
                tvStatus.setText(R.string.status_music);
            } else {
                tvStatus.setText(R.string.status_silence);
            }
            int n = todayCount(Prefs.FREE_CYCLES_DATE, Prefs.FREE_CYCLES_TODAY);
            tvToday.setText(getResources().getQuantityString(R.plurals.cycles_today, n, n));
        }

        boolean activeBreath = (mode == BreathService.MODE_SMOKE)
                ? (state == BreathService.SMOKE_RUNNING && breathOn)
                : breathOn;
        long started = activeBreath ? prefs.getLong(Prefs.BREATH_STARTED, 0L) : 0L;
        breathView.setTimeline(activeBreath, started, rhythm[0], rhythm[1], rhythm[2], rhythm[3]);
        quietBreathView.setTimeline(activeBreath, started, rhythm[0], rhythm[1], rhythm[2], rhythm[3]);
        quietBreathView.setMalaEnabled(mode != BreathService.MODE_SMOKE);
        auraView.setTimeline(activeBreath, started, rhythm[0], rhythm[1], rhythm[2], rhythm[3]);
        quietAuraView.setTimeline(activeBreath, started, rhythm[0], rhythm[1], rhythm[2], rhythm[3]);
        quietPhase.setText(tvStatus.getText());
        if (quietShown && !activeBreath) exitQuietMode();
        syncMantra(activeBreath);
    }

    private static String fmtCravingTime(long ms) {
        long sec = Math.max(0L, Math.round(ms / 1000.0));
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private void beginCravingSession() {
        if (cravingActive) {
            if (cravingStage == 1) {
                // Result screen is open: finish it and start a fresh wave.
                closeCraving();
                uiHandler.postDelayed(this::beginCravingSession, 280);
            }
            return;
        }
        if (!resumed) {
            uiHandler.postDelayed(this::beginCravingSession, 250);
            return;
        }
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        if (mode == BreathService.MODE_SMOKE) {
            int st = effectiveSmokeState();
            if (st == BreathService.SMOKE_COUNTDOWN || st == BreathService.SMOKE_RUNNING) {
                Toast.makeText(this, R.string.craving_busy_smoke, Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (quietShown) exitQuietMode();
        stopLungsVibration();
        cravingPrevBreathOn = prefs.getBoolean(Prefs.BREATH_ON, false);
        prefs.edit().putBoolean(Prefs.BREATH_ON, true).apply();
        BreathService.sync(this);
        cravingActive = true;
        cravingStage = 0;
        cravingStartEl = SystemClock.elapsedRealtime();
        prefs.edit()
                .putBoolean(Prefs.CRAVING_ACTIVE, true)
                .putLong(Prefs.CRAVING_START_EL, cravingStartEl)
                .putBoolean(Prefs.CRAVING_PREV_BREATH_ON, cravingPrevBreathOn)
                .apply();
        cravingRunBox.setVisibility(View.VISIBLE);
        cravingDoneBox.setVisibility(View.GONE);
        cravingStageView.setText(R.string.craving_stage_rise);
        cravingTimerView.setText(fmtCravingTime(CRAVING_DURATION_MS));
        cravingPhaseView.setText(R.string.craving_phase);
        buildCravingTips();
        cravingEyebrow.setText(getString(R.string.craving_eyebrow_with_word,
                cravingWord().toUpperCase(Locale.getDefault())));
        updateCravingPlanReminder();
        cravingStageIdx = -1;
        tipPlanIdx = -1;
        tipIndex = -1;
        tipSlotStartMs = -1L;
        updateCravingUi();
        tipTimer.start(cravingStartEl, CRAVING_DURATION_MS);
        cravingWave.start(cravingStartEl, CRAVING_DURATION_MS);
        cravingOverlay.animate().cancel();
        if (cravingOverlay.getVisibility() != View.VISIBLE) {
            cravingOverlay.setVisibility(View.VISIBLE);
            cravingOverlay.setAlpha(0f);
        }
        cravingOverlay.animate().alpha(1f).setDuration(300).start();
        applyKeepScreenOn();
        refreshUi();
        Log.i("BreathService", "craving start");
    }

    private void updateCravingUi() {
        if (!cravingActive || cravingStage != 0) return;
        long elapsed = SystemClock.elapsedRealtime() - cravingStartEl;
        long rem = CRAVING_DURATION_MS - elapsed;
        if (rem <= 0L) {
            cravingTimerView.setText(fmtCravingTime(0));
            showCravingDone();
            return;
        }
        cravingTimerView.setText(fmtCravingTime(rem));
        float p = Math.max(0f, Math.min(1f, elapsed / (float) CRAVING_DURATION_MS));
        int stageIdx = p < 0.25f ? 0 : (p < 0.5f ? 1 : (p < 0.75f ? 2 : 3));
        int stageRes = CRAVING_STAGE_TEXT[stageIdx];
        if (!(cravingStageView.getTag() instanceof Integer)
                || (Integer) cravingStageView.getTag() != stageRes) {
            cravingStageView.setTag(stageRes);
            cravingStageView.setText(stageRes);
        }
        if (prefs.getBoolean(Prefs.BREATH_ON, false)) {
            String phase = currentPhase(Rhythms.activeRhythm(prefs));
            if (!phase.equals(cravingPhaseView.getText().toString())) {
                cravingPhaseView.setText(phase);
            }
        }
        updateCravingTip(stageIdx, elapsed);
    }

    /**
     * Wave schedule: four equal stages of 45 s, three 15 s slots in each.
     * "Истинная" (plan) follows the wave clock: tips 1..12, one per slot, all done by 3:00.
     * Auto-change moves +1 from the tip actually shown, or follows the new plan when on truth.
     */
    private void updateCravingTip(int stageIdx, long elapsed) {
        int start = cravingTipGroupStart[stageIdx];
        int cnt = cravingTipGroupCount[stageIdx];
        long stageStartMs = Math.round(CRAVING_STAGE_BOUNDS[stageIdx] * CRAVING_DURATION_MS);
        long stageElapsed = Math.max(0L, elapsed - stageStartMs);
        int slot = (int) (stageElapsed / CRAVING_TIP_MS);
        int planIdx = start + (cnt > 0 ? slot % cnt : 0);
        long slotStartMs = stageStartMs + (long) slot * CRAVING_TIP_MS;
        int total = cravingTips.length;

        if (tipSlotStartMs < 0L) {
            cravingStageIdx = stageIdx;
            tipPlanIdx = planIdx;
            tipSlotStartMs = slotStartMs;
            tipIndex = -1;
            showTip(planIdx, 0);
        } else if (slotStartMs != tipSlotStartMs) {
            boolean wasOnTruth = tipIndex == tipPlanIdx;
            cravingStageIdx = stageIdx;
            tipPlanIdx = planIdx;
            tipSlotStartMs = slotStartMs;
            int next = wasOnTruth ? planIdx : (tipIndex + 1) % total;
            showTip(next, 1);
            Log.i("BreathService", "craving tip auto idx=" + next + " plan=" + planIdx
                    + (wasOnTruth ? " truth" : " plus1"));
        }

        String text;
        if (tipIndex == tipPlanIdx) {
            text = getString(R.string.craving_tip_counter_solo, tipIndex + 1, total);
        } else {
            text = getString(R.string.craving_tip_counter_dual,
                    tipIndex + 1, total, tipPlanIdx + 1, total);
        }
        if (!text.contentEquals(tvTipCounter.getText())) tvTipCounter.setText(text);
        tipTimer.invalidate();
    }

    private static final int[] CRAVING_STAGE_TEXT = {
            R.string.craving_stage_rise, R.string.craving_stage_peak,
            R.string.craving_stage_fall, R.string.craving_stage_end
    };

    private String cravingWord() {
        String w = prefs.getString(Prefs.CRAVING_WORD, "");
        if (w != null) w = w.trim().replaceAll("\\s+", " ");
        if (w == null || w.isEmpty()) w = getString(R.string.craving_word_default);
        return w;
    }

    private static String capitalizeFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void buildCravingTips() {
        int[] arrays = {R.array.craving_tips_rise, R.array.craving_tips_peak,
                R.array.craving_tips_fall, R.array.craving_tips_end};
        List<String> flat = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String[] group = getResources().getStringArray(arrays[i]);
            cravingTipGroupStart[i] = flat.size();
            cravingTipGroupCount[i] = group.length;
            Collections.addAll(flat, group);
        }
        cravingTips = flat.toArray(new String[0]);
    }

    private void updateCravingWordLabel() {
        if (settingsCravingWordValue != null) {
            settingsCravingWordValue.setText(getString(R.string.settings_craving_word, cravingWord()));
        }
    }

    /** Offers to add the "Тяга" tile to Quick Settings (Android 13+), else shows a short hint. */
    private void addCravingTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                StatusBarManager sbm = getSystemService(StatusBarManager.class);
                if (sbm != null) {
                    sbm.requestAddTileService(CravingTileService.componentName(this),
                            getString(R.string.craving_button),
                            Icon.createWithResource(this, R.drawable.ic_waves),
                            getMainExecutor(),
                            result -> {
                                int msg;
                                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                    msg = R.string.tile_added;
                                } else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                    msg = R.string.tile_already;
                                } else {
                                    msg = R.string.tile_failed;
                                }
                                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                                Log.i("BreathService", "tile request result=" + result);
                            });
                    return;
                }
            } catch (Exception e) {
                Log.w("MainActivity", "add tile: " + e);
            }
        }
        Toast.makeText(this, R.string.tile_manual_hint, Toast.LENGTH_LONG).show();
    }

    private void showCravingWordDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(4 * d));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(ContextCompat.getColor(this, R.color.text));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.muted));
        input.setHint(R.string.craving_word_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        input.setText(cravingWord());
        input.setSelection(input.getText().length());
        box.addView(input);
        TextView hint = new TextView(this);
        hint.setText(R.string.craving_word_hint_long);
        hint.setTextSize(12);
        hint.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        hint.setLineSpacing(0f, 1.12f);
        hint.setPadding(0, Math.round(6 * d), 0, 0);
        box.addView(hint);
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.craving_word_title)
                .setView(box)
                .setPositiveButton(R.string.mantra_save, null)
                .setNeutralButton(R.string.reset_defaults, null)
                .setNegativeButton(R.string.mantra_cancel, null)
                .create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String raw = input.getText().toString().trim().replaceAll("\\s+", " ");
                String def = getString(R.string.craving_word_default);
                if (raw.isEmpty() || raw.equalsIgnoreCase(def)) {
                    prefs.edit().remove(Prefs.CRAVING_WORD).apply();
                } else {
                    prefs.edit().putString(Prefs.CRAVING_WORD, raw).apply();
                }
                updateCravingWordLabel();
                dlg.dismiss();
            });
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                prefs.edit().remove(Prefs.CRAVING_WORD).apply();
                updateCravingWordLabel();
                Toast.makeText(this, R.string.craving_word_reset_done, Toast.LENGTH_SHORT).show();
                dlg.dismiss();
            });
        });
        dlg.show();
    }

    private void manualTip(int dir) {
        if (!cravingActive || cravingStage != 0 || cravingTips == null || cravingTips.length == 0) return;
        showTip(tipIndex + dir, dir);
        updateCravingUi();
    }

    private void showTip(int index, int dir) {
        if (cravingTips == null || cravingTips.length == 0) return;
        int n = ((index % cravingTips.length) + cravingTips.length) % cravingTips.length;
        if (n == tipIndex && dir == 0 && tvTip.getText() != null && tvTip.getText().length() > 0) {
            return;
        }
        tipIndex = n;
        final String text = cravingTips[n];
        Log.i("BreathService", "craving tip idx=" + n + " dir=" + dir);
        tvTip.animate().cancel();
        if (dir == 0) {
            tvTip.setText(text);
            tvTip.setAlpha(1f);
            tvTip.setTranslationX(0f);
            return;
        }
        float shift = 14f * getResources().getDisplayMetrics().density;
        tvTip.animate().alpha(0f).translationX(-dir * shift).setDuration(110)
                .withEndAction(() -> {
                    tvTip.setText(text);
                    tvTip.setTranslationX(dir * shift);
                    tvTip.setAlpha(0f);
                    tvTip.animate().alpha(1f).translationX(0f).setDuration(160).start();
                }).start();
    }

    private void showCravingDone() {
        cravingStage = 1;
        cravingWave.stop();
        tipTimer.stop();
        cravingRunBox.setVisibility(View.GONE);
        cravingDoneBox.setVisibility(View.VISIBLE);
        updateCravingPlanRow();
        cravingPlanRow.setVisibility(View.VISIBLE);
        btnCravingDone.setVisibility(View.VISIBLE);
        btnCravingAgain.setVisibility(View.VISIBLE);
        Log.i("BreathService", "craving done");
    }

    private static String normalizePlanKey(String raw) {
        return Prefs.normalizePlanKey(raw);
    }

    private String planLabelForKey(String key) {
        if (key == null) return "";
        if (key.startsWith("custom:")) return key.substring(7);
        for (int i = 0; i < CRAVING_PLAN_KEYS.length; i++) {
            if (CRAVING_PLAN_KEYS[i].equals(key)) return getString(CRAVING_PLAN_LABEL_RES[i]);
        }
        return key;
    }

    private static String lowerFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private void updateCravingPlanRow() {
        if (cravingPlanRow == null) return;
        String active = normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, ""));
        if (active.isEmpty()) {
            cravingPlanRow.setText(R.string.craving_plan_row_empty);
        } else {
            cravingPlanRow.setText(getString(R.string.craving_plan_row_existing,
                    lowerFirst(planLabelForKey(active))));
        }
    }

    private void updateCravingPlanReminder() {
        String active = normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, ""));
        planOnceShownThisSession = false;
        planShownAtStartKey = "";
        if (!active.isEmpty()) {
            String scope = prefs.getString(Prefs.CRAVING_PLAN_SCOPE, "keep");
            if ("once".equals(scope)) {
                planOnceShownThisSession = true;
                planShownAtStartKey = active;
                Log.i("BreathService", "craving plan shown once key=" + active);
            }
        }
        prefs.edit()
                .putBoolean(Prefs.CRAVING_PLAN_ONCE, planOnceShownThisSession)
                .putString(Prefs.CRAVING_PLAN_SHOWN_KEY, planShownAtStartKey)
                .apply();
        refreshCravingPlanReminderLabel();
    }

    private void refreshCravingPlanReminderLabel() {
        if (cravingPlanReminder == null) return;
        String active = normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, ""));
        if (active.isEmpty()) {
            cravingPlanReminder.setText(R.string.craving_plan_row_empty);
            cravingPlanReminder.setTextColor(ContextCompat.getColor(this, R.color.muted));
        } else {
            cravingPlanReminder.setText(getString(R.string.craving_plan_reminder,
                    lowerFirst(planLabelForKey(active))));
            cravingPlanReminder.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        }
        cravingPlanReminder.setVisibility(View.VISIBLE);
    }

    private Chip[] presetPlanChips() {
        return new Chip[]{planChipBreath, planChipCraving, planChipWater, planChipDistract};
    }

    private List<Chip> allPlanChips() {
        List<Chip> out = new ArrayList<>();
        Collections.addAll(out, presetPlanChips());
        out.addAll(planCustomChips);
        return out;
    }

    private void stylePlanChip(Chip chip) {
        int accent = ContextCompat.getColor(this, R.color.accent);
        int surface = ContextCompat.getColor(this, R.color.surface);
        int strokeC = ContextCompat.getColor(this, R.color.stroke);
        int textC = ContextCompat.getColor(this, R.color.text);
        int bgC = ContextCompat.getColor(this, R.color.bg);
        chip.setCheckable(true);
        chip.setCheckedIconResource(R.drawable.ic_check);
        chip.setCheckedIconVisible(true);
        chip.setChipBackgroundColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accent, surface}));
        chip.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{bgC, textC}));
        chip.setChipStrokeColor(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accent, strokeC}));
        chip.setChipStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        ColorStateList iconTint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{bgC, textC});
        chip.setCheckedIconTint(iconTint);
        chip.setChipIconTint(iconTint);
    }

    private void bindPlanChoiceChip(Chip chip) {
        chip.setOnCheckedChangeListener((b, on) -> {
            if (planSheetLoading) return;
            String tag = String.valueOf(chip.getTag());
            if (on) {
                planSelectedKey = tag;
                syncPlanSelection();
            } else if (tag.equals(planSelectedKey)) {
                planSelectedKey = null;
            }
            Log.i("BreathService", "craving plan select=" + planSelectedKey);
        });
    }

    private void syncPlanSelection() {
        if (planSheetLoading) return;
        planSheetLoading = true;
        for (Chip c : allPlanChips()) {
            c.setChecked(String.valueOf(c.getTag()).equals(planSelectedKey));
        }
        planSheetLoading = false;
    }

    private void bindScopeChip(Chip chip, String scope) {
        chip.setOnCheckedChangeListener((b, on) -> {
            if (planSheetLoading) return;
            if (on) {
                planSelectedScope = scope;
                syncScopeSelection();
                Log.i("BreathService", "craving plan scope=" + scope);
            }
        });
    }

    private void syncScopeSelection() {
        if (planSheetLoading) return;
        planSheetLoading = true;
        planChipOnce.setChecked("once".equals(planSelectedScope));
        planChipKeep.setChecked("keep".equals(planSelectedScope));
        planSheetLoading = false;
    }

    private List<String> readCustomPlans() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(Prefs.CRAVING_PLAN_CUSTOM, "");
        if (raw == null) return out;
        for (String line : raw.split("\n")) {
            String s = line.trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    private void writeCustomPlans(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(s);
        }
        prefs.edit().putString(Prefs.CRAVING_PLAN_CUSTOM, sb.toString()).apply();
    }

    private void rebuildCustomPlanChips() {
        if (planCustomGroup == null) return;
        planCustomGroup.removeAllViews();
        planCustomChips.clear();
        List<String> shown = new ArrayList<>(readCustomPlans());
        if (planSelectedKey != null && planSelectedKey.startsWith("custom:")) {
            String t = planSelectedKey.substring(7);
            if (!shown.contains(t)) shown.add(t);
        }
        for (String text : shown) {
            Chip chip = (Chip) getLayoutInflater().inflate(
                    R.layout.item_plan_chip, planCustomGroup, false);
            chip.setId(View.generateViewId());
            chip.setText(text);
            chip.setTag("custom:" + text);
            stylePlanChip(chip);
            bindPlanChoiceChip(chip);
            final String customText = text;
            chip.setOnLongClickListener(v -> {
                confirmDeleteCustomPlan(customText);
                return true;
            });
            planCustomGroup.addView(chip);
            planCustomChips.add(chip);
        }
        boolean has = !planCustomChips.isEmpty();
        planMyTitle.setVisibility(has ? View.VISIBLE : View.GONE);
        planCustomGroup.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    private void confirmDeleteCustomPlan(String text) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.craving_plan_delete_title)
                .setMessage(getString(R.string.craving_plan_delete_msg, text))
                .setPositiveButton(R.string.craving_plan_delete_yes, (d, w) -> {
                    List<String> saved = readCustomPlans();
                    saved.remove(text);
                    writeCustomPlans(saved);
                    String key = "custom:" + text;
                    boolean activeRemoved = key.equals(normalizePlanKey(
                            prefs.getString(Prefs.CRAVING_PLAN, "")));
                    if (activeRemoved) {
                        prefs.edit().remove(Prefs.CRAVING_PLAN)
                                .remove(Prefs.CRAVING_PLAN_SCOPE).apply();
                        updateCravingPlanRow();
                        refreshCravingPlanReminderLabel();
                    }
                    if (key.equals(planSelectedKey)) planSelectedKey = null;
                    rebuildCustomPlanChips();
                    syncPlanSelection();
                    if (btnPlanRemove != null) {
                        btnPlanRemove.setVisibility(
                                normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, "")).isEmpty()
                                ? View.GONE : View.VISIBLE);
                    }
                    Log.i("BreathService", "craving plan custom delete=" + text);
                })
                .setNegativeButton(R.string.mantra_cancel, null)
                .show();
    }

    private void showAddCustomPlanDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(4 * d));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(ContextCompat.getColor(this, R.color.text));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.muted));
        input.setHint(R.string.craving_plan_custom_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        box.addView(input);
        TextView hint = new TextView(this);
        hint.setText(R.string.craving_plan_custom_hint_long);
        hint.setTextSize(14);
        hint.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        hint.setLineSpacing(0f, 1.12f);
        hint.setPadding(0, Math.round(6 * d), 0, 0);
        box.addView(hint);
        MaterialSwitch saveSwitch = new MaterialSwitch(this);
        saveSwitch.setText(R.string.craving_plan_custom_save_list);
        saveSwitch.setTextSize(15);
        saveSwitch.setTextColor(ContextCompat.getColor(this, R.color.text));
        saveSwitch.setChecked(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(14 * d);
        box.addView(saveSwitch, slp);
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.craving_plan_custom_dialog_title)
                .setView(box)
                .setPositiveButton(R.string.craving_plan_custom_add, null)
                .setNegativeButton(R.string.mantra_cancel, null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = input.getText().toString().trim().replaceAll("\\s+", " ");
            if (text.isEmpty()) {
                Toast.makeText(this, R.string.craving_plan_custom_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> saved = readCustomPlans();
            String existing = null;
            for (String s : saved) {
                if (s.equalsIgnoreCase(text)) {
                    existing = s;
                    break;
                }
            }
            if (existing != null) {
                planSelectedKey = "custom:" + existing;
            } else if (saveSwitch.isChecked()) {
                if (saved.size() >= 8) {
                    Toast.makeText(this, R.string.craving_plan_custom_limit,
                            Toast.LENGTH_LONG).show();
                    planSelectedKey = "custom:" + text;
                } else {
                    saved.add(text);
                    writeCustomPlans(saved);
                    planSelectedKey = "custom:" + text;
                    Log.i("BreathService", "craving plan custom save=" + text);
                }
            } else {
                planSelectedKey = "custom:" + text;
            }
            Log.i("BreathService", "craving plan select=" + planSelectedKey);
            rebuildCustomPlanChips();
            syncPlanSelection();
            dlg.dismiss();
        }));
        dlg.show();
    }

    private void showPlanSheet() {
        if (!cravingActive || (cravingStage != 0 && cravingStage != 1)) return;
        if (planSheet != null) {
            planSheet.dismiss();
            planSheet = null;
        }
        View content = getLayoutInflater().inflate(R.layout.sheet_craving_plan, null);
        planSheetTitle = content.findViewById(R.id.planSheetTitle);
        planMyTitle = content.findViewById(R.id.planMyTitle);
        planCustomGroup = content.findViewById(R.id.planCustomGroup);
        planChipBreath = content.findViewById(R.id.planChipBreath);
        planChipCraving = content.findViewById(R.id.planChipCraving);
        planChipWater = content.findViewById(R.id.planChipWater);
        planChipDistract = content.findViewById(R.id.planChipDistract);
        planChipOnce = content.findViewById(R.id.planChipOnce);
        planChipKeep = content.findViewById(R.id.planChipKeep);
        btnPlanSave = content.findViewById(R.id.btnPlanSave);
        btnPlanRemove = content.findViewById(R.id.btnPlanRemove);
        MaterialButton btnPlanAddCustom = content.findViewById(R.id.btnPlanAddCustom);
        android.graphics.Typeface lora = androidx.core.content.res.ResourcesCompat
                .getFont(this, R.font.lora_semibold);
        if (lora != null) planSheetTitle.setTypeface(lora);
        planChipBreath.setTag("breath");
        planChipCraving.setTag("craving");
        planChipWater.setTag("water");
        planChipDistract.setTag("distract");
        for (Chip c : presetPlanChips()) {
            stylePlanChip(c);
            bindPlanChoiceChip(c);
        }
        stylePlanChip(planChipOnce);
        stylePlanChip(planChipKeep);
        bindScopeChip(planChipOnce, "once");
        bindScopeChip(planChipKeep, "keep");
        btnPlanAddCustom.setOnClickListener(v -> showAddCustomPlanDialog());
        btnPlanSave.setOnClickListener(v -> savePlanFromSheet());
        btnPlanRemove.setOnClickListener(v -> removePlanFromSheet());

        planCustomChips.clear();
        String active = normalizePlanKey(prefs.getString(Prefs.CRAVING_PLAN, ""));
        planSelectedKey = active.isEmpty() ? null : active;
        boolean hasScope = prefs.contains(Prefs.CRAVING_PLAN_SCOPE);
        planSelectedScope = hasScope
                ? prefs.getString(Prefs.CRAVING_PLAN_SCOPE, "once")
                : (active.isEmpty() ? "once" : "keep");
        if (!"keep".equals(planSelectedScope)) planSelectedScope = "once";
        btnPlanRemove.setVisibility(active.isEmpty() ? View.GONE : View.VISIBLE);
        rebuildCustomPlanChips();
        syncPlanSelection();
        syncScopeSelection();

        planSheet = new BottomSheetDialog(this);
        planSheet.setContentView(content);
        planSheet.setOnDismissListener(d -> {
            if (planSheet == d) planSheet = null;
        });
        planSheet.show();
    }

    private void savePlanFromSheet() {
        if (planSelectedKey == null || planSelectedKey.isEmpty()) {
            prefs.edit().remove(Prefs.CRAVING_PLAN).remove(Prefs.CRAVING_PLAN_SCOPE).apply();
            Log.i("BreathService", "craving plan removed");
        } else {
            String scope = "keep".equals(planSelectedScope) ? "keep" : "once";
            prefs.edit().putString(Prefs.CRAVING_PLAN, planSelectedKey)
                    .putString(Prefs.CRAVING_PLAN_SCOPE, scope).apply();
            Log.i("BreathService", "craving plan saved key=" + planSelectedKey + " scope=" + scope);
        }
        updateCravingPlanRow();
        refreshCravingPlanReminderLabel();
        if (planSheet != null) planSheet.dismiss();
    }

    private void removePlanFromSheet() {
        prefs.edit().remove(Prefs.CRAVING_PLAN).remove(Prefs.CRAVING_PLAN_SCOPE).apply();
        planSelectedKey = null;
        Log.i("BreathService", "craving plan removed");
        updateCravingPlanRow();
        refreshCravingPlanReminderLabel();
        if (planSheet != null) planSheet.dismiss();
    }

    private void abortCraving() {
        if (!cravingActive) return;
        Log.i("BreathService", "craving abort");
        closeCraving();
    }

    private void closeCraving() {
        if (!cravingActive) return;
        if (planOnceShownThisSession && !planShownAtStartKey.isEmpty()
                && planShownAtStartKey.equals(normalizePlanKey(
                        prefs.getString(Prefs.CRAVING_PLAN, "")))) {
            prefs.edit().remove(Prefs.CRAVING_PLAN).remove(Prefs.CRAVING_PLAN_SCOPE).apply();
            Log.i("BreathService", "craving plan once cleared");
        }
        planOnceShownThisSession = false;
        planShownAtStartKey = "";
        cravingActive = false;
        cravingStage = 0;
        Prefs.clearCraving(prefs);
        cravingDoneBox.setVisibility(View.GONE);
        cravingWave.stop();
        tipTimer.stop();
        tvTip.animate().cancel();
        cravingOverlay.animate().cancel();
        cravingOverlay.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            if (!cravingActive) cravingOverlay.setVisibility(View.GONE);
        }).start();
        if (!cravingPrevBreathOn) {
            prefs.edit().putBoolean(Prefs.BREATH_ON, false).apply();
            BreathService.sync(this);
        }
        applyKeepScreenOn();
        refreshUi();
    }

    /** Restores a running (or finished) wave after activity/process recreation. */
    private void restoreCravingIfNeeded() {
        if (cravingActive) {
            if (!prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) closeCraving();
            return;
        }
        if (!prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) return;
        long startEl = prefs.getLong(Prefs.CRAVING_START_EL, 0L);
        long now = SystemClock.elapsedRealtime();
        if (startEl <= 0L || now < startEl) {
            Prefs.clearCraving(prefs);
            return;
        }
        long elapsed = now - startEl;
        cravingPrevBreathOn = prefs.getBoolean(Prefs.CRAVING_PREV_BREATH_ON, false);
        planOnceShownThisSession = prefs.getBoolean(Prefs.CRAVING_PLAN_ONCE, false);
        planShownAtStartKey = prefs.getString(Prefs.CRAVING_PLAN_SHOWN_KEY, "");
        cravingActive = true;
        cravingStage = 0;
        cravingStartEl = startEl;
        cravingRunBox.setVisibility(View.VISIBLE);
        cravingDoneBox.setVisibility(View.GONE);
        cravingStageView.setText(R.string.craving_stage_rise);
        cravingTimerView.setText(fmtCravingTime(CRAVING_DURATION_MS));
        cravingPhaseView.setText(R.string.craving_phase);
        buildCravingTips();
        cravingEyebrow.setText(getString(R.string.craving_eyebrow_with_word,
                cravingWord().toUpperCase(Locale.getDefault())));
        refreshCravingPlanReminderLabel();
        cravingStageIdx = -1;
        tipPlanIdx = -1;
        tipIndex = -1;
        tipSlotStartMs = -1L;
        cravingOverlay.animate().cancel();
        cravingOverlay.setVisibility(View.VISIBLE);
        cravingOverlay.setAlpha(1f);
        tipTimer.start(cravingStartEl, CRAVING_DURATION_MS);
        cravingWave.start(cravingStartEl, CRAVING_DURATION_MS);
        updateCravingUi();
        applyKeepScreenOn();
        refreshUi();
        Log.i("BreathService", "craving restore elapsedMs=" + elapsed);
    }

    private void enterQuietMode() {
        if (quietShown || !isActiveBreath()) return;
        stopLungsVibration();
        quietShown = true;
        int[] rhythm = Rhythms.activeRhythm(prefs);
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        quietBreathView.setTimeline(true, started, rhythm[0], rhythm[1], rhythm[2], rhythm[3]);
        quietPhase.setText(tvStatus.getText());
        quietOverlay.animate().cancel();
        quietOverlay.setVisibility(View.VISIBLE);
        quietOverlay.setAlpha(0f);
        quietOverlay.animate().alpha(1f).setDuration(450).start();
        applyLock();
        updateMantra();
    }

    private void exitQuietMode() {
        if (!quietShown) return;
        quietShown = false;
        quietOverlay.animate().cancel();
        quietOverlay.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            if (!quietShown) quietOverlay.setVisibility(View.GONE);
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (cravingActive) {
            if (prefs.getBoolean(Prefs.LOCKED, false)) return;
            abortCraving();
            return;
        }
        if (quietShown) {
            if (!prefs.getBoolean(Prefs.QUIET_LOCKED, false)) exitQuietMode();
            return;
        }
        if (prefs.getBoolean(Prefs.LOCKED, false)) return;
        super.onBackPressed();
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_CRAVING, false)) {
            intent.removeExtra(EXTRA_CRAVING);
            beginCravingSession();
        }
    }

    private boolean isActiveBreath() {
        int mode = prefs.getInt(Prefs.MODE, BreathService.MODE_FREE);
        boolean breathOn = prefs.getBoolean(Prefs.BREATH_ON, false);
        if (mode == BreathService.MODE_SMOKE) {
            return breathOn && prefs.getInt(Prefs.SMOKE_STATE, BreathService.SMOKE_IDLE)
                    == BreathService.SMOKE_RUNNING;
        }
        return breathOn;
    }

    private void syncMantra(boolean activeBreath) {
        boolean on = prefs.getBoolean(Prefs.MANTRA_ON, true);
        if (activeBreath && on) {
            if (!mantraTicking) {
                mantraTicking = true;
                uiHandler.removeCallbacks(mantraTickRunnable);
                uiHandler.post(mantraTickRunnable);
            }
        } else {
            mantraTicking = false;
            uiHandler.removeCallbacks(mantraTickRunnable);
            setMantraStatic();
        }
    }

    private boolean updateMantra() {
        if (!prefs.getBoolean(Prefs.MANTRA_ON, true)) {
            setMantraStatic();
            return false;
        }
        if (!isActiveBreath()) {
            setMantraStatic();
            return false;
        }
        long started = prefs.getLong(Prefs.BREATH_STARTED, 0L);
        if (started <= 0L) {
            setMantraStatic();
            return true;
        }
        int[] r = Rhythms.activeRhythm(prefs);
        long inMs = r[0] * 1000L;
        long holdMs = r[1] * 1000L;
        long outMs = r[2] * 1000L;
        long pauseMs = r[3] * 1000L;
        long cycle = Math.max(1L, inMs + holdMs + outMs + pauseMs);
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed < 0L) elapsed = 0L;
        long pos = elapsed % cycle;
        String text;
        double alpha;
        if (pos < inMs) {
            text = mantraInhale;
            double fadeIn = smooth(Math.min(1.0, pos / 300.0));
            double fadeOut = holdMs > 0L ? 1.0
                    : smooth(Math.min(1.0, (inMs - pos) / 300.0));
            alpha = Math.min(fadeIn, fadeOut);
        } else if (pos < inMs + holdMs) {
            text = mantraInhale;
            double hp = (pos - inMs) / (double) Math.max(1L, holdMs);
            alpha = 1.0 - smooth(Math.min(1.0, hp));
        } else if (pos < inMs + holdMs + outMs) {
            text = mantraExhale;
            long outPos = pos - (inMs + holdMs);
            double fadeIn = smooth(Math.min(1.0, outPos / 350.0));
            double fadeOut = smooth(Math.min(1.0, (outMs - outPos) / 450.0));
            alpha = Math.min(fadeIn, fadeOut);
        } else {
            text = mantraExhale;
            alpha = 0.0;
        }
        applyMantra(text, (float) alpha);
        return true;
    }

    private void applyMantra(String text, float alpha) {
        if (alpha < 0f) alpha = 0f;
        if (alpha > 1f) alpha = 1f;
        if (!text.equals(tvNoSmoke.getText().toString())) tvNoSmoke.setText(text);
        if (Math.abs(tvNoSmoke.getAlpha() - alpha) > 0.005f) tvNoSmoke.setAlpha(alpha);
        if (quietMantra != null) {
            if (!text.equals(quietMantra.getText().toString())) quietMantra.setText(text);
            if (Math.abs(quietMantra.getAlpha() - alpha) > 0.005f) quietMantra.setAlpha(alpha);
        }
    }

    private void setMantraStatic() {
        applyMantra(mantraStatic, 1f);
    }

    private void loadMantra() {
        String def = getString(R.string.i_can_motto);
        String raw = prefs.getString(Prefs.MANTRA_TEXT, "");
        if (raw != null) raw = raw.trim().replaceAll("\\s+", " ");
        if (raw == null || raw.isEmpty()) raw = def;
        String[] parts = raw.split(" ");
        if (parts.length == 0) parts = new String[]{def};
        StringBuilder inSb = new StringBuilder();
        StringBuilder outSb = new StringBuilder();
        if (parts.length == 1) {
            inSb.append(parts[0]);
            outSb.append(parts[0]);
        } else {
            int inCount = Math.max(1, parts.length / 2);
            if (inCount >= parts.length) inCount = parts.length - 1;
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) {
                    if (i < inCount) inSb.append(' ');
                    else outSb.append(' ');
                }
                if (i < inCount) inSb.append(parts[i]);
                else outSb.append(parts[i]);
            }
        }
        mantraStatic = raw.toUpperCase(Locale.ROOT);
        mantraInhale = inSb.toString().toUpperCase(Locale.ROOT);
        mantraExhale = outSb.toString().toUpperCase(Locale.ROOT);
    }

    private String mantraDisplayText() {
        String raw = prefs.getString(Prefs.MANTRA_TEXT, "");
        if (raw != null) raw = raw.trim().replaceAll("\\s+", " ");
        if (raw == null || raw.isEmpty()) raw = getString(R.string.i_can_motto);
        return raw;
    }

    private void updateMantraSettingLabel() {
        if (settingsMantraValue != null) {
            settingsMantraValue.setText(getString(R.string.settings_mantra_custom, mantraDisplayText()));
        }
    }

    private void showMantraDialog() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Math.round(24 * d), Math.round(8 * d), Math.round(24 * d), Math.round(4 * d));
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(ContextCompat.getColor(this, R.color.text));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.muted));
        input.setHint(R.string.mantra_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(28)});
        input.setText(mantraDisplayText());
        input.setSelection(input.getText().length());
        box.addView(input);
        TextView hint = new TextView(this);
        hint.setText(R.string.mantra_hint_long);
        hint.setTextSize(12);
        hint.setTextColor(ContextCompat.getColor(this, R.color.muted_light));
        hint.setLineSpacing(0f, 1.12f);
        hint.setPadding(0, Math.round(6 * d), 0, 0);
        box.addView(hint);
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.mantra_dialog_title)
                .setView(box)
                .setPositiveButton(R.string.mantra_save, null)
                .setNeutralButton(R.string.reset_defaults, null)
                .setNegativeButton(R.string.mantra_cancel, null)
                .create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String raw = input.getText().toString().trim().replaceAll("\\s+", " ");
                String[] words = raw.isEmpty() ? new String[0] : raw.split(" ");
                if (words.length < 1 || words.length > 4) {
                    Toast.makeText(this, R.string.mantra_error_words, Toast.LENGTH_SHORT).show();
                    return;
                }
                String def = getString(R.string.i_can_motto);
                if (raw.equalsIgnoreCase(def)) {
                    prefs.edit().remove(Prefs.MANTRA_TEXT).apply();
                } else {
                    prefs.edit().putString(Prefs.MANTRA_TEXT, raw).apply();
                }
                refreshUi();
                updateMantraSettingLabel();
                dlg.dismiss();
            });
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                prefs.edit().remove(Prefs.MANTRA_TEXT).apply();
                refreshUi();
                updateMantraSettingLabel();
                Toast.makeText(this, R.string.mantra_reset_done, Toast.LENGTH_SHORT).show();
                dlg.dismiss();
            });
        });
        dlg.show();
    }

    private static double smooth(double u) {
        if (u <= 0.0) return 0.0;
        if (u >= 1.0) return 1.0;
        return u * u * (3.0 - 2.0 * u);
    }

    private void updatePlayerUi() {
        boolean musicOn = prefs.getBoolean(Prefs.MUSIC_ON, false);
        int count = trackCount();
        boolean has = musicOn && count > 0;
        float alpha = has ? 1f : 0.35f;
        btnPrev.setEnabled(has);
        btnPlayPause.setEnabled(has);
        btnNext.setEnabled(has);
        btnRepeat.setEnabled(has);
        btnExclude.setEnabled(has);
        btnPrev.setAlpha(alpha);
        btnPlayPause.setAlpha(alpha);
        btnNext.setAlpha(alpha);
        btnRepeat.setAlpha(alpha);
        btnExclude.setAlpha(alpha);
        seekBar.setEnabled(has);
        seekBar.setAlpha(alpha);

        boolean repeatOne = prefs.getBoolean(Prefs.REPEAT_ONE, false);
        btnRepeat.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                repeatOne ? R.color.accent : R.color.muted)));

        BreathService.TrackState st = BreathService.getState();
        if (!has) {
            btnPlayPause.setImageResource(R.drawable.ic_play);
            if (musicOn && count == 0) {
                tvTrackTitle.setText(R.string.tracks_none);
            } else {
                tvTrackTitle.setText(R.string.player_off);
            }
            if (!seeking) {
                seekBar.setMax(1);
                seekBar.setProgress(0);
                tvTime.setText(R.string.time_zero);
            }
            return;
        }

        String title = st.title;
        if (title == null || title.isEmpty()) {
            title = getString(R.string.track_n, Math.max(st.index, 0) + 1);
        }
        tvTrackTitle.setText(title);
        btnPlayPause.setImageResource(st.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        int dur = Math.max(st.durationMs, 0);
        int pos = Math.max(st.positionMs, 0);
        if (!seeking) {
            int max = Math.max(dur, 1);
            if (seekBar.getMax() != max) {
                seekBar.setMax(max);
            }
            int p = Math.min(pos, max);
            seekBar.setProgress(p);
            tvTime.setText(fmtTime(p) + " / " + fmtTime(dur));
        }
    }

    private static String fmtTime(int ms) {
        int totalSec = Math.max(ms, 0) / 1000;
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        knownExcluded = readExcluded();
        prefs.registerOnSharedPreferenceChangeListener(this);
        BreathService.sync(this);
        SmokeReminders.scheduleNext(this);
        if (!lockRequestPending) reconcileQuietLockState();
        refreshUi();
        restoreCravingIfNeeded();
        if (restoreQuietOnResume) {
            restoreQuietOnResume = false;
            if (!cravingActive && isActiveBreath() && !quietShown) enterQuietMode();
        }
        applyKeepScreenOn();
        updateSettingsWarnings();
        maybeAskExactAlarm();
        uiHandler.removeCallbacks(uiTicker);
        uiHandler.post(uiTicker);
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        applyKeepScreenOn();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        uiHandler.removeCallbacks(lockSyncRunnable);
        if (hasFocus) {
            uiHandler.postDelayed(lockSyncRunnable, lockRequestPending ? 800L : 400L);
            applyKeepScreenOn();
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        refreshUi();
        applyKeepScreenOn();
    }

    private void maybeAskExactAlarm() {
        if (Build.VERSION.SDK_INT < 31 || askingExact || askedExactThisSession || !resumed) return;
        if (!prefs.getBoolean(Prefs.REMINDERS_ON, false)) return;
        if (prefs.getLong(Prefs.LAST_SMOKE_WALL, 0L) <= 0L) return;
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am == null || am.canScheduleExactAlarms()) return;
        askedExactThisSession = true;
        askingExact = true;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.exact_title)
                .setMessage(R.string.exact_message)
                .setPositiveButton(R.string.exact_open, (d, w) -> openExactAlarmSettings())
                .setNegativeButton(R.string.later, null)
                .setOnDismissListener(d -> askingExact = false)
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_QUIET_SHOWN, quietShown);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        stopLungsVibration();
        uiHandler.removeCallbacks(quietLockOnHintRunnable);
        applyKeepScreenOn();
        uiHandler.removeCallbacks(uiTicker);
        uiHandler.removeCallbacks(mantraTickRunnable);
        mantraTicking = false;
        prefs.unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    protected void onDestroy() {
        stopLungsVibration();
        uiHandler.removeCallbacks(quietLockOnHintRunnable);
        uiHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (Prefs.MUSIC_EXCLUDED.equals(key)) {
            List<String> now = readExcluded();
            if (knownExcluded != null) {
                List<String> added = new ArrayList<>(now);
                added.removeAll(knownExcluded);
                if (added.size() == 1) {
                    showExcludeSnackbar(added.get(0));
                }
            }
            knownExcluded = now;
        }
        if (Prefs.LUNGS_VIBRATE.equals(key) && !prefs.getBoolean(Prefs.LUNGS_VIBRATE, false)) {
            stopLungsVibration();
        }
        if (Prefs.CRAVING_ACTIVE.equals(key) && cravingActive
                && !prefs.getBoolean(Prefs.CRAVING_ACTIVE, false)) {
            Log.i("BreathService", "craving abort external");
            closeCraving();
        }
        refreshUi();
        maybeAskExactAlarm();
    }
}
