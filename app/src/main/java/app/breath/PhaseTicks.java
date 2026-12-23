package app.breath;

import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Quiet piano hints at phase changes: one note when inhale starts, another when exhale starts.
 * Style 0 (soft, default): C4/G3, gain 0.5, low-passed with soft edges (piano_in.pcm, piano_out.pcm).
 * Style 1 (brighter): C5/G4, gain 0.6 (piano_hi_in.pcm, piano_hi_out.pcm).
 * Samples: 0.7 s 48 kHz stereo 16-bit PCM from FreePats "Upright Piano KW" (CC0 1.0).
 */
final class PhaseTicks {
    private static final String TAG = "PhaseTicks";
    private static final int SR = 48000;
    static final int STYLE_SOFT = 0;
    static final int STYLE_BRIGHT = 1;
    private static final String[][] FILES = {
            {"piano_in.pcm", "piano_out.pcm"},
            {"piano_hi_in.pcm", "piano_hi_out.pcm"},
    };
    private static final float[] GAIN = {0.5f, 0.6f};
    private static final String[] STYLE_NAME = {"soft", "bright"};

    private final short[][][] pcm = new short[2][2][];
    private final AudioTrack[][] tracks = new AudioTrack[2][2];

    PhaseTicks(AssetManager am) {
        for (int s = 0; s < 2; s++) {
            for (int n = 0; n < 2; n++) {
                pcm[s][n] = readPcm(am, FILES[s][n]);
            }
        }
    }

    private static short[] readPcm(AssetManager am, String name) {
        try (InputStream in = am.open(name)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            byte[] bytes = bo.toByteArray();
            short[] out = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
            Log.i(TAG, "sample " + name + " frames=" + (out.length / 2));
            return out;
        } catch (Exception e) {
            Log.w(TAG, "sample load failed: " + name + " " + e);
            return new short[0];
        }
    }

    private static int styleIndex(int style) {
        return style == STYLE_BRIGHT ? 1 : 0;
    }

    private void ensureTrack(int s, int n) {
        if (tracks[s][n] != null || pcm[s][n].length == 0) return;
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(pcm[s][n].length * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            if (t.getState() == AudioTrack.STATE_UNINITIALIZED) {
                t.release();
                Log.w(TAG, "AudioTrack uninitialized");
                return;
            }
            t.write(pcm[s][n], 0, pcm[s][n].length);
            if (t.getState() != AudioTrack.STATE_INITIALIZED) {
                Log.w(TAG, "AudioTrack state=" + t.getState());
            }
            tracks[s][n] = t;
        } catch (Exception e) {
            Log.w(TAG, "create failed: " + e);
        }
    }

    void play(float breathVol, boolean outNote, int style) {
        int s = styleIndex(style);
        int n = outNote ? 1 : 0;
        ensureTrack(s, n);
        AudioTrack t = tracks[s][n];
        if (t == null) return;
        float vol = Math.max(0f, Math.min(1f, breathVol * GAIN[s]));
        if (vol <= 0f) return;
        try {
            t.stop();
            t.reloadStaticData();
            t.setVolume(vol);
            t.play();
            Log.d(TAG, "note=" + (outNote ? "out" : "in") + " style=" + STYLE_NAME[s] + " vol=" + vol);
        } catch (Exception e) {
            Log.w(TAG, "play failed: " + e);
        }
    }

    void release() {
        for (int s = 0; s < 2; s++) {
            for (int n = 0; n < 2; n++) {
                if (tracks[s][n] != null) {
                    try {
                        tracks[s][n].stop();
                    } catch (Exception ignored) {
                    }
                    tracks[s][n].release();
                    tracks[s][n] = null;
                }
            }
        }
    }
}
