package app.breath;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collection;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class QuietModeStateTest {
    private Context context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = Prefs.get(context);
        prefs.edit()
                .clear()
                .putBoolean(Prefs.ASKED_NOTIF, true)
                .putBoolean(Prefs.BREATH_ON, true)
                .putBoolean(Prefs.MUSIC_ON, false)
                .putBoolean(Prefs.LOCKED, false)
                .putBoolean(Prefs.KEEP_SCREEN_ON, true)
                .putInt(Prefs.MODE, BreathService.MODE_FREE)
                .putInt(Prefs.FREE_RHYTHM, 8)
                .putInt(Prefs.FREE_IN, 1)
                .putInt(Prefs.FREE_HOLD, 0)
                .putInt(Prefs.FREE_OUT, 1)
                .putInt(Prefs.FREE_PAUSE, 0)
                .putLong(Prefs.BREATH_STARTED, SystemClock.elapsedRealtime())
                .commit();
    }

    @After
    public void tearDown() {
        prefs.edit().clear().putBoolean(Prefs.BREATH_ON, false).commit();
        BreathService.sync(context);
    }

    @Test
    public void quietScreenRestoredAfterActivityRecreate() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Intent intent = new Intent(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity original = (MainActivity) instrumentation.startActivitySync(intent);
        AtomicReference<MainActivity> restored = new AtomicReference<>();
        try {
            instrumentation.runOnMainSync(() -> {
                View quiet = original.findViewById(R.id.quietOverlay);
                assertEquals(View.GONE, quiet.getVisibility());
                original.findViewById(R.id.btnQuiet).performClick();
                assertEquals(View.VISIBLE, quiet.getVisibility());
                original.recreate();
            });

            long deadline = SystemClock.uptimeMillis() + 8000L;
            while (SystemClock.uptimeMillis() < deadline && restored.get() == null) {
                instrumentation.runOnMainSync(() -> {
                    Collection<Activity> resumed = ActivityLifecycleMonitorRegistry.getInstance()
                            .getActivitiesInStage(Stage.RESUMED);
                    for (Activity activity : resumed) {
                        if (activity instanceof MainActivity && activity != original) {
                            restored.set((MainActivity) activity);
                            break;
                        }
                    }
                });
                if (restored.get() == null) SystemClock.sleep(50L);
            }

            assertNotNull("MainActivity did not recreate", restored.get());
            instrumentation.runOnMainSync(() -> assertEquals(View.VISIBLE,
                    restored.get().findViewById(R.id.quietOverlay).getVisibility()));
        } finally {
            instrumentation.runOnMainSync(() -> {
                MainActivity activity = restored.get() != null ? restored.get() : original;
                if (!activity.isFinishing()) activity.finish();
            });
        }
    }
}
