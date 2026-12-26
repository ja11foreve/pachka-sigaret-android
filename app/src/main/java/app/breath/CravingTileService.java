package app.breath;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Quick Settings tile: one tap opens the Craving wave (3 minutes). */
public class CravingTileService extends TileService {

    private static final int REQ_TILE = 11;

    public static ComponentName componentName(Context context) {
        return new ComponentName(context.getApplicationContext(), CravingTileService.class);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        try {
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_waves));
            tile.setLabel(getString(R.string.craving_button));
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        } catch (Exception e) {
            Log.w("BreathService", "tile update failed: " + e);
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        Intent i = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_CRAVING, true);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, REQ_TILE, i,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                //noinspection deprecation
                startActivityAndCollapse(i);
            }
            Log.i("BreathService", "craving tile tap");
        } catch (Exception e) {
            Log.w("BreathService", "craving tile failed: " + e);
        }
    }
}
