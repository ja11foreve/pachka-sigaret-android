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
 * Soft singing-bowl cue at the start and end of a breathing session.
 * Source: chord.pcm (SingingBowl1.ogg, BambooBeast, public domain), first 4.6 s
 * with smooth fade-in/fade-out. The static AudioTrack outlives the service so
 * the ending bowl keeps ringing after BreathService stops.
 */
final class SessionBell {
    private static final String TAG = "SessionBell";
    private static final int SR = 48000;
    private static final float GAIN = 0.55f;
    private static final double LEN_SEC = 4.6;
    private static final double FADE_IN_SEC = 0.25;
    private static final double FADE_OUT_FROM_SEC = 3.4;
    private static short[] sample;
    private static AudioTrack track;

    private SessionBell() {
    }

    private static double smooth(double u) {
        if (u <= 0.0) return 0.0;
        if (u >= 1.0) return 1.0;
        return u * u * (3.0 - 2.0 * u);
    }

    private static short[] load(AssetManager am) {
        try (InputStream in = am.open("chord.pcm")) {
            int maxBytes = (int) (LEN_SEC * SR) * 4;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while (bo.size() < maxBytes
                    && (r = in.read(buf, 0, Math.min(buf.length, maxBytes - bo.size()))) > 0) {
                bo.write(buf, 0, r);
            }
            byte[] bytes = bo.toByteArray();
            short[] raw = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(raw);
            int frames = raw.length / 2;
            short[] out = new short[frames * 2];
            for (int i = 0; i < frames; i++) {
                double t = i / (double) SR;
                double env = smooth(t / FADE_IN_SEC)
                        * smooth((LEN_SEC - t) / (LEN_SEC - FADE_OUT_FROM_SEC));
                out[i * 2] = (short) Math.round(raw[i * 2] * env);
                out[i * 2 + 1] = (short) Math.round(raw[i * 2 + 1] * env);
            }
            Log.i(TAG, "loaded frames=" + frames);
            return out;
        } catch (Exception e) {
            Log.w(TAG, "load failed: " + e);
            return null;
        }
    }

    static synchronized void play(AssetManager am, float breathVol, boolean end) {
        if (breathVol <= 0f) return;
        if (track == null) {
            sample = load(am);
            if (sample == null || sample.length == 0) return;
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
                        .setBufferSizeInBytes(sample.length * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();
                if (t.getState() == AudioTrack.STATE_UNINITIALIZED) {
                    t.release();
                    Log.w(TAG, "AudioTrack uninitialized");
                    return;
                }
                t.write(sample, 0, sample.length);
                if (t.getState() != AudioTrack.STATE_INITIALIZED) {
                    Log.w(TAG, "AudioTrack state=" + t.getState());
                }
                track = t;
            } catch (Exception e) {
                Log.w(TAG, "create failed: " + e);
                return;
            }
        }
        try {
            float vol = Math.max(0f, Math.min(1f, breathVol * GAIN));
            track.stop();
            track.reloadStaticData();
            track.setVolume(vol);
            track.play();
            Log.i(TAG, "bell " + (end ? "end" : "start") + " vol=" + vol);
        } catch (Exception e) {
            Log.w(TAG, "play failed: " + e);
        }
    }
}
